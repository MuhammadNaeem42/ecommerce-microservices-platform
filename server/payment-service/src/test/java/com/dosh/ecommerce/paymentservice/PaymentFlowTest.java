package com.dosh.ecommerce.paymentservice;

import com.jayway.jsonpath.JsonPath;
import com.dosh.ecommerce.paymentservice.client.CatalogClient;
import com.dosh.ecommerce.paymentservice.client.CatalogClient.CatalogProduct;
import com.dosh.ecommerce.paymentservice.client.CatalogClient.CatalogVariant;
import com.dosh.ecommerce.paymentservice.client.CatalogClient.StockLine;
import com.dosh.ecommerce.paymentservice.client.CatalogClient.ReserveOutcome;
import com.dosh.ecommerce.paymentservice.client.DiscountClient;
import com.dosh.ecommerce.paymentservice.client.DiscountClient.Quote;
import com.dosh.ecommerce.paymentservice.client.NotificationClient;
import com.dosh.ecommerce.paymentservice.client.NotificationClient.OrderEmail;
import com.dosh.ecommerce.paymentservice.client.RecommendationClient;
import com.dosh.ecommerce.paymentservice.exception.ApiException;
import com.dosh.ecommerce.paymentservice.entity.CustomerOrder;
import com.dosh.ecommerce.paymentservice.gateway.PaymentGateway;
import com.dosh.ecommerce.paymentservice.gateway.PaymentGateway.*;
import com.dosh.ecommerce.paymentservice.repository.CustomerOrderRepository;
import com.dosh.ecommerce.paymentservice.repository.OrderRefundRepository;
import com.dosh.ecommerce.paymentservice.repository.OrderReturnRepository;
import com.dosh.ecommerce.paymentservice.service.OrderEvents;
import com.dosh.ecommerce.paymentservice.service.StockSyncService;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class PaymentFlowTest {

    private static final String SECRET = "unit-test-secret-unit-test-secret";

    @Autowired private MockMvc mvc;
    @Autowired private CustomerOrderRepository orders;
    @Autowired private OrderRefundRepository refunds;
    @Autowired private OrderReturnRepository returns;
    @Autowired private StockSyncService stockSync;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private OrderEvents orderEvents;

    @MockitoBean private PaymentGateway gateway;
    @MockitoBean private CatalogClient catalog;
    @MockitoBean private DiscountClient discounts;
    @MockitoBean private RecommendationClient recommendations;
    @MockitoBean private NotificationClient notifications;

    private final AtomicLong refundIds = new AtomicLong();

    @BeforeEach
    void setUp() {
        returns.deleteAll();
        refunds.deleteAll();
        orders.deleteAll();
        when(gateway.isConfigured()).thenReturn(true);
        when(gateway.publishableKey()).thenReturn("pk_test_unit");
        when(catalog.lookup(anyCollection())).thenReturn(Map.of(
                1L, new CatalogProduct(1L, "Linen Dress", new BigDecimal("40.00"), "/images/a.jpg", "Acme", 5, true),
                2L, new CatalogProduct(2L, "Oxford Shirt", new BigDecimal("25.50"), "/images/b.jpg", "Zen", 1, true),
                3L, new CatalogProduct(3L, "Old Coat", new BigDecimal("90.00"), null, "Acme", 9, false),
                4L, new CatalogProduct(4L, "Wool Scarf", new BigDecimal("15.00"), "/images/d.jpg", "Zen", 20, true),
                5L, new CatalogProduct(5L, "Cotton Tee", new BigDecimal("20.00"), "/images/e.jpg", "Acme", 3, true,
                        List.of(new CatalogVariant(51L, "Black", "M", 2), new CatalogVariant(52L, "Black", "L", 1),
                                new CatalogVariant(53L, "Black", "S", 0)))));
        when(catalog.reserve(anyString(), anyList())).thenReturn(ReserveOutcome.RESERVED);
        when(catalog.release(anyString())).thenReturn(true);
        when(recommendations.orderPlaced(anyString(), anyList(), any())).thenReturn(true);
        when(recommendations.orderWithdrawn(anyString())).thenReturn(true);
        when(notifications.orderEmail(any())).thenReturn(true);
        when(discounts.confirm(anyString())).thenReturn(true);
        when(discounts.release(anyString())).thenReturn(true);
        when(gateway.createPaymentIntent(any())).thenAnswer(inv -> {
            PaymentIntentCommand c = inv.getArgument(0);
            return intent("pi_" + c.orderId(), "requires_payment_method", c.amountCents(), String.valueOf(c.orderId()), null, 0);
        });
        when(gateway.createRefund(anyString(), anyLong(), anyString(), any()))
                .thenAnswer(inv -> new RefundDetails("re_" + refundIds.incrementAndGet(), "succeeded", null));
    }

    private static PaymentIntentDetails intent(String id, String status, long amount, String orderId, String error,
                                               long refunded) {
        return new PaymentIntentDetails(id, id + "_secret", status, amount, "usd", orderId, error,
                "succeeded".equals(status) ? "ch_" + id : null, "txn_1", "https://pay.stripe.com/receipts/x",
                "visa", "4242", 12L, 2030L, refunded);
    }

    private static String token(String user, String role) {
        return Jwts.builder().subject(user).claim("roles", List.of(role))
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8))).compact();
    }

    private ResultActions as(String token, MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(token == null ? request : request.header("Authorization", "Bearer " + token));
    }

    private static final String ADDRESS = """
            {"firstName":"Jane","lastName":"Doe","email":"Jane@Example.com","addressLine1":"1 Main St",
             "city":"Austin","stateCode":"TX","zipCode":"73301","phoneNumber":"(512) 555-0100"}""";

    /** Creates an order and returns its id. */
    private long checkout(String token, String items, String shipping) throws Exception {
        String body = as(token, post("/payment/intent").contentType(MediaType.APPLICATION_JSON).content("""
                {"items":%s,"shippingOption":"%s","shippingAddress":%s}""".formatted(items, shipping, ADDRESS)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.orderId")).longValue();
    }

    /** Places a cash on delivery order and returns its id. */
    private long cashOrder(String token, String items) throws Exception {
        String body = as(token, post("/payment/cash-on-delivery").contentType(MediaType.APPLICATION_JSON).content("""
                {"items":%s,"shippingOption":"STANDARD","shippingAddress":%s}""".formatted(items, ADDRESS)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.orderId")).longValue();
    }

    private void pay(long orderId, String status, String error) throws Exception {
        CustomerOrder o = orders.findById(orderId).orElseThrow();
        when(gateway.retrievePaymentIntent("pi_" + orderId))
                .thenReturn(intent("pi_" + orderId, status, o.getTotalCents(), String.valueOf(orderId), error, 0));
        mvc.perform(post("/payment/confirm").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":%d,\"paymentIntentId\":\"pi_%d\"}".formatted(orderId, orderId)))
                .andExpect(status().isOk());
    }

    @Test
    void configExposesPublishableKeyAndDeliveryOptions() throws Exception {
        mvc.perform(get("/payment/config"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.publishableKey").value("pk_test_unit"))
                .andExpect(jsonPath("$.shippingOptions", hasSize(3)))
                .andExpect(jsonPath("$.shippingOptions[1].price").value(10.0))
                .andExpect(jsonPath("$.cashOnDelivery.enabled").value(true))
                .andExpect(jsonPath("$.cashOnDelivery.fee").value(2.5))
                .andExpect(jsonPath("$.cashOnDelivery.maxOrderTotal").value(200.0));
    }

    @Test
    void checkoutIsPricedFromTheCatalogAndChecksStock() throws Exception {
        String body = mvc.perform(post("/payment/intent").contentType(MediaType.APPLICATION_JSON).content("""
                        {"items":[{"productId":1,"quantity":2},{"productId":2,"quantity":1},{"productId":1,"quantity":1}],
                         "shippingOption":"PREMIUM","shippingAddress":%s}""".formatted(ADDRESS)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.subtotal").value(145.50))
                .andExpect(jsonPath("$.deliveryCharge").value(10.0))
                .andExpect(jsonPath("$.total").value(155.50))
                .andExpect(jsonPath("$.clientSecret").isString())
                .andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(body, "$.orderId")).longValue();
        CustomerOrder order = orders.findById(id).orElseThrow();
        assertThat(order.getTotalCents()).isEqualTo(15550);
        assertThat(order.getUsername()).isNull();
        assertThat(order.getCustomerEmail()).isEqualTo("jane@example.com");
        assertThat(order.getItems()).hasSize(2);

        // more than in stock, inactive product, unknown product
        mvc.perform(post("/payment/intent").contentType(MediaType.APPLICATION_JSON).content("""
                        {"items":[{"productId":2,"quantity":2}],"shippingOption":"STANDARD","shippingAddress":%s}""".formatted(ADDRESS)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("Only 1 of Oxford Shirt left."));
        mvc.perform(post("/payment/intent").contentType(MediaType.APPLICATION_JSON).content("""
                        {"items":[{"productId":3,"quantity":1},{"productId":99,"quantity":1}],"shippingOption":"STANDARD","shippingAddress":%s}""".formatted(ADDRESS)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.details['3']").value("Old Coat is no longer available."))
                .andExpect(jsonPath("$.details['99']").value("This product is no longer available."));
        mvc.perform(post("/payment/intent").contentType(MediaType.APPLICATION_JSON).content("""
                        {"items":[],"shippingOption":"STANDARD","shippingAddress":{"zipCode":"x"}}"""))
                .andExpect(status().isBadRequest());
    }

    private ResultActions tryCheckout(String items) throws Exception {
        return mvc.perform(post("/payment/intent").contentType(MediaType.APPLICATION_JSON).content("""
                {"items":%s,"shippingOption":"STANDARD","shippingAddress":%s}""".formatted(items, ADDRESS)));
    }

    @Test
    void sizesAndColoursAreCheckedAndKeptOnTheOrder() throws Exception {
        tryCheckout("[{\"productId\":5,\"quantity\":1}]").andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("Choose a size for Cotton Tee."));
        tryCheckout("[{\"productId\":5,\"variantId\":53,\"quantity\":1}]").andExpect(status().isConflict())
                .andExpect(jsonPath("$.details['5:53']").value("Cotton Tee (Black, S) is sold out."));
        // two lines of the same size add up
        tryCheckout("[{\"productId\":5,\"variantId\":51,\"quantity\":2},{\"productId\":5,\"variantId\":51,\"quantity\":1}]")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("Only 2 of Cotton Tee (Black, M) left."));
        tryCheckout("[{\"productId\":5,\"variantId\":99,\"quantity\":1}]").andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("Cotton Tee is no longer sold in the option you chose. Choose another."));
        tryCheckout("[{\"productId\":1,\"variantId\":51,\"quantity\":1}]").andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("Linen Dress has changed. Remove it from your bag and add it again."));
        assertThat(orders.count()).isZero();

        String jane = token("jane", "USER");
        long id = cashOrder(jane, "[{\"productId\":5,\"variantId\":51,\"quantity\":2},"
                + "{\"productId\":5,\"variantId\":52,\"quantity\":1},{\"productId\":1,\"quantity\":1}]");
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<StockLine>> lines = ArgumentCaptor.forClass(List.class);
        verify(catalog).reserve(eq("order-" + id), lines.capture());
        assertThat(lines.getValue()).containsExactlyInAnyOrder(new StockLine(5L, 51L, 2), new StockLine(5L, 52L, 1),
                new StockLine(1L, null, 1));
        as(jane, get("/orders/" + id))
                .andExpect(jsonPath("$.subtotal").value(100.0))
                .andExpect(jsonPath("$.items[0].color").value("Black"))
                .andExpect(jsonPath("$.items[0].size").value("M"))
                .andExpect(jsonPath("$.items[0].variantId").value(51))
                .andExpect(jsonPath("$.items[2].size").doesNotExist());
    }

    @Test
    void checkoutIsRefusedWhenStripeIsNotConfigured() throws Exception {
        when(gateway.isConfigured()).thenReturn(false);
        mvc.perform(post("/payment/intent").contentType(MediaType.APPLICATION_JSON).content("""
                        {"items":[{"productId":1,"quantity":1}],"shippingOption":"STANDARD","shippingAddress":%s}""".formatted(ADDRESS)))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void successfulPaymentMarksOrderPaidAndTakesStock() throws Exception {
        long id = checkout(token("jane", "USER"), "[{\"productId\":1,\"quantity\":2}]", "STANDARD");
        pay(id, "succeeded", null);

        CustomerOrder order = orders.findById(id).orElseThrow();
        assertThat(order.getPaymentStatus().name()).isEqualTo("PAID");
        assertThat(order.getStockStatus().name()).isEqualTo("RESERVED");
        assertThat(order.getCardLast4()).isEqualTo("4242");
        assertThat(order.getUsername()).isEqualTo("jane");
        verify(catalog).reserve(eq("order-" + id), argThat(lines -> lines.size() == 1 && lines.getFirst().quantity() == 2));

        // confirming again (or a webhook) does not take stock twice
        pay(id, "succeeded", null);
        verify(catalog, times(1)).reserve(anyString(), anyList());
    }

    @Test
    void declinedCardCanBeRetried() throws Exception {
        long id = checkout(null, "[{\"productId\":1,\"quantity\":1}]", "STANDARD");
        pay(id, "requires_payment_method", "Your card was declined.");
        assertThat(orders.findById(id).orElseThrow().getPaymentStatus().name()).isEqualTo("PAYMENT_FAILED");
        verify(catalog, never()).reserve(anyString(), anyList());

        pay(id, "succeeded", null);
        assertThat(orders.findById(id).orElseThrow().getPaymentStatus().name()).isEqualTo("PAID");
    }

    @Test
    void amountMismatchIsNotAcceptedAsPaid() throws Exception {
        long id = checkout(null, "[{\"productId\":1,\"quantity\":1}]", "STANDARD");
        when(gateway.retrievePaymentIntent("pi_" + id)).thenReturn(intent("pi_" + id, "succeeded", 100, String.valueOf(id), null, 0));
        mvc.perform(post("/payment/confirm").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":%d,\"paymentIntentId\":\"pi_%d\"}".formatted(id, id)))
                .andExpect(jsonPath("$.paymentStatus").value("PAYMENT_FAILED"));
        mvc.perform(post("/payment/confirm").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":%d,\"paymentIntentId\":\"pi_other\"}".formatted(id)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void stockIsRetriedWhenTheCatalogWasDown() throws Exception {
        when(catalog.reserve(anyString(), anyList())).thenReturn(ReserveOutcome.UNAVAILABLE);
        long id = checkout(null, "[{\"productId\":1,\"quantity\":1}]", "STANDARD");
        pay(id, "succeeded", null);
        assertThat(orders.findById(id).orElseThrow().getStockStatus().name()).isEqualTo("NOT_RESERVED");

        jdbc.update("update customer_order set paid_at = ? where id = ?", Instant.now().minus(5, ChronoUnit.MINUTES), id);
        when(catalog.reserve(anyString(), anyList())).thenReturn(ReserveOutcome.RESERVED);
        stockSync.retryPending();
        assertThat(orders.findById(id).orElseThrow().getStockStatus().name()).isEqualTo("RESERVED");
    }

    @Test
    void soldOutAfterPaymentIsCancelledAndRefundedAutomatically() throws Exception {
        when(catalog.reserve(anyString(), anyList())).thenReturn(ReserveOutcome.SHORTAGE);
        long id = checkout(null, "[{\"productId\":1,\"quantity\":1}]", "EXPRESS");
        pay(id, "succeeded", null);

        CustomerOrder order = orders.findById(id).orElseThrow();
        assertThat(order.getStockStatus().name()).isEqualTo("SHORTAGE");
        assertThat(order.getFulfillmentStatus().name()).isEqualTo("CANCELLED");
        assertThat(order.getPaymentStatus().name()).isEqualTo("REFUNDED");
        verify(gateway).createRefund(eq("pi_" + id), eq(5500L), anyString(), eq("Sold out"));
        assertThat(refunds.findByOrderIdOrderByIdAsc(id)).singleElement()
                .satisfies(r -> assertThat(r.getCreatedBy()).isEqualTo("system"));
    }

    @Test
    void customersSeeOnlyTheirOwnOrders() throws Exception {
        long janes = checkout(token("jane", "USER"), "[{\"productId\":1,\"quantity\":1}]", "STANDARD");
        long bobs = checkout(token("bob", "USER"), "[{\"productId\":1,\"quantity\":1}]", "STANDARD");
        pay(janes, "succeeded", null);
        pay(bobs, "succeeded", null);

        mvc.perform(get("/orders")).andExpect(status().isUnauthorized());
        as(token("jane", "USER"), get("/orders"))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].orderId").value(janes))
                .andExpect(jsonPath("$[0].fulfillmentStatus").value("UNFULFILLED"));
        as(token("jane", "USER"), get("/orders/" + bobs)).andExpect(status().isNotFound());
    }

    private ResultActions track(String body) throws Exception {
        return mvc.perform(post("/orders/track").contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void guestsTrackTheirOrderWithItsNumberAndEmail() throws Exception {
        long guest = checkout(null, "[{\"productId\":5,\"variantId\":51,\"quantity\":2}]", "STANDARD");
        String own = "{\"orderNumber\":%d,\"email\":\" jane@EXAMPLE.com \"}".formatted(guest);

        // the email is the key: a wrong one and an unknown number get the same answer
        track("{\"orderNumber\":%d,\"email\":\"bob@example.com\"}".formatted(guest))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value(containsString("couldn't find an order with that number and email")));
        track("{\"orderNumber\":999999,\"email\":\"jane@example.com\"}")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value(containsString("couldn't find an order with that number and email")));
        track("{\"orderNumber\":null,\"email\":\"nope\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details.orderNumber").value("Enter your order number"))
                .andExpect(jsonPath("$.details.email").value("Enter a valid email"));

        track(own).andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentStatus").value("PENDING_PAYMENT"));
        pay(guest, "succeeded", null);
        as(token("admin", "ADMIN"), patch("/admin/orders/" + guest + "/fulfillment").contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"SHIPPED\",\"carrier\":\"UPS\",\"trackingNumber\":\"1Z999\"}"))
                .andExpect(status().isOk());

        track(own).andExpect(status().isOk())
                .andExpect(jsonPath("$.orderId").value(guest))
                .andExpect(jsonPath("$.paymentStatus").value("PAID"))
                .andExpect(jsonPath("$.fulfillmentStatus").value("SHIPPED"))
                .andExpect(jsonPath("$.carrier").value("UPS"))
                .andExpect(jsonPath("$.trackingNumber").value("1Z999"))
                .andExpect(jsonPath("$.items[0].option").value("Black, M"))
                .andExpect(jsonPath("$.items[0].quantity").value(2))
                .andExpect(jsonPath("$.city").value("Austin"))
                .andExpect(jsonPath("$.accountOrder").value(false))
                // only the town: never the street, phone or card
                .andExpect(jsonPath("$.shippingAddress").doesNotExist())
                .andExpect(jsonPath("$.addressLine1").doesNotExist())
                .andExpect(jsonPath("$.card").doesNotExist());

        long janes = checkout(token("jane", "USER"), "[{\"productId\":1,\"quantity\":1}]", "STANDARD");
        track("{\"orderNumber\":%d,\"email\":\"jane@example.com\"}".formatted(janes))
                .andExpect(jsonPath("$.accountOrder").value(true));
    }

    @Test
    void adminFulfilsRefundsAndCancels() throws Exception {
        String admin = token("boss", "ADMIN");
        long shipped = checkout(null, "[{\"productId\":1,\"quantity\":2}]", "STANDARD");   // 80.00
        long cancelled = checkout(null, "[{\"productId\":2,\"quantity\":1}]", "PREMIUM");  // 35.50
        long abandoned = checkout(null, "[{\"productId\":1,\"quantity\":1}]", "STANDARD");
        pay(shipped, "succeeded", null);
        pay(cancelled, "succeeded", null);

        as(token("jane", "USER"), get("/admin/orders")).andExpect(status().isForbidden());

        as(admin, get("/admin/orders"))
                .andExpect(jsonPath("$.total").value(2));
        as(admin, get("/admin/orders").param("includeUnpaid", "true"))
                .andExpect(jsonPath("$.total").value(3));
        as(admin, get("/admin/orders").param("q", "#" + abandoned).param("includeUnpaid", "true"))
                .andExpect(jsonPath("$.items[0].paymentStatus").value("PENDING_PAYMENT"));
        as(admin, get("/admin/orders").param("q", "jane doe"))
                .andExpect(jsonPath("$.total").value(2));

        as(admin, patch("/admin/orders/" + shipped + "/fulfillment").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"SHIPPED\",\"carrier\":\"UPS\",\"trackingNumber\":\"1Z999\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fulfillmentStatus").value("SHIPPED"))
                .andExpect(jsonPath("$.trackingNumber").value("1Z999"))
                .andExpect(jsonPath("$.shippedAt").isString());
        as(admin, patch("/admin/orders/" + abandoned + "/fulfillment").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"SHIPPED\"}"))
                .andExpect(status().isConflict());

        // partial refund, then too much
        as(admin, post("/admin/orders/" + shipped + "/refunds").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":20.00,\"reason\":\"Damaged box\"}"))
                .andExpect(jsonPath("$.paymentStatus").value("PARTIALLY_REFUNDED"))
                .andExpect(jsonPath("$.refunded").value(20.0))
                .andExpect(jsonPath("$.refunds[0].reason").value("Damaged box"))
                .andExpect(jsonPath("$.refunds[0].createdBy").value("boss"));
        as(admin, post("/admin/orders/" + shipped + "/refunds").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":60.01}"))
                .andExpect(status().isBadRequest());
        as(admin, post("/admin/orders/" + shipped + "/cancel").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isConflict());

        // cancel: refunds the rest and returns stock
        as(admin, post("/admin/orders/" + cancelled + "/cancel").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Customer asked\"}"))
                .andExpect(jsonPath("$.fulfillmentStatus").value("CANCELLED"))
                .andExpect(jsonPath("$.paymentStatus").value("REFUNDED"))
                .andExpect(jsonPath("$.stockStatus").value("RELEASED"))
                .andExpect(jsonPath("$.cancelReason").value("Customer asked"));
        verify(gateway).createRefund(eq("pi_" + cancelled), eq(3550L), anyString(), eq("Customer asked"));
        verify(catalog).release("order-" + cancelled);

        // a Stripe failure is recorded and reported
        when(gateway.createRefund(anyString(), anyLong(), anyString(), any()))
                .thenThrow(new com.dosh.ecommerce.paymentservice.exception.ApiException(
                        org.springframework.http.HttpStatus.BAD_GATEWAY, "Stripe refused the refund: insufficient balance"));
        as(admin, post("/admin/orders/" + shipped + "/refunds").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadGateway());
        as(admin, get("/admin/orders/" + shipped))
                .andExpect(jsonPath("$.refunds[1].status").value("FAILED"))
                .andExpect(jsonPath("$.refunded").value(20.0));
    }

    @Test
    void dashboardStatsComeFromPaidOrders() throws Exception {
        long a = checkout(null, "[{\"productId\":1,\"quantity\":2}]", "STANDARD"); // 80.00
        long b = checkout(null, "[{\"productId\":1,\"quantity\":1},{\"productId\":2,\"quantity\":1}]", "PREMIUM"); // 75.50
        checkout(null, "[{\"productId\":2,\"quantity\":1}]", "STANDARD"); // unpaid, not counted
        pay(a, "succeeded", null);
        pay(b, "succeeded", null);
        as(token("boss", "ADMIN"), post("/admin/orders/" + a + "/refunds").contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\":10}")).andExpect(status().isOk());

        as(token("boss", "ADMIN"), get("/admin/stats").param("days", "7").param("timeZone", "Asia/Karachi"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orders").value(2))
                .andExpect(jsonPath("$.grossSales").value(155.50))
                .andExpect(jsonPath("$.refunds").value(10.0))
                .andExpect(jsonPath("$.netSales").value(145.50))
                .andExpect(jsonPath("$.averageOrderValue").value(77.75))
                .andExpect(jsonPath("$.awaitingFulfillment").value(2))
                .andExpect(jsonPath("$.timeZone").value("Asia/Karachi"))
                .andExpect(jsonPath("$.daily", hasSize(7)))
                .andExpect(jsonPath("$.daily[6].orders").value(2))
                .andExpect(jsonPath("$.topProducts[0].name").value("Linen Dress"))
                .andExpect(jsonPath("$.topProducts[0].quantity").value(3));
    }

    @Test
    void webhookSyncsRefundsMadeInTheStripeDashboard() throws Exception {
        long id = checkout(null, "[{\"productId\":1,\"quantity\":1}]", "STANDARD");
        pay(id, "succeeded", null);

        when(gateway.parseWebhookEvent("payload", "sig")).thenReturn(new WebhookEvent("charge.refunded", "pi_" + id));
        when(gateway.retrievePaymentIntent("pi_" + id)).thenReturn(intent("pi_" + id, "succeeded", 4000, String.valueOf(id), null, 1500));
        mvc.perform(post("/payment/webhook").header("Stripe-Signature", "sig").content("payload"))
                .andExpect(status().isOk());
        CustomerOrder order = orders.findById(id).orElseThrow();
        assertThat(order.getRefundedCents()).isEqualTo(1500);
        assertThat(order.getPaymentStatus().name()).isEqualTo("PARTIALLY_REFUNDED");

        mvc.perform(post("/payment/webhook").content("payload")).andExpect(status().isBadRequest());
    }

    @Test
    void cashOnDeliveryWorksWithoutStripeAndTakesStockAtOnce() throws Exception {
        when(gateway.isConfigured()).thenReturn(false);
        String jane = token("jane", "USER");

        // guests have to sign in: the order holds stock before anyone pays
        mvc.perform(post("/payment/cash-on-delivery").contentType(MediaType.APPLICATION_JSON).content("""
                        {"items":[{"productId":1,"quantity":1}],"shippingOption":"STANDARD","shippingAddress":%s}""".formatted(ADDRESS)))
                .andExpect(status().isUnauthorized());

        String body = as(jane, post("/payment/cash-on-delivery").contentType(MediaType.APPLICATION_JSON).content("""
                        {"items":[{"productId":1,"quantity":2}],"shippingOption":"PREMIUM","shippingAddress":%s}""".formatted(ADDRESS)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.paymentStatus").value("CASH_DUE"))
                .andExpect(jsonPath("$.paymentMethod").value("CASH_ON_DELIVERY"))
                .andExpect(jsonPath("$.stockStatus").value("RESERVED"))
                .andExpect(jsonPath("$.subtotal").value(80.0))
                .andExpect(jsonPath("$.deliveryCharge").value(10.0))
                .andExpect(jsonPath("$.paymentFee").value(2.5))
                .andExpect(jsonPath("$.total").value(92.5))
                .andExpect(jsonPath("$.cancellable").value(true))
                .andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(body, "$.orderId")).longValue();
        verify(catalog).reserve(eq("order-" + id), argThat(lines -> lines.getFirst().quantity() == 2));

        // the customer saw another total: nothing is placed
        as(jane, post("/payment/cash-on-delivery").contentType(MediaType.APPLICATION_JSON).content("""
                        {"items":[{"productId":4,"quantity":1}],"shippingOption":"STANDARD","shippingAddress":%s,
                         "expectedTotal":14.00}""".formatted(ADDRESS)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("Prices changed since you added these items. The total is now 17.50 USD. Check your bag, then place the order again."));
        assertThat(orders.count()).isEqualTo(1);
        verify(gateway, never()).createPaymentIntent(any());

        as(jane, get("/orders")).andExpect(jsonPath("$[0].orderId").value(id));
        as(token("boss", "ADMIN"), get("/admin/orders")).andExpect(jsonPath("$.items[0].paymentMethod").value("CASH_ON_DELIVERY"));

        // over the cap, and then too many unpaid cash orders on the way
        as(jane, post("/payment/cash-on-delivery").contentType(MediaType.APPLICATION_JSON).content("""
                        {"items":[{"productId":1,"quantity":5}],"shippingOption":"STANDARD","shippingAddress":%s}""".formatted(ADDRESS)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("Cash on delivery is available for orders up to 200.00 USD. Pay by card instead."));
        cashOrder(jane, "[{\"productId\":4,\"quantity\":1}]");
        as(jane, post("/payment/cash-on-delivery").contentType(MediaType.APPLICATION_JSON).content("""
                        {"items":[{"productId":4,"quantity":1}],"shippingOption":"STANDARD","shippingAddress":%s}""".formatted(ADDRESS)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("You already have 2 cash on delivery orders on the way. Pay by card, or wait until one is delivered."));
    }

    @Test
    void cashOrderIsDroppedWhenAnItemSellsOutDuringCheckout() throws Exception {
        when(catalog.reserve(anyString(), anyList())).thenReturn(ReserveOutcome.SHORTAGE);
        as(token("jane", "USER"), post("/payment/cash-on-delivery").contentType(MediaType.APPLICATION_JSON).content("""
                        {"items":[{"productId":1,"quantity":1}],"shippingOption":"STANDARD","shippingAddress":%s}""".formatted(ADDRESS)))
                .andExpect(status().isConflict());
        assertThat(orders.count()).isZero();
    }

    @Test
    void adminShipsACashOrderAndRecordsTheCash() throws Exception {
        String admin = token("boss", "ADMIN");
        long id = cashOrder(token("jane", "USER"), "[{\"productId\":1,\"quantity\":1}]"); // 40 + 0 + 2.50

        as(admin, get("/admin/stats").param("days", "7"))
                .andExpect(jsonPath("$.orders").value(0))
                .andExpect(jsonPath("$.awaitingFulfillment").value(1))
                .andExpect(jsonPath("$.cashDueOrders").value(1))
                .andExpect(jsonPath("$.cashDue").value(42.5));

        as(admin, patch("/admin/orders/" + id + "/fulfillment").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"SHIPPED\",\"carrier\":\"TCS\"}"))
                .andExpect(jsonPath("$.fulfillmentStatus").value("SHIPPED"))
                .andExpect(jsonPath("$.paymentStatus").value("CASH_DUE"));
        as(admin, post("/admin/orders/" + id + "/cash-received"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentStatus").value("PAID"))
                .andExpect(jsonPath("$.fulfillmentStatus").value("DELIVERED"))
                .andExpect(jsonPath("$.paidAt").isString())
                .andExpect(jsonPath("$.deliveredAt").isString());
        as(admin, post("/admin/orders/" + id + "/cash-received")).andExpect(status().isConflict());

        as(admin, get("/admin/stats").param("days", "7"))
                .andExpect(jsonPath("$.orders").value(1))
                .andExpect(jsonPath("$.grossSales").value(42.5))
                .andExpect(jsonPath("$.cashDueOrders").value(0));

        // a cash order cannot be refunded through Stripe; the refund the store paid out is recorded instead
        as(admin, post("/admin/orders/" + id + "/refunds").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":10,\"reason\":\"Paid back by bank transfer\"}"))
                .andExpect(jsonPath("$.paymentStatus").value("PARTIALLY_REFUNDED"))
                .andExpect(jsonPath("$.refunds[0].status").value("SUCCEEDED"));
        verify(gateway, never()).createRefund(anyString(), anyLong(), anyString(), any());

        // card orders have nothing to record
        long card = checkout(null, "[{\"productId\":4,\"quantity\":1}]", "STANDARD");
        pay(card, "succeeded", null);
        as(admin, post("/admin/orders/" + card + "/cash-received")).andExpect(status().isConflict());
    }

    @Test
    void cashOrderRefusedAtTheDoorIsCancelledAndRestocked() throws Exception {
        String admin = token("boss", "ADMIN");
        long id = cashOrder(token("jane", "USER"), "[{\"productId\":2,\"quantity\":1}]");
        as(admin, patch("/admin/orders/" + id + "/fulfillment").contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"SHIPPED\"}")).andExpect(status().isOk());

        as(admin, post("/admin/orders/" + id + "/cancel").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Refused at delivery\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fulfillmentStatus").value("CANCELLED"))
                .andExpect(jsonPath("$.paymentStatus").value("CASH_DUE"))
                .andExpect(jsonPath("$.stockStatus").value("RELEASED"));
        verify(catalog).release("order-" + id);
        verify(gateway, never()).createRefund(anyString(), anyLong(), anyString(), any());

        as(admin, get("/admin/stats").param("days", "7")).andExpect(jsonPath("$.cashDueOrders").value(0));
    }

    @Test
    void customersCanCancelTheirOwnOrdersUntilTheyArePrepared() throws Exception {
        String jane = token("jane", "USER");
        long card = checkout(jane, "[{\"productId\":1,\"quantity\":1}]", "STANDARD");
        pay(card, "succeeded", null);
        long cash = cashOrder(jane, "[{\"productId\":4,\"quantity\":1}]");

        as(token("bob", "USER"), post("/orders/" + card + "/cancel")).andExpect(status().isNotFound());
        mvc.perform(post("/orders/" + card + "/cancel")).andExpect(status().isUnauthorized());

        as(jane, post("/orders/" + card + "/cancel"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fulfillmentStatus").value("CANCELLED"))
                .andExpect(jsonPath("$.paymentStatus").value("REFUNDED"))
                .andExpect(jsonPath("$.cancelReason").value("Cancelled by the customer"))
                .andExpect(jsonPath("$.cancellable").value(false));
        verify(gateway).createRefund(eq("pi_" + card), eq(4000L), anyString(), eq("Cancelled by the customer"));

        as(token("boss", "ADMIN"), patch("/admin/orders/" + cash + "/fulfillment").contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"PROCESSING\"}")).andExpect(status().isOk());
        as(jane, get("/orders/" + cash)).andExpect(jsonPath("$.cancellable").value(false));
        as(jane, post("/orders/" + cash + "/cancel")).andExpect(status().isConflict());
    }

    @Test
    void placedOrdersAreSentToRecommendationsOnce() throws Exception {
        String jane = token("jane", "USER");
        String bob = token("bob", "USER");
        long card = checkout(null, "[{\"productId\":1,\"quantity\":1},{\"productId\":2,\"quantity\":1}]", "STANDARD");
        long cancelledEarly = cashOrder(bob, "[{\"productId\":4,\"quantity\":2}]");
        as(bob, post("/orders/" + cancelledEarly + "/cancel")).andExpect(status().isOk());

        // an unpaid checkout and an order cancelled before anything was sent say nothing
        orderEvents.publishPending();
        verifyNoInteractions(recommendations);
        assertThat(orders.findById(card).orElseThrow().isEventsPending()).isFalse();

        pay(card, "succeeded", null);
        long cash = cashOrder(jane, "[{\"productId\":4,\"quantity\":1},{\"productId\":1,\"quantity\":1}]");
        orderEvents.publishPending();
        verify(recommendations).orderPlaced(eq("order-" + card), eq(List.of(1L, 2L)), any());
        verify(recommendations).orderPlaced(eq("order-" + cash), eq(List.of(4L, 1L)), any());
        orderEvents.publishPending(); // nothing changed: nothing sent again
        verify(recommendations, times(2)).orderPlaced(anyString(), anyList(), any());

        // a cancelled order is taken back; if the service is down it is asked again later
        when(recommendations.orderWithdrawn("order-" + cash)).thenReturn(false);
        as(jane, post("/orders/" + cash + "/cancel")).andExpect(status().isOk());
        orderEvents.publishPending();
        assertThat(orders.findById(cash).orElseThrow().isEventsPending()).isTrue();
        when(recommendations.orderWithdrawn("order-" + cash)).thenReturn(true);
        orderEvents.publishPending();
        verify(recommendations, times(2)).orderWithdrawn("order-" + cash);
        assertThat(orders.findById(cash).orElseThrow().isEventsPending()).isFalse();
        assertThat(orders.findById(cash).orElseThrow().getPublishedRecoState()).isEqualTo(OrderEvents.EXCLUDED);
        verify(recommendations, never()).orderWithdrawn("order-" + cancelledEarly);

        // orders from before this existed (no mark at all) are sent too
        jdbc.update("update customer_order set events_pending = null, published_reco_state = null where id = ?", card);
        orderEvents.publishPending();
        verify(recommendations, times(2)).orderPlaced(eq("order-" + card), anyList(), any());
    }

    /** The emails handed to notification-service so far, as "order-N:EVENT". */
    private List<String> emailKeys() {
        ArgumentCaptor<OrderEmail> sent = ArgumentCaptor.forClass(OrderEmail.class);
        verify(notifications, atLeast(0)).orderEmail(sent.capture());
        return sent.getAllValues().stream().map(OrderEmail::key).toList();
    }

    @Test
    void customersAreEmailedWhenOrdersArePlacedShippedAndCancelled() throws Exception {
        String jane = token("jane", "USER");
        String admin = token("boss", "ADMIN");
        long unpaid = checkout(null, "[{\"productId\":1,\"quantity\":1}]", "STANDARD");
        long cash = cashOrder(jane, "[{\"productId\":5,\"variantId\":51,\"quantity\":1},{\"productId\":4,\"quantity\":1}]");
        long cancelledFast = cashOrder(jane, "[{\"productId\":4,\"quantity\":1}]");
        as(jane, post("/orders/" + cancelledFast + "/cancel")).andExpect(status().isOk());

        orderEvents.publishPending();
        // the unpaid card checkout gets nothing; the order cancelled before its confirmation gets only the cancellation
        assertThat(emailKeys()).containsExactlyInAnyOrder("order-" + cash + ":PLACED", "order-" + cancelledFast + ":CANCELLED");
        ArgumentCaptor<OrderEmail> sent = ArgumentCaptor.forClass(OrderEmail.class);
        verify(notifications, atLeastOnce()).orderEmail(sent.capture());
        OrderEmail placed = sent.getAllValues().stream().filter(e -> e.key().endsWith(cash + ":PLACED")).findFirst().orElseThrow();
        assertThat(placed.to()).isEqualTo("jane@example.com");
        assertThat(placed.order().signedIn()).isTrue();
        assertThat(placed.order().paymentMethod()).isEqualTo("CASH_ON_DELIVERY");
        assertThat(placed.order().items().getFirst().option()).isEqualTo("Black, M");
        assertThat(placed.order().total()).isEqualByComparingTo("37.50"); // 20 + 15, free delivery, 2.50 cash fee
        assertThat(placed.order().address().city()).isEqualTo("Austin");

        // shipped: one email with the tracking number; a notification-service outage is retried
        when(notifications.orderEmail(argThat(e -> e != null && e.key().endsWith(":SHIPPED")))).thenReturn(false);
        as(admin, patch("/admin/orders/" + cash + "/fulfillment").contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"SHIPPED\",\"carrier\":\"UPS\",\"trackingNumber\":\"1Z999\"}"))
                .andExpect(status().isOk());
        orderEvents.publishPending();
        assertThat(orders.findById(cash).orElseThrow().isEventsPending()).isTrue();
        assertThat(orders.findById(cash).orElseThrow().getEmailed()).isEqualTo("PLACED");
        when(notifications.orderEmail(any())).thenReturn(true);
        orderEvents.publishPending();
        assertThat(orders.findById(cash).orElseThrow().getEmailed()).isEqualTo("PLACED,SHIPPED");
        orderEvents.publishPending();
        assertThat(emailKeys().stream().filter(k -> k.equals("order-" + cash + ":SHIPPED")).count()).isEqualTo(2); // one failed try, one sent
        verify(notifications, never()).orderEmail(argThat(e -> e != null && e.key().startsWith("order-" + unpaid + ":")));

        // orders from before emails existed are never emailed, even when they change
        jdbc.update("update customer_order set emailed = null where id = ?", cash);
        as(admin, post("/admin/orders/" + cash + "/cancel").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk());
        orderEvents.publishPending();
        verify(notifications, never()).orderEmail(argThat(e -> e != null && e.key().equals("order-" + cash + ":CANCELLED")));
    }

    @Test
    void deliveredOrdersAreEmailedWithTheReturnDeadline() throws Exception {
        String jane = token("jane", "USER");
        String admin = token("boss", "ADMIN");
        long cashDue = cashOrder(jane, "[{\"productId\":4,\"quantity\":1}]");
        long paid = cashOrder(jane, "[{\"productId\":1,\"quantity\":1}]");
        long old = cashOrder(token("bob", "USER"), "[{\"productId\":1,\"quantity\":1}]"); // jane may have 2 open cash orders
        orderEvents.publishPending();
        // an order placed before the delivered email existed never gets one
        jdbc.update("update customer_order set delivered_email = null where id = ?", old);

        // delivered straight away, cash not in yet: no shipping email, and no return date (returns open with the cash)
        as(admin, patch("/admin/orders/" + cashDue + "/fulfillment").contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"DELIVERED\"}")).andExpect(status().isOk());
        // the courier brings the cash: paid and delivered in one step
        as(admin, post("/admin/orders/" + paid + "/cash-received")).andExpect(status().isOk());
        as(admin, post("/admin/orders/" + old + "/cash-received")).andExpect(status().isOk());
        orderEvents.publishPending();

        assertThat(orders.findById(cashDue).orElseThrow().getEmailed()).isEqualTo("PLACED,DELIVERED");
        assertThat(orders.findById(paid).orElseThrow().getEmailed()).isEqualTo("PLACED,DELIVERED");
        assertThat(orders.findById(old).orElseThrow().getEmailed()).isEqualTo("PLACED");
        ArgumentCaptor<OrderEmail> sent = ArgumentCaptor.forClass(OrderEmail.class);
        verify(notifications, atLeastOnce()).orderEmail(sent.capture());
        Map<String, OrderEmail> byKey = new HashMap<>();
        sent.getAllValues().forEach(e -> byKey.put(e.key(), e));
        assertThat(byKey).doesNotContainKey("order-" + cashDue + ":SHIPPED").doesNotContainKey("order-" + old + ":DELIVERED");
        assertThat(byKey.get("order-" + cashDue + ":DELIVERED").order().returnBy()).isNull();
        Instant returnBy = byKey.get("order-" + paid + ":DELIVERED").order().returnBy();
        Instant deliveredAt = orders.findById(paid).orElseThrow().getDeliveredAt();
        assertThat(Duration.between(deliveredAt, returnBy)).isEqualTo(Duration.ofDays(30));

        // nothing new: nothing sent again
        orderEvents.publishPending();
        assertThat(emailKeys().stream().filter(k -> k.equals("order-" + paid + ":DELIVERED")).count()).isEqualTo(1);
    }

    @Test
    void adminsExportOrdersAndItemsAsCsv() throws Exception {
        String jane = token("jane", "USER");
        String admin = token("boss", "ADMIN");
        long first = cashOrder(jane, "[{\"productId\":5,\"variantId\":51,\"quantity\":2},{\"productId\":4,\"quantity\":1}]");
        long second = cashOrder(jane, "[{\"productId\":4,\"quantity\":1}]");
        long unpaid = checkout(null, "[{\"productId\":1,\"quantity\":1}]", "STANDARD");
        // text a spreadsheet would run as a formula, and commas, are made safe
        jdbc.update("update customer_order set first_name = ?, city = ? where id = ?", "=HYPERLINK(\"http://x\")", "Austin, TX", second);

        String csv = as(admin, get("/admin/orders/export").param("timeZone", "America/Chicago"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", containsString("text/csv")))
                .andExpect(header().string("Content-Disposition", containsString("attachment; filename=\"orders.csv\"")))
                .andExpect(header().string("X-Order-Count", "2"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        List<String> lines = List.of(csv.split("\r\n"));
        assertThat(lines.getFirst()).startsWith("\uFEFFOrder,Placed,Payment status,Fulfilment,Payment method,Customer,Email,Account,Items,Subtotal");
        assertThat(lines).hasSize(3); // the unpaid checkout is left out, as in the list
        assertThat(lines.get(1)).startsWith(first + ",")
                .contains(",Cash due,Unfulfilled,Cash on delivery,Jane Doe,jane@example.com,jane,3,55.00,,0.00,")
                .contains(",2.50,57.50,0.00,57.50,USD,1 Main St,,");
        assertThat(lines.get(2)).startsWith(second + ",").contains(",\"'=HYPERLINK(\"\"http://x\"\") Doe\",").contains(",\"Austin, TX\",");
        assertThat(csv).doesNotContain(unpaid + ",");

        // one row per item sold, for one day
        String today = LocalDate.now(ZoneId.of("America/Chicago")).toString();
        String items = as(admin, get("/admin/orders/export").param("kind", "ITEMS").param("from", today).param("to", today)
                .param("timeZone", "America/Chicago"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", containsString("items-sold-from-" + today + "-to-" + today + ".csv")))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        List<String> itemLines = List.of(items.split("\r\n"));
        assertThat(itemLines).hasSize(4);
        assertThat(itemLines.get(1)).startsWith(first + ",").contains(",5,").contains(",\"Black, M\",2,20.00,40.00,USD");

        String tomorrow = LocalDate.now(ZoneId.of("America/Chicago")).plusDays(1).toString();
        assertThat(as(admin, get("/admin/orders/export").param("from", tomorrow).param("timeZone", "America/Chicago"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8).split("\r\n")).hasSize(1);
        as(admin, get("/admin/orders/export").param("from", tomorrow).param("to", today)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("The start date is after the end date."));
        as(admin, get("/admin/orders/export").param("timeZone", "Mars/Base")).andExpect(status().isBadRequest());
        as(admin, get("/admin/orders/export").param("kind", "everything")).andExpect(status().isBadRequest());
        as(jane, get("/admin/orders/export")).andExpect(status().isForbidden());
    }

    private static String order(String items, String shipping, String code) {
        return """
                {"items":%s,"shippingOption":"%s","shippingAddress":%s,"discountCode":"%s"}"""
                .formatted(items, shipping, ADDRESS, code);
    }

    private static ApiException refused(String reason) {
        return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, reason, Map.of("discountCode", reason));
    }

    @Test
    void discountCodesAreCheckedAndCountedByTheDiscountService() throws Exception {
        String jane = token("jane", "USER");
        String twoDresses = "[{\"productId\":1,\"quantity\":2}]";
        String scarf = "[{\"productId\":4,\"quantity\":1}]";
        Quote save10 = new Quote("SAVE10", "10% off orders of 50.00 USD or more", 800);
        when(discounts.quote(eq("SAVE10"), eq(8000L), eq("jane@example.com"), isNull())).thenReturn(save10);
        when(discounts.redeem(anyString(), eq("SAVE10"), eq(8000L), eq("jane@example.com"), isNull())).thenReturn(save10);

        // card: 80 - 8 + 10 premium delivery; the code is sent upper-cased
        String body = as(null, post("/payment/intent").contentType(MediaType.APPLICATION_JSON)
                .content(order(twoDresses, "PREMIUM", " save10 ")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.discount").value(8.0))
                .andExpect(jsonPath("$.total").value(82.0))
                .andReturn().getResponse().getContentAsString();
        long card = ((Number) JsonPath.read(body, "$.orderId")).longValue();
        verify(gateway).createPaymentIntent(argThat(c -> c.amountCents() == 8200));
        verify(discounts).redeem("order-" + card, "SAVE10", 8000L, "jane@example.com", null);
        CustomerOrder saved = orders.findById(card).orElseThrow();
        assertThat(saved.getDiscountCode()).isEqualTo("SAVE10");
        assertThat(saved.getPublishedDiscountState()).isEqualTo(OrderEvents.HELD);
        // held while the customer pays; kept once paid
        orderEvents.publishPending();
        verify(discounts, never()).confirm(anyString());
        pay(card, "succeeded", null);
        orderEvents.publishPending();
        verify(discounts).confirm("order-" + card);

        // a refused code stops the checkout instead of being dropped silently
        long before = orders.count();
        when(discounts.quote(eq("OLD"), anyLong(), any(), any())).thenThrow(refused("This code has expired."));
        as(null, post("/payment/intent").contentType(MediaType.APPLICATION_JSON)
                .content(order(twoDresses, "STANDARD", "old")))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.details.discountCode").value("This code has expired."));
        when(discounts.quote(eq("DOWN"), anyLong(), any(), any()))
                .thenThrow(new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "Discount codes are unavailable right now."));
        as(null, post("/payment/intent").contentType(MediaType.APPLICATION_JSON)
                .content(order(twoDresses, "STANDARD", "DOWN"))).andExpect(status().isServiceUnavailable());
        // used up by someone else between pricing and placing: the order is dropped
        when(discounts.quote(eq("LAST"), anyLong(), any(), any())).thenReturn(new Quote("LAST", "2.00 USD off", 200));
        when(discounts.redeem(anyString(), eq("LAST"), anyLong(), any(), any())).thenThrow(refused("This code has been used up."));
        as(jane, post("/payment/cash-on-delivery").contentType(MediaType.APPLICATION_JSON)
                .content(order(scarf, "STANDARD", "LAST")))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error").value("This code has been used up."));
        // changed by an admin between pricing and placing: the use is given back and the order dropped
        when(discounts.quote(eq("MOVED"), anyLong(), any(), any())).thenReturn(new Quote("MOVED", "2.00 USD off", 200));
        when(discounts.redeem(anyString(), eq("MOVED"), anyLong(), any(), any())).thenReturn(new Quote("MOVED", "3.00 USD off", 300));
        as(jane, post("/payment/cash-on-delivery").contentType(MediaType.APPLICATION_JSON)
                .content(order(scarf, "STANDARD", "MOVED"))).andExpect(status().isConflict());
        verify(discounts).release(startsWith("order-"));
        assertThat(orders.count()).isEqualTo(before);

        // cash on delivery: 15 - 5 + 2.50 fee (the fee and delivery are never discounted)
        when(discounts.quote(eq("FIVE"), eq(1500L), any(), eq("jane"))).thenReturn(new Quote("FIVE", "5.00 USD off", 500));
        when(discounts.redeem(anyString(), eq("FIVE"), eq(1500L), any(), eq("jane"))).thenReturn(new Quote("FIVE", "5.00 USD off", 500));
        body = as(jane, post("/payment/cash-on-delivery").contentType(MediaType.APPLICATION_JSON).content("""
                {"items":%s,"shippingOption":"STANDARD","shippingAddress":%s,"discountCode":"five","expectedTotal":12.50}"""
                .formatted(scarf, ADDRESS)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.discountCode").value("FIVE"))
                .andExpect(jsonPath("$.discount").value(5.0))
                .andExpect(jsonPath("$.subtotal").value(15.0))
                .andExpect(jsonPath("$.total").value(12.5))
                .andReturn().getResponse().getContentAsString();
        long cash = ((Number) JsonPath.read(body, "$.orderId")).longValue();
        orderEvents.publishPending();
        verify(discounts).confirm("order-" + cash);
        // cancelling gives the use back; orders keep what they were given
        as(jane, post("/orders/" + cash + "/cancel")).andExpect(status().isOk());
        orderEvents.publishPending();
        verify(discounts).release("order-" + cash);
        assertThat(orders.findById(cash).orElseThrow().getPublishedDiscountState()).isEqualTo(OrderEvents.RELEASED);
        as(jane, get("/orders/" + cash)).andExpect(jsonPath("$.discountCode").value("FIVE"))
                .andExpect(jsonPath("$.discount").value(5.0));

        // sold out while checking out: the order is dropped and its use given back
        when(catalog.reserve(anyString(), anyList())).thenReturn(ReserveOutcome.SHORTAGE);
        as(jane, post("/payment/cash-on-delivery").contentType(MediaType.APPLICATION_JSON)
                .content(order(scarf, "STANDARD", "FIVE"))).andExpect(status().isConflict());
        verify(discounts, times(3)).release(anyString());

        // a 100% code with free delivery leaves nothing to charge a card; nothing is taken
        when(discounts.quote(eq("FREE"), anyLong(), any(), any())).thenReturn(new Quote("FREE", "100% off", 4000));
        as(null, post("/payment/intent").contentType(MediaType.APPLICATION_JSON)
                .content(order("[{\"productId\":1,\"quantity\":1}]", "STANDARD", "FREE")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value(containsString("cash on delivery")));
        verify(discounts, never()).redeem(anyString(), eq("FREE"), anyLong(), any(), any());
    }

    @Test
    void catalogCanAskWhetherACustomerReceivedAProduct() throws Exception {
        String admin = token("boss", "ADMIN");
        String url = "/internal/purchases/check?username=jane&productId=1";
        mvc.perform(get(url)).andExpect(status().isUnauthorized());
        mvc.perform(get(url).header("X-Internal-Api-Key", "wrong")).andExpect(status().isUnauthorized());
        as(admin, get(url)).andExpect(status().isForbidden());

        long id = cashOrder(token("jane", "USER"), "[{\"productId\":1,\"quantity\":1}]");
        mvc.perform(get(url).header("X-Internal-Api-Key", "internal-test-key"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.received").value(false));
        as(admin, post("/admin/orders/" + id + "/cash-received")).andExpect(status().isOk());
        mvc.perform(get(url).header("X-Internal-Api-Key", "internal-test-key"))
                .andExpect(jsonPath("$.received").value(true));
        mvc.perform(get("/internal/purchases/check?username=jane&productId=2").header("X-Internal-Api-Key", "internal-test-key"))
                .andExpect(jsonPath("$.received").value(false));
        mvc.perform(get("/internal/purchases/check?username=sam&productId=1").header("X-Internal-Api-Key", "internal-test-key"))
                .andExpect(jsonPath("$.received").value(false));
        // refunded afterwards (sent back, say): still received, so the customer can say why
        as(admin, post("/admin/orders/" + id + "/refunds").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(jsonPath("$.paymentStatus").value("REFUNDED"));
        mvc.perform(get(url).header("X-Internal-Api-Key", "internal-test-key"))
                .andExpect(jsonPath("$.received").value(true));
        // cancelled before it was sent: never received
        long cancelled = cashOrder(token("jane", "USER"), "[{\"productId\":2,\"quantity\":1}]");
        as(admin, post("/admin/orders/" + cancelled + "/cancel").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk());
        mvc.perform(get("/internal/purchases/check?username=jane&productId=2").header("X-Internal-Api-Key", "internal-test-key"))
                .andExpect(jsonPath("$.received").value(false));
    }
}
