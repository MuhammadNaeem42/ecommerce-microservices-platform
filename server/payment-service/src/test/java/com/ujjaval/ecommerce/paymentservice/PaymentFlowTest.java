package com.ujjaval.ecommerce.paymentservice;

import com.jayway.jsonpath.JsonPath;
import com.ujjaval.ecommerce.paymentservice.client.CatalogClient;
import com.ujjaval.ecommerce.paymentservice.client.CatalogClient.CatalogProduct;
import com.ujjaval.ecommerce.paymentservice.client.CatalogClient.ReserveOutcome;
import com.ujjaval.ecommerce.paymentservice.entity.CustomerOrder;
import com.ujjaval.ecommerce.paymentservice.gateway.PaymentGateway;
import com.ujjaval.ecommerce.paymentservice.gateway.PaymentGateway.*;
import com.ujjaval.ecommerce.paymentservice.repository.CustomerOrderRepository;
import com.ujjaval.ecommerce.paymentservice.repository.DiscountCodeRepository;
import com.ujjaval.ecommerce.paymentservice.repository.OrderRefundRepository;
import com.ujjaval.ecommerce.paymentservice.service.StockSyncService;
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
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class PaymentFlowTest {

    private static final String SECRET = "unit-test-secret-unit-test-secret";

    @Autowired private MockMvc mvc;
    @Autowired private CustomerOrderRepository orders;
    @Autowired private OrderRefundRepository refunds;
    @Autowired private StockSyncService stockSync;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private DiscountCodeRepository discountCodes;

    @MockitoBean private PaymentGateway gateway;
    @MockitoBean private CatalogClient catalog;

    private final AtomicLong refundIds = new AtomicLong();

    @BeforeEach
    void setUp() {
        refunds.deleteAll();
        orders.deleteAll();
        discountCodes.deleteAll();
        when(gateway.isConfigured()).thenReturn(true);
        when(gateway.publishableKey()).thenReturn("pk_test_unit");
        when(catalog.lookup(anyCollection())).thenReturn(Map.of(
                1L, new CatalogProduct(1L, "Linen Dress", new BigDecimal("40.00"), "/images/a.jpg", "Acme", 5, true),
                2L, new CatalogProduct(2L, "Oxford Shirt", new BigDecimal("25.50"), "/images/b.jpg", "Zen", 1, true),
                3L, new CatalogProduct(3L, "Old Coat", new BigDecimal("90.00"), null, "Acme", 9, false),
                4L, new CatalogProduct(4L, "Wool Scarf", new BigDecimal("15.00"), "/images/d.jpg", "Zen", 20, true)));
        when(catalog.reserve(anyString(), anyList())).thenReturn(ReserveOutcome.RESERVED);
        when(catalog.release(anyString())).thenReturn(true);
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
                .thenThrow(new com.ujjaval.ecommerce.paymentservice.exception.ApiException(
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
    void boughtTogetherComesFromPlacedOrdersOnly() throws Exception {
        String jane = token("jane", "USER");
        long a = checkout(null, "[{\"productId\":1,\"quantity\":1},{\"productId\":2,\"quantity\":1}]", "STANDARD");
        long b = checkout(null, "[{\"productId\":1,\"quantity\":1},{\"productId\":4,\"quantity\":1}]", "STANDARD");
        pay(a, "succeeded", null);
        pay(b, "succeeded", null);
        cashOrder(jane, "[{\"productId\":1,\"quantity\":1},{\"productId\":2,\"quantity\":1}]");
        // an abandoned checkout and a cancelled order do not count
        checkout(null, "[{\"productId\":1,\"quantity\":1},{\"productId\":4,\"quantity\":1}]", "STANDARD");
        long cancelled = cashOrder(token("bob", "USER"), "[{\"productId\":4,\"quantity\":2},{\"productId\":1,\"quantity\":1}]");
        as(token("bob", "USER"), post("/orders/" + cancelled + "/cancel")).andExpect(status().isOk());

        mvc.perform(get("/recommendations/bought-together").param("productIds", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0]").value(2))
                .andExpect(jsonPath("$[1]").value(4));
        mvc.perform(get("/recommendations/bought-together").param("productIds", "1,2"))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0]").value(4));
        mvc.perform(get("/recommendations/bought-together").param("productIds", "abc"))
                .andExpect(jsonPath("$", hasSize(0)));
    }

    private void discount(String admin, String json) throws Exception {
        as(admin, post("/admin/discounts").contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isCreated());
    }

    private ResultActions check(String token, String code, String items, String email) throws Exception {
        return as(token, post("/payment/discounts/check").contentType(MediaType.APPLICATION_JSON).content("""
                {"code":"%s","items":%s%s}""".formatted(code, items,
                email == null ? "" : ",\"email\":\"" + email + "\"")));
    }

    @Test
    void discountCodesArePricedAndCheckedOnTheServer() throws Exception {
        String admin = token("boss", "ADMIN");
        String twoDresses = "[{\"productId\":1,\"quantity\":2}]";
        String oneDress = "[{\"productId\":1,\"quantity\":1}]";

        as(token("jane", "USER"), get("/admin/discounts")).andExpect(status().isForbidden());
        discount(admin, """
                {"code":"save10","type":"PERCENT","amount":10,"minSubtotal":50,"active":true}""");
        discount(admin, """
                {"code":"FIVE","type":"FIXED","amount":5,"active":true}""");
        discount(admin, """
                {"code":"OLD","type":"FIXED","amount":5,"expiresAt":"2020-01-01T00:00:00Z","active":true}""");
        discount(admin, """
                {"code":"PAUSED","type":"FIXED","amount":5,"active":false}""");
        as(admin, post("/admin/discounts").contentType(MediaType.APPLICATION_JSON).content("""
                {"code":"SAVE10","type":"FIXED","amount":1,"active":true}""")).andExpect(status().isConflict());
        as(admin, post("/admin/discounts").contentType(MediaType.APPLICATION_JSON).content("""
                {"code":"TOO-MUCH","type":"PERCENT","amount":150,"active":true}"""))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.details.amount").exists());
        as(admin, post("/admin/discounts").contentType(MediaType.APPLICATION_JSON).content("""
                {"code":"no spaces","type":"FIXED","amount":1,"active":true}"""))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.details.code").exists());

        check(null, "save10", oneDress, null).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error").value("Spend 50.00 USD or more on items to use this code."));
        check(null, " save10 ", twoDresses, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("SAVE10"))
                .andExpect(jsonPath("$.label").value("10% off orders of 50.00 USD or more"))
                .andExpect(jsonPath("$.subtotal").value(80.0))
                .andExpect(jsonPath("$.discount").value(8.0));
        check(null, "NOPE", twoDresses, null).andExpect(jsonPath("$.error").value("This code is not valid."));
        check(null, "PAUSED", twoDresses, null).andExpect(jsonPath("$.error").value("This code is not valid."));
        check(null, "OLD", twoDresses, null).andExpect(jsonPath("$.error").value("This code has expired."));
        // a fixed amount never takes the subtotal below zero
        discount(admin, """
                {"code":"BIG","type":"FIXED","amount":500,"active":true}""");
        check(null, "BIG", oneDress, null).andExpect(jsonPath("$.discount").value(40.0));

        // card: 80 - 8 + 10 premium delivery
        String body = as(null, post("/payment/intent").contentType(MediaType.APPLICATION_JSON).content("""
                {"items":%s,"shippingOption":"PREMIUM","shippingAddress":%s,"discountCode":"save10"}"""
                .formatted(twoDresses, ADDRESS)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.discount").value(8.0))
                .andExpect(jsonPath("$.total").value(82.0))
                .andReturn().getResponse().getContentAsString();
        long card = ((Number) JsonPath.read(body, "$.orderId")).longValue();
        verify(gateway).createPaymentIntent(argThat(c -> c.amountCents() == 8200));
        assertThat(orders.findById(card).orElseThrow().getDiscountCode()).isEqualTo("SAVE10");
        // an invalid code stops the checkout instead of being dropped silently
        as(null, post("/payment/intent").contentType(MediaType.APPLICATION_JSON).content("""
                {"items":%s,"shippingOption":"STANDARD","shippingAddress":%s,"discountCode":"OLD"}"""
                .formatted(twoDresses, ADDRESS)))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.details.discountCode").value("This code has expired."));

        // cash on delivery: 15 - 5 + 2.50 fee (the fee and delivery are never discounted)
        String jane = token("jane", "USER");
        as(jane, post("/payment/cash-on-delivery").contentType(MediaType.APPLICATION_JSON).content("""
                {"items":[{"productId":4,"quantity":1}],"shippingOption":"STANDARD","shippingAddress":%s,
                 "discountCode":"five","expectedTotal":12.50}""".formatted(ADDRESS)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.discountCode").value("FIVE"))
                .andExpect(jsonPath("$.discount").value(5.0))
                .andExpect(jsonPath("$.subtotal").value(15.0))
                .andExpect(jsonPath("$.total").value(12.5));

        // a 100% code with free delivery leaves nothing to charge a card
        discount(admin, """
                {"code":"FREE","type":"PERCENT","amount":100,"active":true}""");
        as(null, post("/payment/intent").contentType(MediaType.APPLICATION_JSON).content("""
                {"items":%s,"shippingOption":"STANDARD","shippingAddress":%s,"discountCode":"FREE"}"""
                .formatted(oneDress, ADDRESS)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value(containsString("cash on delivery")));

        as(admin, get("/admin/discounts")).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.code=='SAVE10')].uses").value(contains(1)))
                .andExpect(jsonPath("$[?(@.code=='FIVE')].uses").value(contains(1)))
                .andExpect(jsonPath("$[?(@.code=='OLD')].expired").value(contains(true)))
                .andExpect(jsonPath("$[?(@.code=='BIG')].uses").value(contains(0)));

        // a used code cannot be renamed, but can be changed or deleted; orders keep what they were given
        long five = discountCodes.findByCode("FIVE").orElseThrow().getId();
        as(admin, put("/admin/discounts/" + five).contentType(MediaType.APPLICATION_JSON).content("""
                {"code":"FIVER","type":"FIXED","amount":5,"active":true}""")).andExpect(status().isConflict());
        as(admin, put("/admin/discounts/" + five).contentType(MediaType.APPLICATION_JSON).content("""
                {"code":"FIVE","type":"FIXED","amount":6,"active":false}"""))
                .andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false));
        as(admin, delete("/admin/discounts/" + five)).andExpect(status().isNoContent());
        as(jane, get("/orders")).andExpect(jsonPath("$[0].discountCode").value("FIVE"))
                .andExpect(jsonPath("$[0].discount").value(5.0));
    }

    @Test
    void limitedCodesCountPlacedOrdersAndGiveUsesBackOnCancel() throws Exception {
        String admin = token("boss", "ADMIN");
        String scarf = "[{\"productId\":4,\"quantity\":1}]";
        discount(admin, """
                {"code":"ONE-LEFT","type":"FIXED","amount":2,"usageLimit":1,"active":true}""");
        discount(admin, """
                {"code":"WELCOME","type":"PERCENT","amount":20,"oncePerCustomer":true,"active":true}""");

        String jane = token("jane", "USER");
        String body = as(jane, post("/payment/cash-on-delivery").contentType(MediaType.APPLICATION_JSON).content("""
                {"items":%s,"shippingOption":"STANDARD","shippingAddress":%s,"discountCode":"ONE-LEFT"}"""
                .formatted(scarf, ADDRESS))).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long first = ((Number) JsonPath.read(body, "$.orderId")).longValue();
        check(null, "ONE-LEFT", scarf, null).andExpect(jsonPath("$.error").value("This code has been used up."));
        // cancelling gives the use back
        as(jane, post("/orders/" + first + "/cancel")).andExpect(status().isOk());
        check(null, "ONE-LEFT", scarf, null).andExpect(status().isOk());
        checkout(null, "[{\"productId\":4,\"quantity\":1}]", "STANDARD"); // no code: not counted
        check(null, "ONE-LEFT", scarf, null).andExpect(status().isOk());
        // a card checkout still being paid holds the last use
        as(null, post("/payment/intent").contentType(MediaType.APPLICATION_JSON).content("""
                {"items":%s,"shippingOption":"STANDARD","shippingAddress":%s,"discountCode":"ONE-LEFT"}"""
                .formatted(scarf, ADDRESS))).andExpect(status().isCreated());
        check(null, "ONE-LEFT", scarf, null).andExpect(jsonPath("$.error").value("This code has been used up."));

        // once per customer: by email for guests, by email or account when signed in
        as(jane, post("/payment/cash-on-delivery").contentType(MediaType.APPLICATION_JSON).content("""
                {"items":%s,"shippingOption":"STANDARD","shippingAddress":%s,"discountCode":"WELCOME"}"""
                .formatted(scarf, ADDRESS))).andExpect(status().isCreated());
        check(null, "WELCOME", scarf, "jane@example.com")
                .andExpect(jsonPath("$.error").value("You have already used this code."));
        check(jane, "WELCOME", scarf, null).andExpect(jsonPath("$.error").value("You have already used this code."));
        check(jane, "WELCOME", scarf, "other@example.com")
                .andExpect(jsonPath("$.error").value("You have already used this code."));
        check(token("sam", "USER"), "WELCOME", scarf, "sam@example.com").andExpect(status().isOk())
                .andExpect(jsonPath("$.discount").value(3.0));
        check(null, "WELCOME", scarf, null).andExpect(status().isOk());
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
        // fully refunded: most likely sent back
        as(admin, post("/admin/orders/" + id + "/refunds").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(jsonPath("$.paymentStatus").value("REFUNDED"));
        mvc.perform(get(url).header("X-Internal-Api-Key", "internal-test-key"))
                .andExpect(jsonPath("$.received").value(false));
    }
}
