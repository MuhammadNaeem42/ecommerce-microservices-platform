package com.ujjaval.ecommerce.paymentservice;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ujjaval.ecommerce.paymentservice.client.ProductCatalogClient;
import com.ujjaval.ecommerce.paymentservice.dao.CustomerOrderRepository;
import com.ujjaval.ecommerce.paymentservice.dto.CatalogProduct;
import com.ujjaval.ecommerce.paymentservice.entity.CustomerOrder;
import com.ujjaval.ecommerce.paymentservice.entity.OrderStatus;
import com.ujjaval.ecommerce.paymentservice.service.PaymentGateway;
import com.ujjaval.ecommerce.paymentservice.service.PaymentIntentCommand;
import com.ujjaval.ecommerce.paymentservice.service.PaymentIntentDetails;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class PaymentFlowTest {

    private static final String JWT_SECRET = "unit-test-secret-unit-test-secret";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private CustomerOrderRepository orderRepository;

    @MockBean
    private PaymentGateway paymentGateway;

    @MockBean
    private ProductCatalogClient catalogClient;

    @BeforeEach
    void setUp() {
        orderRepository.deleteAll();
        when(paymentGateway.isConfigured()).thenReturn(true);

        Map<Integer, CatalogProduct> catalog = new HashMap<>();
        catalog.put(7, product(7, "Solid A-Line Top", "306", "SASSAFRAS"));
        catalog.put(9, product(9, "Running Shoes", "49.99", "Nike"));
        when(catalogClient.findByIds(anyCollection())).thenAnswer(inv -> {
            Map<Integer, CatalogProduct> found = new HashMap<>();
            for (Object id : (java.util.Collection<?>) inv.getArgument(0)) {
                if (catalog.containsKey(id)) {
                    found.put((Integer) id, catalog.get(id));
                }
            }
            return found;
        });
        when(paymentGateway.createPaymentIntent(any())).thenAnswer(inv -> {
            PaymentIntentCommand c = inv.getArgument(0);
            return PaymentIntentDetails.builder().id("pi_" + c.getOrderId()).clientSecret("pi_" + c.getOrderId() + "_secret_x")
                    .status("requires_payment_method").amount(c.getAmountCents()).currency(c.getCurrency()).build();
        });
    }

    @Test
    void createIntentUsesCatalogPricesAndShippingCharge() throws Exception {
        JsonNode body = createIntent(checkoutJson("premium"), null);

        // 306.00 + 2 x 49.99 = 405.98, + 10.00 premium shipping
        assertThat(body.get("subtotal").decimalValue()).isEqualByComparingTo("405.98");
        assertThat(body.get("deliveryCharge").decimalValue()).isEqualByComparingTo("10.00");
        assertThat(body.get("total").decimalValue()).isEqualByComparingTo("415.98");
        assertThat(body.get("clientSecret").asText()).endsWith("_secret_x");

        ArgumentCaptor<PaymentIntentCommand> captor = ArgumentCaptor.forClass(PaymentIntentCommand.class);
        verify(paymentGateway).createPaymentIntent(captor.capture());
        assertThat(captor.getValue().getAmountCents()).isEqualTo(41598L);
        assertThat(captor.getValue().getReceiptEmail()).isEqualTo("jane@example.com");

        CustomerOrder order = orderRepository.findById(body.get("orderId").asLong()).orElseThrow();
        assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);
        assertThat(order.getItems()).hasSize(2);
        assertThat(order.getUsername()).isNull();
    }

    @Test
    void createIntentLinksOrderToSignedInUser() throws Exception {
        JsonNode body = createIntent(checkoutJson("free"), "Bearer " + token("jane"));
        CustomerOrder order = orderRepository.findById(body.get("orderId").asLong()).orElseThrow();
        assertThat(order.getUsername()).isEqualTo("jane");
        assertThat(order.getTotalCents()).isEqualTo(40598L);
    }

    @Test
    void unknownProductIsRejected() throws Exception {
        String json = checkoutJson("free").replace("\"productId\":9", "\"productId\":12345");
        mvc.perform(post("/payment/intent").contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("These products no longer exist: [12345]"));
    }

    @Test
    void invalidAddressIsRejected() throws Exception {
        String json = checkoutJson("free").replace("\"zipCode\":\"77058\"", "\"zipCode\":\"abc\"");
        mvc.perform(post("/payment/intent").contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details[0]").value("shippingAddress.zipCode must be a valid ZIP code"));
    }

    @Test
    void unknownShippingOptionIsRejected() throws Exception {
        mvc.perform(post("/payment/intent").contentType(MediaType.APPLICATION_JSON).content(checkoutJson("teleport")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void confirmMarksOrderPaidWhenStripeReportsSuccess() throws Exception {
        JsonNode intent = createIntent(checkoutJson("express"), null);
        long orderId = intent.get("orderId").asLong();
        String piId = intent.get("paymentIntentId").asText();

        when(paymentGateway.retrievePaymentIntent(piId)).thenReturn(succeeded(piId, orderId, 42098L));

        mvc.perform(post("/payment/confirm").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":" + orderId + ",\"paymentIntentId\":\"" + piId + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAID"))
                .andExpect(jsonPath("$.paymentFailed").value(false))
                .andExpect(jsonPath("$.card.last4").value("4242"))
                .andExpect(jsonPath("$.receiptUrl").value("https://pay.stripe.com/receipts/x"))
                .andExpect(jsonPath("$.items.length()").value(2));

        assertThat(orderRepository.findById(orderId).orElseThrow().getStatus()).isEqualTo(OrderStatus.PAID);
    }

    @Test
    void confirmRejectsSucceededIntentWithDifferentAmount() throws Exception {
        JsonNode intent = createIntent(checkoutJson("free"), null);
        long orderId = intent.get("orderId").asLong();
        String piId = intent.get("paymentIntentId").asText();

        when(paymentGateway.retrievePaymentIntent(piId)).thenReturn(succeeded(piId, orderId, 100L));

        mvc.perform(post("/payment/confirm").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":" + orderId + ",\"paymentIntentId\":\"" + piId + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAYMENT_FAILED"));
    }

    @Test
    void declinedCardFailsOrderButRetryCanStillSucceed() throws Exception {
        JsonNode intent = createIntent(checkoutJson("free"), null);
        long orderId = intent.get("orderId").asLong();
        String piId = intent.get("paymentIntentId").asText();
        String confirm = "{\"orderId\":" + orderId + ",\"paymentIntentId\":\"" + piId + "\"}";

        when(paymentGateway.retrievePaymentIntent(piId)).thenReturn(PaymentIntentDetails.builder().id(piId)
                .status("requires_payment_method").amount(40598L).currency("usd")
                .lastErrorMessage("Your card was declined.").build());
        mvc.perform(post("/payment/confirm").contentType(MediaType.APPLICATION_JSON).content(confirm))
                .andExpect(jsonPath("$.status").value("PAYMENT_FAILED"))
                .andExpect(jsonPath("$.failureReason").value("Your card was declined."));

        when(paymentGateway.retrievePaymentIntent(piId)).thenReturn(succeeded(piId, orderId, 40598L));
        mvc.perform(post("/payment/confirm").contentType(MediaType.APPLICATION_JSON).content(confirm))
                .andExpect(jsonPath("$.status").value("PAID"));
    }

    @Test
    void confirmRejectsPaymentIntentOfAnotherOrder() throws Exception {
        JsonNode intent = createIntent(checkoutJson("free"), null);
        mvc.perform(post("/payment/confirm").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":" + intent.get("orderId").asLong() + ",\"paymentIntentId\":\"pi_other\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void ordersRequireSignInAndOnlyShowOwnOrders() throws Exception {
        createIntent(checkoutJson("free"), "Bearer " + token("jane"));
        createIntent(checkoutJson("free"), "Bearer " + token("bob"));
        createIntent(checkoutJson("free"), null);

        mvc.perform(get("/orders")).andExpect(status().isUnauthorized());
        mvc.perform(get("/orders").header("Authorization", "Bearer not-a-jwt")).andExpect(status().isUnauthorized());
        mvc.perform(get("/orders").header("Authorization", "Bearer " + token("jane")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void tokenSignedWithAnotherSecretIsIgnored() throws Exception {
        String forged = Jwts.builder().setSubject("jane").setExpiration(new Date(System.currentTimeMillis() + 60000))
                .signWith(SignatureAlgorithm.HS256, "another-secret-another-secret".getBytes(StandardCharsets.UTF_8)).compact();
        mvc.perform(get("/orders").header("Authorization", "Bearer " + forged)).andExpect(status().isUnauthorized());
    }

    private JsonNode createIntent(String json, String authorization) throws Exception {
        var request = post("/payment/intent").contentType(MediaType.APPLICATION_JSON).content(json);
        if (authorization != null) {
            request.header("Authorization", authorization);
        }
        MvcResult result = mvc.perform(request).andExpect(status().isCreated()).andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private static String checkoutJson(String shippingOption) {
        return "{\"items\":[{\"productId\":7,\"quantity\":1},{\"productId\":9,\"quantity\":2}],"
                + "\"shippingOption\":\"" + shippingOption + "\","
                + "\"shippingAddress\":{\"firstName\":\"Jane\",\"lastName\":\"Doe\",\"email\":\"Jane@Example.com\","
                + "\"addressLine1\":\"2600 Bay Area Blvd\",\"addressLine2\":\"Apt 304\",\"city\":\"Houston\","
                + "\"stateCode\":\"TX\",\"zipCode\":\"77058\",\"phoneNumber\":\"713-555-0100\"}}";
    }

    private static PaymentIntentDetails succeeded(String piId, long orderId, long amount) {
        return PaymentIntentDetails.builder().id(piId).status("succeeded").amount(amount).currency("usd")
                .orderIdMetadata(String.valueOf(orderId)).chargeId("ch_1").balanceTransactionId("txn_1")
                .receiptUrl("https://pay.stripe.com/receipts/x").cardBrand("visa").cardLast4("4242")
                .cardExpMonth(12L).cardExpYear(2030L).build();
    }

    private static CatalogProduct product(int id, String name, String price, String brand) {
        CatalogProduct p = new CatalogProduct();
        p.setId(id);
        p.setName(name);
        p.setPrice(new BigDecimal(price));
        p.setImageURL("https://img/" + id + ".jpg");
        CatalogProduct.Brand b = new CatalogProduct.Brand();
        b.setType(brand);
        p.setProductBrandCategory(b);
        return p;
    }

    private static String token(String username) {
        return Jwts.builder().setSubject(username).setIssuedAt(new Date())
                .setExpiration(new Date(System.currentTimeMillis() + 3_600_000))
                .signWith(SignatureAlgorithm.HS256, JWT_SECRET.getBytes(StandardCharsets.UTF_8)).compact();
    }
}
