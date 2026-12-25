package com.ujjaval.ecommerce.paymentservice;

import com.jayway.jsonpath.JsonPath;
import com.ujjaval.ecommerce.paymentservice.client.CatalogClient;
import com.ujjaval.ecommerce.paymentservice.client.CatalogClient.CatalogProduct;
import com.ujjaval.ecommerce.paymentservice.client.CatalogClient.ReserveOutcome;
import com.ujjaval.ecommerce.paymentservice.entity.CustomerOrder;
import com.ujjaval.ecommerce.paymentservice.gateway.PaymentGateway;
import com.ujjaval.ecommerce.paymentservice.gateway.PaymentGateway.*;
import com.ujjaval.ecommerce.paymentservice.repository.CustomerOrderRepository;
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

    @MockitoBean private PaymentGateway gateway;
    @MockitoBean private CatalogClient catalog;

    private final AtomicLong refundIds = new AtomicLong();

    @BeforeEach
    void setUp() {
        refunds.deleteAll();
        orders.deleteAll();
        when(gateway.isConfigured()).thenReturn(true);
        when(gateway.publishableKey()).thenReturn("pk_test_unit");
        when(catalog.lookup(anyCollection())).thenReturn(Map.of(
                1L, new CatalogProduct(1L, "Linen Dress", new BigDecimal("40.00"), "/images/a.jpg", "Acme", 5, true),
                2L, new CatalogProduct(2L, "Oxford Shirt", new BigDecimal("25.50"), "/images/b.jpg", "Zen", 1, true),
                3L, new CatalogProduct(3L, "Old Coat", new BigDecimal("90.00"), null, "Acme", 9, false)));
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
                .andExpect(jsonPath("$.shippingOptions[1].price").value(10.0));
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
}
