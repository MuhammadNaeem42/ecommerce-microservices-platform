package com.dosh.ecommerce.paymentservice;

import com.dosh.ecommerce.paymentservice.client.CatalogClient;
import com.dosh.ecommerce.paymentservice.client.CatalogClient.CatalogCategory;
import com.dosh.ecommerce.paymentservice.client.CatalogClient.CatalogProduct;
import com.dosh.ecommerce.paymentservice.client.CatalogClient.CatalogSeller;
import com.dosh.ecommerce.paymentservice.client.CatalogClient.ReserveOutcome;
import com.dosh.ecommerce.paymentservice.client.CatalogClient.RestockOutcome;
import com.dosh.ecommerce.paymentservice.client.CatalogClient.StockLine;
import com.dosh.ecommerce.paymentservice.client.DiscountClient;
import com.dosh.ecommerce.paymentservice.client.DiscountClient.Quote;
import com.dosh.ecommerce.paymentservice.client.FinanceClient;
import com.dosh.ecommerce.paymentservice.client.FinanceClient.PackageEarnings;
import com.dosh.ecommerce.paymentservice.client.NotificationClient;
import com.dosh.ecommerce.paymentservice.client.NotificationClient.OrderEmail;
import com.dosh.ecommerce.paymentservice.client.NotificationClient.SellerOrderEmail;
import com.dosh.ecommerce.paymentservice.client.RecommendationClient;
import com.dosh.ecommerce.paymentservice.client.SellerClient;
import com.dosh.ecommerce.paymentservice.client.SellerClient.Found;
import com.dosh.ecommerce.paymentservice.client.SellerClient.Lookup;
import com.dosh.ecommerce.paymentservice.client.SellerClient.Shop;
import com.dosh.ecommerce.paymentservice.config.SubOrderBackfill;
import com.dosh.ecommerce.paymentservice.entity.CustomerOrder;
import com.dosh.ecommerce.paymentservice.gateway.PaymentGateway;
import com.dosh.ecommerce.paymentservice.gateway.PaymentGateway.PaymentIntentCommand;
import com.dosh.ecommerce.paymentservice.gateway.PaymentGateway.PaymentIntentDetails;
import com.dosh.ecommerce.paymentservice.gateway.PaymentGateway.RefundDetails;
import com.dosh.ecommerce.paymentservice.repository.CustomerOrderRepository;
import com.dosh.ecommerce.paymentservice.repository.OrderRefundRepository;
import com.dosh.ecommerce.paymentservice.repository.OrderReturnRepository;
import com.dosh.ecommerce.paymentservice.repository.SubOrderRepository;
import com.dosh.ecommerce.paymentservice.service.OrderEvents;
import com.jayway.jsonpath.JsonPath;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Orders with marketplace sellers' products: one package per seller, each seller sending their own. */
@SpringBootTest
@AutoConfigureMockMvc
class MarketplaceOrderTest {

    private static final String SECRET = "unit-test-secret-unit-test-secret";
    private static final CatalogSeller NOIR = new CatalogSeller(7L, "Noir Coffee", "noir-coffee");
    private static final CatalogSeller BEE = new CatalogSeller(8L, "Atelier Bee", "atelier-bee");
    private static final Shop NOIR_SHOP = new Shop(7L, "Noir Coffee", "noir-coffee", "APPROVED", "noir", "noir@example.test");
    // suspended shops still send what was ordered before
    private static final Shop BEE_SHOP = new Shop(8L, "Atelier Bee", "atelier-bee", "SUSPENDED", "bee", "bee@example.test");

    @Autowired private MockMvc mvc;
    @Autowired private CustomerOrderRepository orders;
    @Autowired private SubOrderRepository subOrders;
    @Autowired private OrderRefundRepository refunds;
    @Autowired private OrderReturnRepository returns;
    @Autowired private OrderEvents orderEvents;
    @Autowired private SubOrderBackfill backfill;
    @Autowired private JdbcTemplate jdbc;

    @MockitoBean private PaymentGateway gateway;
    @MockitoBean private CatalogClient catalog;
    @MockitoBean private DiscountClient discounts;
    @MockitoBean private RecommendationClient recommendations;
    @MockitoBean private NotificationClient notifications;
    @MockitoBean private SellerClient sellers;
    @MockitoBean private FinanceClient finance;

    private final String jane = token("jane", "USER");
    private final String noir = token("noir", "USER");
    private final String bee = token("bee", "USER");
    private final String admin = token("boss", "ADMIN");

    @BeforeEach
    void setUp() {
        returns.deleteAll();
        refunds.deleteAll();
        orders.deleteAll();
        when(catalog.lookup(anyCollection())).thenReturn(Map.of(
                1L, new CatalogProduct(1L, "Linen Dress", new BigDecimal("40.00"), "/images/a.jpg", "Acme", 9, true),
                2L, new CatalogProduct(2L, "Pour-over Kettle", new BigDecimal("30.00"), null, "Noir", 9, true, List.of(), NOIR,
                        new CatalogCategory(31L, "Kitchen")),
                3L, new CatalogProduct(3L, "Beeswax Candle", new BigDecimal("12.00"), null, "Bee", 9, true, List.of(), BEE),
                4L, new CatalogProduct(4L, "Coffee Beans", new BigDecimal("10.00"), null, "Noir", 9, true, List.of(), NOIR)));
        when(catalog.reserve(anyString(), anyList())).thenReturn(ReserveOutcome.RESERVED);
        when(catalog.release(anyString())).thenReturn(true);
        when(catalog.restock(anyString(), anyString(), anyList())).thenReturn(RestockOutcome.DONE);
        when(recommendations.orderPlaced(anyString(), anyList(), any())).thenReturn(true);
        when(recommendations.orderWithdrawn(anyString())).thenReturn(true);
        when(notifications.orderEmail(any())).thenReturn(true);
        when(notifications.sellerOrderEmail(any())).thenReturn(true);
        when(finance.packageEarnings(any())).thenReturn(true);
        when(discounts.confirm(anyString())).thenReturn(true);
        when(discounts.release(anyString())).thenReturn(true);
        when(sellers.byOwner("noir")).thenReturn(Optional.of(NOIR_SHOP));
        when(sellers.byOwner("bee")).thenReturn(Optional.of(BEE_SHOP));
        when(sellers.byOwner("jane")).thenReturn(Optional.empty());
        when(sellers.byOwner("hopeful")).thenReturn(Optional.of(
                new Shop(9L, "Hopeful", "hopeful", "PENDING", "hopeful", "hope@example.test")));
        when(sellers.byId(7L)).thenReturn(new Lookup(Found.FOUND, NOIR_SHOP));
        when(sellers.byId(8L)).thenReturn(new Lookup(Found.FOUND, BEE_SHOP));
        when(gateway.isConfigured()).thenReturn(true);
        when(gateway.createPaymentIntent(any())).thenAnswer(inv -> {
            PaymentIntentCommand c = inv.getArgument(0);
            return intent("pi_" + c.orderId(), "requires_payment_method", c.amountCents(), c.orderId());
        });
        when(gateway.createRefund(anyString(), anyLong(), anyString(), any()))
                .thenAnswer(inv -> new RefundDetails("re_" + inv.getArgument(2), "succeeded", null));
    }

    @Test
    void eachSellerSeesAndSendsOnlyTheirOwnPackage() throws Exception {
        Quote save10 = new Quote("SAVE10", "10% off", 1040);
        when(discounts.quote(eq("SAVE10"), eq(10400L), anyString(), eq("jane"))).thenReturn(save10);
        when(discounts.redeem(anyString(), eq("SAVE10"), eq(10400L), anyString(), eq("jane"))).thenReturn(save10);
        // the store's dress, Noir's kettle and beans, two of Bee's candles: 104.00 - 10.40 + 2.50 cash fee
        long id = cashOrder(jane, """
                [{"productId":2,"quantity":1},{"productId":1,"quantity":1},{"productId":3,"quantity":2},
                 {"productId":4,"quantity":1}]""", "SAVE10");

        // one package per seller: the store first, then the shops by name; the discount shared by value
        String order = as(jane, get("/orders/" + id)).andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(96.10))
                .andExpect(jsonPath("$.packages.length()").value(3))
                .andExpect(jsonPath("$.packages[0].seller").value(nullValue()))
                .andExpect(jsonPath("$.packages[0].items[0].productName").value("Linen Dress"))
                .andExpect(jsonPath("$.packages[0].discount").value(4.0))
                .andExpect(jsonPath("$.packages[1].seller.name").value("Atelier Bee"))
                .andExpect(jsonPath("$.packages[1].discount").value(2.4))
                .andExpect(jsonPath("$.packages[2].seller.slug").value("noir-coffee"))
                .andExpect(jsonPath("$.packages[2].items.length()").value(2))
                .andExpect(jsonPath("$.packages[2].status").value("NEW"))
                .andReturn().getResponse().getContentAsString();
        long store = packageId(order, 0);
        long bees = packageId(order, 1);
        long noirs = packageId(order, 2);

        // a seller's list and order: their items only, with what they need to send it
        as(noir, get("/seller/orders")).andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].reference").value(id + "-3"))
                .andExpect(jsonPath("$.items[0].packageCount").value(3))
                .andExpect(jsonPath("$.items[0].itemCount").value(2))
                .andExpect(jsonPath("$.items[0].total").value(36.0))
                .andExpect(jsonPath("$.items[0].customer").value("Jane Doe"));
        as(noir, get("/seller/orders/" + noirs)).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.shipTo.addressLine1").value("1 Main St"))
                .andExpect(jsonPath("$.shipTo.phoneNumber").value("5125550100"))
                // 36.00 of items, plus its share of the 2.50 fee: the three packages add up to 96.10
                .andExpect(jsonPath("$.cashToCollect").value(36.96));
        as(bee, get("/seller/orders/" + bees)).andExpect(jsonPath("$.cashToCollect").value(22.18));
        as(noir, get("/seller/orders/" + bees)).andExpect(status().isNotFound());
        as(noir, get("/seller/orders/" + store)).andExpect(status().isNotFound());
        as(bee, post("/seller/orders/" + noirs + "/accept")).andExpect(status().isNotFound());
        as(jane, get("/seller/orders")).andExpect(status().isForbidden());
        as(token("hopeful", "USER"), get("/seller/orders")).andExpect(status().isForbidden());

        // each seller moves their own package along; the order follows
        json(noir, post("/seller/orders/" + noirs + "/ship"), "{}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details.carrier").exists());
        as(noir, post("/seller/orders/" + noirs + "/deliver")).andExpect(status().isConflict());
        json(noir, post("/seller/orders/" + noirs + "/ship"), "{\"carrier\":\"TCS\",\"trackingNumber\":\"TCS-123\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SHIPPED"))
                .andExpect(jsonPath("$.acceptedAt").exists());
        as(jane, get("/orders/" + id))
                .andExpect(jsonPath("$.fulfillmentStatus").value("PROCESSING"))
                .andExpect(jsonPath("$.cancellable").value(false))
                .andExpect(jsonPath("$.packages[2].trackingNumber").value("TCS-123"));
        as(jane, post("/orders/" + id + "/cancel")).andExpect(status().isConflict());
        as(noir, post("/seller/orders/" + noirs + "/deliver")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DELIVERED"));
        as(noir, post("/seller/orders/" + noirs + "/accept")).andExpect(status().isConflict());

        as(bee, post("/seller/orders/" + bees + "/accept")).andExpect(jsonPath("$.status").value("ACCEPTED"));
        as(bee, post("/seller/orders/" + bees + "/pack")).andExpect(jsonPath("$.status").value("PACKED"));
        json(bee, post("/seller/orders/" + bees + "/ship"), "{\"carrier\":\"Leopards\"}")
                .andExpect(jsonPath("$.trackingNumber").value(nullValue()));
        as(jane, get("/orders/" + id)).andExpect(jsonPath("$.fulfillmentStatus").value("PROCESSING"));
        // the store's own package is the admins'
        json(admin, patch("/admin/orders/" + id + "/packages/" + store), "{\"status\":\"SHIPPED\",\"carrier\":\"UPS\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fulfillmentStatus").value("SHIPPED"))
                .andExpect(jsonPath("$.carrier").value(nullValue())); // several packages: each has its own
        as(bee, post("/seller/orders/" + bees + "/deliver")).andExpect(status().isOk());
        json(admin, patch("/admin/orders/" + id + "/packages/" + store), "{\"status\":\"DELIVERED\"}")
                .andExpect(jsonPath("$.fulfillmentStatus").value("DELIVERED"))
                .andExpect(jsonPath("$.deliveredAt").exists());

        as(noir, get("/seller/orders?show=DELIVERED")).andExpect(jsonPath("$.total").value(1));
        as(noir, get("/seller/orders?show=OPEN")).andExpect(jsonPath("$.total").value(0));
        as(noir, get("/seller/orders?q=" + id + "-3")).andExpect(jsonPath("$.total").value(1));
        as(noir, get("/seller/orders?q=jane")).andExpect(jsonPath("$.total").value(1));
        as(noir, get("/seller/orders?q=" + id + "-1")).andExpect(jsonPath("$.total").value(0));
        as(noir, get("/seller/orders/counts")).andExpect(jsonPath("$.delivered").value(1))
                .andExpect(jsonPath("$.newOrders").value(0));
        as(noir, get("/seller/customers")).andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].email").value("jane@example.com"))
                .andExpect(jsonPath("$.items[0].name").value("Jane Doe"))
                .andExpect(jsonPath("$.items[0].city").value("Austin"))
                .andExpect(jsonPath("$.items[0].orders").value(1))
                .andExpect(jsonPath("$.items[0].items").value(2))
                .andExpect(jsonPath("$.items[0].spent").value(36.0));
        as(noir, get("/seller/customers?q=nobody")).andExpect(jsonPath("$.total").value(0));
        as(bee, get("/seller/sales")).andExpect(status().isOk())
                .andExpect(jsonPath("$.orders").value(1))
                .andExpect(jsonPath("$.sales").value(21.6))
                .andExpect(jsonPath("$.units").value(2))
                .andExpect(jsonPath("$.customers").value(1))
                .andExpect(jsonPath("$.counts.delivered").value(1));
    }

    @Test
    void aRejectedPackageComesOffTheBillAndGoesBackInStock() throws Exception {
        long id = cashOrder(jane, "[{\"productId\":1,\"quantity\":1},{\"productId\":2,\"quantity\":1}]", null);
        String order = as(jane, get("/orders/" + id)).andExpect(jsonPath("$.total").value(72.5))
                .andReturn().getResponse().getContentAsString();
        long store = packageId(order, 0);
        long noirs = packageId(order, 1);

        json(noir, post("/seller/orders/" + noirs + "/reject"), "{\"reason\":\" \"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details.reason").exists());
        json(noir, post("/seller/orders/" + noirs + "/reject"), "{\"reason\":\"The kettle arrived broken\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.rejectedByStore").value(false))
                .andExpect(jsonPath("$.refunded").value(30.0))
                .andExpect(jsonPath("$.shipTo.addressLine1").value(nullValue()))
                .andExpect(jsonPath("$.shipTo.city").value("Austin"));
        verify(catalog).restock("suborder-" + noirs, "order-" + id, List.of(new StockLine(2L, null, 1)));
        assertThat(subOrders.findById(noirs).orElseThrow().getRestocked()).isTrue();
        // the customer no longer pays for it; the rest goes ahead
        as(jane, get("/orders/" + id))
                .andExpect(jsonPath("$.total").value(42.5))
                .andExpect(jsonPath("$.subtotal").value(40.0))
                .andExpect(jsonPath("$.fulfillmentStatus").value("UNFULFILLED"))
                .andExpect(jsonPath("$.packages[1].rejectReason").value("The kettle arrived broken"));
        json(noir, post("/seller/orders/" + noirs + "/reject"), "{\"reason\":\"Again\"}").andExpect(status().isConflict());
        as(noir, get("/seller/customers")).andExpect(jsonPath("$.total").value(0));

        // rejecting the last package left cancels the order and gives everything back
        json(admin, post("/admin/orders/" + id + "/packages/" + store + "/reject"), "{\"reason\":\"Sold out in the shop\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fulfillmentStatus").value("CANCELLED"))
                .andExpect(jsonPath("$.cancelReason").value("Sold out in the shop"))
                .andExpect(jsonPath("$.packages[0].status").value("REJECTED"));
        verify(catalog).release("order-" + id);
        verify(catalog, times(1)).restock(anyString(), anyString(), anyList());
    }

    @Test
    void cardPackagesAreRefundedWhenRejected() throws Exception {
        String body = as(jane, post("/payment/intent").contentType(MediaType.APPLICATION_JSON).content(order(
                "[{\"productId\":1,\"quantity\":1},{\"productId\":4,\"quantity\":2}]", null)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(body, "$.orderId")).longValue();
        // nothing for sellers until it is paid
        as(noir, get("/seller/orders")).andExpect(jsonPath("$.total").value(0));
        when(gateway.retrievePaymentIntent("pi_" + id)).thenReturn(intent("pi_" + id, "succeeded", 6000, id));
        mvc.perform(post("/payment/confirm").contentType(MediaType.APPLICATION_JSON)
                .content("{\"orderId\":%d,\"paymentIntentId\":\"pi_%d\"}".formatted(id, id))).andExpect(status().isOk());
        String order = as(jane, get("/orders/" + id)).andReturn().getResponse().getContentAsString();
        long noirs = packageId(order, 1);

        json(noir, post("/seller/orders/" + noirs + "/reject"), "{\"reason\":\"Out of beans\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.refunded").value(20.0));
        verify(gateway).createRefund(eq("pi_" + id), eq(2000L), anyString(), any());
        as(jane, get("/orders/" + id))
                .andExpect(jsonPath("$.paymentStatus").value("PARTIALLY_REFUNDED"))
                .andExpect(jsonPath("$.refunded").value(20.0))
                .andExpect(jsonPath("$.total").value(60.0))
                .andExpect(jsonPath("$.packages[1].refunded").value(20.0));
    }

    @Test
    void customersAndSellersAreEmailedAboutPackages() throws Exception {
        when(sellers.byId(8L)).thenReturn(new Lookup(Found.UNAVAILABLE, null));
        long id = cashOrder(jane, """
                [{"productId":1,"quantity":1},{"productId":2,"quantity":1},{"productId":3,"quantity":1}]""", null);
        String order = as(jane, get("/orders/" + id)).andReturn().getResponse().getContentAsString();
        long bees = packageId(order, 1);
        long noirs = packageId(order, 2);

        orderEvents.publishPending();
        ArgumentCaptor<SellerOrderEmail> sellerEmails = ArgumentCaptor.forClass(SellerOrderEmail.class);
        verify(notifications).sellerOrderEmail(sellerEmails.capture());
        SellerOrderEmail toNoir = sellerEmails.getValue();
        assertThat(toNoir.key()).isEqualTo("suborder-" + noirs + ":NEW_ORDER");
        assertThat(toNoir.to()).isEqualTo("noir@example.test");
        assertThat(toNoir.reference()).isEqualTo(id + "-3");
        assertThat(toNoir.items()).extracting(NotificationClient.Item::name).containsExactly("Pour-over Kettle");
        assertThat(toNoir.cashToCollect()).isNotNull();
        verify(notifications).orderEmail(argThat(e -> e.key().equals("order-" + id + ":PLACED")
                && e.order().items().stream().anyMatch(i -> "Noir Coffee".equals(i.soldBy()))));
        // Bee's shop couldn't be looked up: asked again on the next run, Noir isn't emailed twice
        assertThat(orders.findById(id).orElseThrow().isEventsPending()).isTrue();
        when(sellers.byId(8L)).thenReturn(new Lookup(Found.FOUND, BEE_SHOP));
        orderEvents.publishPending();
        verify(notifications).sellerOrderEmail(argThat(e -> e.key().equals("suborder-" + bees + ":NEW_ORDER")
                && e.to().equals("bee@example.test")));
        verify(notifications, times(2)).sellerOrderEmail(any());
        assertThat(orders.findById(id).orElseThrow().isEventsPending()).isFalse();

        // a package shipping, in an order of several: its own email
        json(noir, post("/seller/orders/" + noirs + "/ship"), "{\"carrier\":\"TCS\",\"trackingNumber\":\"T1\"}");
        orderEvents.publishPending();
        ArgumentCaptor<OrderEmail> emails = ArgumentCaptor.forClass(OrderEmail.class);
        verify(notifications, atLeastOnce()).orderEmail(emails.capture());
        OrderEmail shipped = emails.getAllValues().getLast();
        assertThat(shipped.key()).isEqualTo("order-" + id + ":PACKAGE_SHIPPED:3");
        assertThat(shipped.event()).isEqualTo("PACKAGE_SHIPPED");
        assertThat(shipped.order().pkg().seller()).isEqualTo("Noir Coffee");
        assertThat(shipped.order().pkg().trackingNumber()).isEqualTo("T1");
        assertThat(shipped.order().pkg().count()).isEqualTo(3);

        // the store stops Bee's package: the customer hears, and so does Bee (it wasn't their call)
        json(admin, post("/admin/orders/" + id + "/packages/" + bees + "/reject"), "{\"reason\":\"Candles can't be posted\"}")
                .andExpect(status().isOk());
        orderEvents.publishPending();
        verify(notifications).orderEmail(argThat(e -> e.key().equals("order-" + id + ":PACKAGE_REJECTED:2")
                && e.order().pkg().rejectReason().equals("Candles can't be posted")));
        verify(notifications).sellerOrderEmail(argThat(e -> e.key().equals("suborder-" + bees + ":CANCELLED")
                && "Candles can't be posted".equals(e.note())));
        as(bee, get("/seller/orders/" + bees)).andExpect(jsonPath("$.rejectedByStore").value(true));
        // nothing sent twice
        orderEvents.publishPending();
        verify(notifications, times(3)).sellerOrderEmail(any());

        // a package that arrived before its email could go out is still announced as sent
        long store = packageId(order, 0);
        json(admin, patch("/admin/orders/" + id + "/packages/" + store), "{\"status\":\"DELIVERED\"}").andExpect(status().isOk());
        orderEvents.publishPending();
        verify(notifications).orderEmail(argThat(e -> e.key().equals("order-" + id + ":PACKAGE_SHIPPED:1")
                && e.order().pkg().seller() == null));
    }

    @Test
    void financeHearsWhatEachShopEarnedOnceItsPackageArrives() throws Exception {
        // $10 premium delivery and the $2.50 cash fee are shared by value: 40 for the store, 30 for Noir
        String placed = json(jane, post("/payment/cash-on-delivery"), order("""
                [{"productId":1,"quantity":1},{"productId":2,"quantity":1}]""", null).replace("STANDARD", "PREMIUM"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(placed, "$.orderId")).longValue();
        assertThat(jdbc.queryForMap("select category_id, category_name from customer_order_item where order_id = ? and product_id = 2", id))
                .containsEntry("CATEGORY_ID", 31L).containsEntry("CATEGORY_NAME", "Kitchen");
        long noirs = packageId(as(jane, get("/orders/" + id)).andReturn().getResponse().getContentAsString(), 1);
        orderEvents.publishPending();
        verify(finance, never()).packageEarnings(any()); // nothing earned before it arrives

        json(noir, post("/seller/orders/" + noirs + "/ship"), "{\"carrier\":\"TCS\"}").andExpect(status().isOk());
        json(noir, post("/seller/orders/" + noirs + "/deliver"), "{}").andExpect(status().isOk());
        when(finance.packageEarnings(any())).thenReturn(false, true); // finance-service down once: asked again
        orderEvents.publishPending();
        assertThat(orders.findById(id).orElseThrow().isEventsPending()).isTrue();
        orderEvents.publishPending();
        ArgumentCaptor<PackageEarnings> sent = ArgumentCaptor.forClass(PackageEarnings.class);
        verify(finance, times(2)).packageEarnings(sent.capture());
        PackageEarnings e = sent.getValue();
        assertThat(e.subOrderId()).isEqualTo(noirs);
        assertThat(e.reference()).isEqualTo(id + "-2");
        assertThat(e.sellerId()).isEqualTo(7L);
        assertThat(e.paymentMethod()).isEqualTo("CASH_ON_DELIVERY");
        assertThat(e.itemsCents()).isEqualTo(3000);
        assertThat(e.deliveryCents()).isEqualTo(536); // 30/70 of 12.50, the odd cent to the larger remainder
        assertThat(e.cashCollectedCents()).isEqualTo(3536); // what Noir's courier took
        assertThat(e.held()).isFalse();
        assertThat(e.settlesAt()).isEqualTo(e.deliveredAt().plus(java.time.Duration.ofDays(30)));
        assertThat(e.lines()).singleElement().satisfies(l -> {
            assertThat(l.productName()).isEqualTo("Pour-over Kettle");
            assertThat(l.categoryId()).isEqualTo(31L);
            assertThat(l.categoryName()).isEqualTo("Kitchen");
            assertThat(l.lineTotalCents()).isEqualTo(3000);
        });

        // the rest of the order going ahead changes nothing for Noir: not sent again
        json(admin, post("/admin/orders/" + id + "/cash-received"), "{}").andExpect(status().isOk());
        orderEvents.publishPending();
        verify(finance, times(2)).packageEarnings(any());

        // a return of Noir's kettle holds its earnings; once refunded, the refund comes off
        String returnable = as(jane, get("/orders/" + id + "/returns")).andReturn().getResponse().getContentAsString();
        long kettle = ((Number) JsonPath.<List<Object>>read(returnable, "$.items[?(@.productName=='Pour-over Kettle')].orderItemId").getFirst()).longValue();
        String created = json(jane, post("/orders/" + id + "/returns"),
                "{\"items\":[{\"orderItemId\":%d,\"quantity\":1}],\"reason\":\"DAMAGED\"}".formatted(kettle))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long returnId = ((Number) JsonPath.read(created, "$.id")).longValue();
        orderEvents.publishPending();
        verify(finance, times(3)).packageEarnings(sent.capture());
        assertThat(sent.getValue().held()).isTrue();

        json(admin, post("/admin/returns/" + returnId + "/refund"), "{\"amount\":30.00,\"restock\":false}").andExpect(status().isOk());
        orderEvents.publishPending();
        verify(finance, times(4)).packageEarnings(sent.capture());
        PackageEarnings refunded = sent.getValue();
        assertThat(refunded.held()).isFalse();
        assertThat(refunded.refunds()).singleElement().satisfies(r -> {
            assertThat(r.returnId()).isEqualTo(returnId);
            assertThat(r.amountCents()).isEqualTo(3000);
            assertThat(r.lines()).singleElement().satisfies(l -> assertThat(l.orderItemId()).isEqualTo(kettle));
        });

        // the store's own package is never sent
        assertThat(sent.getAllValues()).allSatisfy(x -> assertThat(x.sellerId()).isEqualTo(7L));
    }

    @Test
    void adminsFilterByShopAndOlderOrdersGetAPackage() throws Exception {
        long mixed = cashOrder(jane, "[{\"productId\":1,\"quantity\":1},{\"productId\":2,\"quantity\":1}]", null);
        long storeOnly = cashOrder(jane, "[{\"productId\":1,\"quantity\":1}]", null);
        as(admin, get("/admin/orders?seller=shops")).andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].orderId").value(mixed))
                .andExpect(jsonPath("$.items[0].sellers[0]").value("Noir Coffee"));
        as(admin, get("/admin/orders?seller=store")).andExpect(jsonPath("$.total").value(2));
        as(admin, get("/admin/orders?seller=8")).andExpect(jsonPath("$.total").value(0));
        as(admin, get("/admin/orders?seller=bogus")).andExpect(status().isBadRequest());

        // an order from before packages: startup gives it one, at the step it had reached
        jdbc.update("update customer_order_item set sub_order_id = null where order_id = ?", storeOnly);
        jdbc.update("delete from customer_sub_order where order_id = ?", storeOnly);
        jdbc.update("update customer_order set fulfillment_status = 'SHIPPED', carrier = 'UPS', tracking_number = '1Z9' where id = ?", storeOnly);
        backfill.fillIn();
        backfill.fillIn(); // once only
        as(admin, get("/admin/orders/" + storeOnly))
                .andExpect(jsonPath("$.packages.length()").value(1))
                .andExpect(jsonPath("$.packages[0].status").value("SHIPPED"))
                .andExpect(jsonPath("$.packages[0].trackingNumber").value("1Z9"))
                .andExpect(jsonPath("$.packages[0].items[0].productName").value("Linen Dress"));
        // the whole-order status change still works, for every package at once
        json(admin, patch("/admin/orders/" + mixed + "/fulfillment"), "{\"status\":\"PROCESSING\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.packages[0].status").value("ACCEPTED"))
                .andExpect(jsonPath("$.packages[1].status").value("ACCEPTED"));
        CustomerOrder saved = orders.findById(mixed).orElseThrow();
        assertThat(saved.getSubOrders()).hasSize(2);
    }

    // ---- helpers ----

    private static PaymentIntentDetails intent(String id, String status, long amount, Long orderId) {
        return new PaymentIntentDetails(id, id + "_secret", status, amount, "usd", String.valueOf(orderId), null,
                "succeeded".equals(status) ? "ch_" + id : null, "txn_1", "https://pay.stripe.com/receipts/x",
                "visa", "4242", 12L, 2030L, 0);
    }

    private static String token(String user, String role) {
        return Jwts.builder().subject(user).claim("roles", List.of(role))
                .expiration(new Date(System.currentTimeMillis() + 600_000)) // made before the context starts
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8))).compact();
    }

    private ResultActions as(String token, MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.header("Authorization", "Bearer " + token));
    }

    private ResultActions json(String token, MockHttpServletRequestBuilder request, String body) throws Exception {
        return as(token, request.contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static String order(String items, String code) {
        return """
                {"items":%s,"shippingOption":"STANDARD","discountCode":%s,"shippingAddress":{"firstName":"Jane",
                 "lastName":"Doe","email":"Jane@Example.com","addressLine1":"1 Main St","city":"Austin","stateCode":"TX",
                 "zipCode":"73301","phoneNumber":"(512) 555-0100"}}""".formatted(items, code == null ? "null" : "\"" + code + "\"");
    }

    private long cashOrder(String token, String items, String code) throws Exception {
        String body = json(token, post("/payment/cash-on-delivery"), order(items, code))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.orderId")).longValue();
    }

    private static long packageId(String orderJson, int index) {
        return ((Number) JsonPath.read(orderJson, "$.packages[" + index + "].id")).longValue();
    }
}
