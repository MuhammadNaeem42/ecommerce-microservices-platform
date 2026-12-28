package com.dosh.ecommerce.paymentservice;

import com.dosh.ecommerce.paymentservice.client.CatalogClient;
import com.dosh.ecommerce.paymentservice.client.CatalogClient.CatalogProduct;
import com.dosh.ecommerce.paymentservice.client.CatalogClient.CatalogVariant;
import com.dosh.ecommerce.paymentservice.client.CatalogClient.ReserveOutcome;
import com.dosh.ecommerce.paymentservice.client.CatalogClient.RestockOutcome;
import com.dosh.ecommerce.paymentservice.client.CatalogClient.StockLine;
import com.dosh.ecommerce.paymentservice.client.DiscountClient;
import com.dosh.ecommerce.paymentservice.client.NotificationClient;
import com.dosh.ecommerce.paymentservice.client.NotificationClient.ReturnEmail;
import com.dosh.ecommerce.paymentservice.client.RecommendationClient;
import com.dosh.ecommerce.paymentservice.entity.CustomerOrder;
import com.dosh.ecommerce.paymentservice.exception.ApiException;
import com.dosh.ecommerce.paymentservice.gateway.PaymentGateway;
import com.dosh.ecommerce.paymentservice.gateway.PaymentGateway.*;
import com.dosh.ecommerce.paymentservice.repository.CustomerOrderRepository;
import com.dosh.ecommerce.paymentservice.repository.OrderRefundRepository;
import com.dosh.ecommerce.paymentservice.repository.OrderReturnRepository;
import com.dosh.ecommerce.paymentservice.service.ReturnService;
import com.jayway.jsonpath.JsonPath;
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
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ReturnFlowTest {

    private static final String SECRET = "unit-test-secret-unit-test-secret";
    private static final String ADDRESS = """
            {"firstName":"Jane","lastName":"Doe","email":"jane@example.com","addressLine1":"1 Main St",
             "city":"Austin","stateCode":"TX","zipCode":"73301","phoneNumber":"(512) 555-0100"}""";

    @Autowired private MockMvc mvc;
    @Autowired private CustomerOrderRepository orders;
    @Autowired private OrderRefundRepository refunds;
    @Autowired private OrderReturnRepository returns;
    @Autowired private ReturnService returnService;

    @MockitoBean private PaymentGateway gateway;
    @MockitoBean private CatalogClient catalog;
    @MockitoBean private DiscountClient discounts;
    @MockitoBean private RecommendationClient recommendations;
    @MockitoBean private NotificationClient notifications;

    private final AtomicLong refundIds = new AtomicLong();
    private final String jane = token("jane", "USER");
    private final String bob = token("bob", "USER");
    private final String admin = token("admin", "ADMIN");

    @BeforeEach
    void setUp() {
        returns.deleteAll();
        refunds.deleteAll();
        orders.deleteAll();
        when(gateway.isConfigured()).thenReturn(true);
        when(catalog.lookup(anyCollection())).thenReturn(Map.of(
                1L, new CatalogProduct(1L, "Linen Dress", new BigDecimal("40.00"), "/images/a.jpg", "Acme", 5, true),
                5L, new CatalogProduct(5L, "Cotton Tee", new BigDecimal("20.00"), "/images/e.jpg", "Acme", 3, true,
                        List.of(new CatalogVariant(51L, "Black", "M", 2)))));
        when(catalog.reserve(anyString(), anyList())).thenReturn(ReserveOutcome.RESERVED);
        when(catalog.release(anyString())).thenReturn(true);
        when(catalog.restock(anyString(), anyString(), anyList())).thenReturn(RestockOutcome.DONE);
        when(recommendations.orderPlaced(anyString(), anyList(), any())).thenReturn(true);
        when(recommendations.orderWithdrawn(anyString())).thenReturn(true);
        when(notifications.orderEmail(any())).thenReturn(true);
        when(notifications.returnEmail(any())).thenReturn(true);
        when(discounts.confirm(anyString())).thenReturn(true);
        when(discounts.release(anyString())).thenReturn(true);
        when(gateway.createPaymentIntent(any())).thenAnswer(inv -> {
            PaymentIntentCommand c = inv.getArgument(0);
            return intent("pi_" + c.orderId(), "requires_payment_method", c.amountCents(), String.valueOf(c.orderId()));
        });
        when(gateway.createRefund(anyString(), anyLong(), anyString(), any()))
                .thenAnswer(inv -> new RefundDetails("re_" + refundIds.incrementAndGet(), "succeeded", null));
    }

    private static PaymentIntentDetails intent(String id, String status, long amount, String orderId) {
        return new PaymentIntentDetails(id, id + "_secret", status, amount, "usd", orderId, null,
                "succeeded".equals(status) ? "ch_" + id : null, "txn_1", "https://pay.stripe.com/receipts/x",
                "visa", "4242", 12L, 2030L, 0);
    }

    private static String token(String user, String role) {
        return Jwts.builder().subject(user).claim("roles", List.of(role))
                .expiration(new Date(System.currentTimeMillis() + 3_600_000))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8))).compact();
    }

    private ResultActions as(String token, MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.header("Authorization", "Bearer " + token));
    }

    private ResultActions json(String token, MockHttpServletRequestBuilder request, String body) throws Exception {
        return as(token, request.contentType(MediaType.APPLICATION_JSON).content(body));
    }

    /** A paid card order of 2 dresses (40.00) and a black M tee (20.00), delivered. */
    private long deliveredCardOrder() throws Exception {
        String body = json(jane, post("/payment/intent"), """
                {"items":[{"productId":1,"quantity":2},{"productId":5,"variantId":51,"quantity":1}],
                 "shippingOption":"STANDARD","shippingAddress":%s}""".formatted(ADDRESS))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(body, "$.orderId")).longValue();
        CustomerOrder o = orders.findById(id).orElseThrow();
        when(gateway.retrievePaymentIntent("pi_" + id)).thenReturn(intent("pi_" + id, "succeeded", o.getTotalCents(), String.valueOf(id)));
        json(jane, post("/payment/confirm"), "{\"orderId\":%d,\"paymentIntentId\":\"pi_%d\"}".formatted(id, id)).andExpect(status().isOk());
        return id;
    }

    private void fulfil(long id, String status) throws Exception {
        json(admin, patch("/admin/orders/" + id + "/fulfillment"), "{\"status\":\"" + status + "\"}").andExpect(status().isOk());
    }

    private long itemId(long orderId, int index) throws Exception {
        String body = as(jane, get("/orders/" + orderId + "/returns")).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.items[" + index + "].orderItemId")).longValue();
    }

    private long requestReturn(long orderId, String items, String reason) throws Exception {
        String body = json(jane, post("/orders/" + orderId + "/returns"),
                "{\"items\":%s,\"reason\":\"%s\",\"note\":\" Too long \"}".formatted(items, reason))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    private List<String> emailKeys() {
        ArgumentCaptor<ReturnEmail> sent = ArgumentCaptor.forClass(ReturnEmail.class);
        verify(notifications, atLeast(0)).returnEmail(sent.capture());
        return sent.getAllValues().stream().map(ReturnEmail::key).toList();
    }

    @Test
    void customersReturnDeliveredItemsAndAdminsRefundAndRestockThem() throws Exception {
        long orderId = deliveredCardOrder();
        as(jane, get("/orders/" + orderId + "/returns"))
                .andExpect(jsonPath("$.canReturn").value(false))
                .andExpect(jsonPath("$.unavailableReason").value("Items can be returned once the order has been delivered."));
        fulfil(orderId, "SHIPPED");
        fulfil(orderId, "DELIVERED");

        long dress = itemId(orderId, 0);
        long tee = itemId(orderId, 1);
        as(jane, get("/orders/" + orderId + "/returns"))
                .andExpect(jsonPath("$.canReturn").value(true))
                .andExpect(jsonPath("$.windowDays").value(30))
                .andExpect(jsonPath("$.returnBy").isString())
                .andExpect(jsonPath("$.items[0].returnable").value(2))
                .andExpect(jsonPath("$.items[1].option").value("Black, M"));
        as(bob, get("/orders/" + orderId + "/returns")).andExpect(status().isNotFound());
        json(bob, post("/orders/" + orderId + "/returns"), "{\"items\":[{\"orderItemId\":%d,\"quantity\":1}],\"reason\":\"OTHER\"}".formatted(dress))
                .andExpect(status().isNotFound());

        json(jane, post("/orders/" + orderId + "/returns"), "{\"items\":[{\"orderItemId\":%d,\"quantity\":3}],\"reason\":\"DOES_NOT_FIT\"}".formatted(dress))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("You can return at most 2 of Linen Dress."));
        json(jane, post("/orders/" + orderId + "/returns"), "{\"items\":[],\"reason\":\"DOES_NOT_FIT\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details.items").value("Choose at least one item to return"));

        long returnId = requestReturn(orderId, "[{\"orderItemId\":%d,\"quantity\":1},{\"orderItemId\":%d,\"quantity\":1}]".formatted(dress, tee), "DOES_NOT_FIT");
        as(jane, get("/orders/" + orderId + "/returns"))
                .andExpect(jsonPath("$.canReturn").value(false))
                .andExpect(jsonPath("$.unavailableReason").value("A return for this order is already in progress."))
                .andExpect(jsonPath("$.returns[0].status").value("REQUESTED"))
                .andExpect(jsonPath("$.returns[0].customerNote").value("Too long"))
                .andExpect(jsonPath("$.items[0].returnable").value(1));
        json(jane, post("/orders/" + orderId + "/returns"), "{\"items\":[{\"orderItemId\":%d,\"quantity\":1}],\"reason\":\"OTHER\"}".formatted(dress))
                .andExpect(status().isConflict());
        as(jane, get("/admin/returns")).andExpect(status().isForbidden());

        // the admin sees it waiting, with the items' share of what was paid as the suggested refund
        as(admin, get("/admin/returns").param("status", "REQUESTED"))
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].itemCount").value(2));
        as(admin, get("/admin/returns/counts")).andExpect(jsonPath("$.requested").value(1));
        as(admin, get("/admin/returns/" + returnId))
                .andExpect(jsonPath("$.suggestedRefund").value(60.0))
                .andExpect(jsonPath("$.refundable").value(100.0));

        json(admin, post("/admin/returns/" + returnId + "/approve"), "{\"note\":\"Send it to 1 Store St, Austin TX 73301.\"}")
                .andExpect(jsonPath("$.details.status").value("APPROVED"))
                .andExpect(jsonPath("$.details.storeNote").value("Send it to 1 Store St, Austin TX 73301."));
        returnService.sendEmails();
        assertThat(emailKeys()).containsExactly("return-" + returnId + ":APPROVED");

        json(admin, post("/admin/returns/" + returnId + "/refund"), "{\"amount\":100.01,\"restock\":true}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(containsString("at most 100.00 USD")));
        json(admin, post("/admin/returns/" + returnId + "/refund"), "{\"amount\":55.00,\"restock\":true}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.details.status").value("REFUNDED"))
                .andExpect(jsonPath("$.details.refund").value(55.0))
                .andExpect(jsonPath("$.details.restock").value("DONE"));
        json(admin, post("/admin/returns/" + returnId + "/refund"), "{\"amount\":55.00,\"restock\":true}")
                .andExpect(status().isConflict());
        verify(gateway, times(1)).createRefund(eq("pi_" + orderId), eq(5500L), anyString(), eq("Return #" + returnId));
        verify(catalog).restock("return-" + returnId, "order-" + orderId,
                List.of(new StockLine(1L, null, 1), new StockLine(5L, 51L, 1)));
        assertThat(refunds.findByReturnId(returnId)).hasSize(1);

        as(jane, get("/orders/" + orderId)).andExpect(jsonPath("$.refunded").value(55.0))
                .andExpect(jsonPath("$.paymentStatus").value("PARTIALLY_REFUNDED"));
        // the other dress can still go back
        as(jane, get("/orders/" + orderId + "/returns"))
                .andExpect(jsonPath("$.canReturn").value(true))
                .andExpect(jsonPath("$.items[0].returnable").value(1))
                .andExpect(jsonPath("$.items[1].returnable").value(0))
                .andExpect(jsonPath("$.returns[0].refund").value(55.0));
        returnService.sendEmails();
        returnService.sendEmails();
        assertThat(emailKeys()).containsExactly("return-" + returnId + ":APPROVED", "return-" + returnId + ":REFUNDED");
    }

    @Test
    void cashOrdersRejectionsWithdrawalsAndTheReturnWindow() throws Exception {
        String body = json(jane, post("/payment/cash-on-delivery"), """
                {"items":[{"productId":1,"quantity":1}],"shippingOption":"STANDARD","shippingAddress":%s}""".formatted(ADDRESS))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long orderId = ((Number) JsonPath.read(body, "$.orderId")).longValue();
        fulfil(orderId, "SHIPPED");
        fulfil(orderId, "DELIVERED");
        as(jane, get("/orders/" + orderId + "/returns"))
                .andExpect(jsonPath("$.unavailableReason").value("Returns open once the store has recorded your cash payment."));
        as(admin, post("/admin/orders/" + orderId + "/cash-received")).andExpect(status().isOk());
        long dress = itemId(orderId, 0);
        String one = "[{\"orderItemId\":%d,\"quantity\":1}]".formatted(dress);

        // rejected: needs a reason, and frees the item for a new request
        long first = requestReturn(orderId, one, "CHANGED_MIND");
        json(admin, post("/admin/returns/" + first + "/reject"), "{\"note\":\" \"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details.note").value("Tell the customer why"));
        json(admin, post("/admin/returns/" + first + "/reject"), "{\"note\":\"Worn items can't be returned.\"}")
                .andExpect(jsonPath("$.details.status").value("REJECTED"));
        json(admin, post("/admin/returns/" + first + "/approve"), "{}").andExpect(status().isConflict());

        // withdrawn by the customer: also frees the item; someone else's cannot be withdrawn
        long second = requestReturn(orderId, one, "DAMAGED");
        as(bob, post("/orders/" + orderId + "/returns/" + second + "/withdraw")).andExpect(status().isNotFound());
        as(jane, post("/orders/" + orderId + "/returns/" + second + "/withdraw"))
                .andExpect(jsonPath("$.status").value("WITHDRAWN"));
        as(jane, post("/orders/" + orderId + "/returns/" + second + "/withdraw")).andExpect(status().isConflict());

        // a cash refund is recorded (paid back by the store), here without restocking
        long third = requestReturn(orderId, one, "DAMAGED");
        json(admin, post("/admin/returns/" + third + "/refund"), "{\"amount\":40.00,\"restock\":false}")
                .andExpect(jsonPath("$.details.status").value("REFUNDED"))
                .andExpect(jsonPath("$.details.restock").value("NOT_REQUESTED"));
        verify(gateway, never()).createRefund(anyString(), anyLong(), anyString(), any());
        verify(catalog, never()).restock(anyString(), anyString(), anyList());
        as(jane, get("/orders/" + orderId + "/returns"))
                .andExpect(jsonPath("$.canReturn").value(false))
                .andExpect(jsonPath("$.returns", hasSize(3)));

        returnService.sendEmails();
        returnService.sendEmails();
        // the withdrawn one is never emailed
        assertThat(emailKeys()).containsExactlyInAnyOrder("return-" + first + ":REJECTED", "return-" + third + ":REFUNDED");

        // past the window
        CustomerOrder o = orders.findById(orderId).orElseThrow();
        o.setDeliveredAt(Instant.now().minus(31, ChronoUnit.DAYS));
        orders.save(o);
        long other = deliveredCardOrder();
        fulfil(other, "SHIPPED");
        fulfil(other, "DELIVERED");
        CustomerOrder late = orders.findById(other).orElseThrow();
        late.setDeliveredAt(Instant.now().minus(31, ChronoUnit.DAYS));
        orders.save(late);
        as(jane, get("/orders/" + other + "/returns"))
                .andExpect(jsonPath("$.canReturn").value(false))
                .andExpect(jsonPath("$.unavailableReason").value("The 30-day return window for this order has closed."));
    }

    @Test
    void aFailedRefundLeavesTheReturnOpenAndCatalogOutagesAreRetried() throws Exception {
        long orderId = deliveredCardOrder();
        fulfil(orderId, "SHIPPED");
        fulfil(orderId, "DELIVERED");
        long returnId = requestReturn(orderId, "[{\"orderItemId\":%d,\"quantity\":2}]".formatted(itemId(orderId, 0)), "NOT_AS_DESCRIBED");
        json(admin, post("/admin/returns/" + returnId + "/approve"), "{}").andExpect(status().isOk());

        when(gateway.createRefund(anyString(), anyLong(), anyString(), any()))
                .thenThrow(new ApiException(HttpStatus.BAD_GATEWAY, "Stripe is unavailable"));
        json(admin, post("/admin/returns/" + returnId + "/refund"), "{\"amount\":80.00,\"restock\":true}")
                .andExpect(status().isBadGateway());
        as(admin, get("/admin/returns/" + returnId)).andExpect(jsonPath("$.details.status").value("APPROVED"));

        // Stripe is back, the catalog is not: the refund goes through and the restock waits
        doAnswer(inv -> new RefundDetails("re_" + refundIds.incrementAndGet(), "succeeded", null))
                .when(gateway).createRefund(anyString(), anyLong(), anyString(), any());
        when(catalog.restock(anyString(), anyString(), anyList())).thenReturn(RestockOutcome.UNAVAILABLE);
        json(admin, post("/admin/returns/" + returnId + "/refund"), "{\"amount\":80.00,\"restock\":true}")
                .andExpect(jsonPath("$.details.status").value("REFUNDED"))
                .andExpect(jsonPath("$.details.restock").value("PENDING"));
        assertThat(refunds.findByReturnId(returnId)).extracting(r -> r.getStatus().name())
                .containsExactlyInAnyOrder("FAILED", "SUCCEEDED");

        when(catalog.restock(anyString(), anyString(), anyList())).thenReturn(RestockOutcome.DONE);
        returnService.retryRestock();
        as(admin, get("/admin/returns/" + returnId)).andExpect(jsonPath("$.details.restock").value("DONE"));
        verify(catalog, times(2)).restock(eq("return-" + returnId), anyString(), anyList());
    }
}
