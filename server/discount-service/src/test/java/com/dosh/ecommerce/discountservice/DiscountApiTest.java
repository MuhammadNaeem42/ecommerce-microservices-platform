package com.dosh.ecommerce.discountservice;

import com.jayway.jsonpath.JsonPath;
import com.dosh.ecommerce.discountservice.client.CatalogClient;
import com.dosh.ecommerce.discountservice.client.CatalogClient.CatalogProduct;
import com.dosh.ecommerce.discountservice.entity.RedemptionStatus;
import com.dosh.ecommerce.discountservice.repository.DiscountCodeRepository;
import com.dosh.ecommerce.discountservice.repository.RedemptionRepository;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class DiscountApiTest {

    private static final String SECRET = "unit-test-secret-unit-test-secret";
    private static final String KEY = "internal-test-key";

    @Autowired private MockMvc mvc;
    @Autowired private DiscountCodeRepository codes;
    @Autowired private RedemptionRepository redemptions;
    @MockitoBean private CatalogClient catalog;

    private final String admin = token("boss", "ADMIN");

    @BeforeEach
    void setUp() {
        redemptions.deleteAll();
        codes.deleteAll();
        when(catalog.lookup(anyCollection())).thenReturn(Map.of(
                1L, new CatalogProduct(1L, "Linen Dress", new BigDecimal("40.00"), null, "Acme", 5, true, null, 0),
                3L, new CatalogProduct(3L, "Old Coat", new BigDecimal("90.00"), null, "Acme", 9, false, null, 0)));
    }

    private static String token(String user, String role) {
        return Jwts.builder().subject(user).claim("roles", List.of(role))
                .expiration(new Date(System.currentTimeMillis() + 3_600_000)) // an hour: built before a possibly slow Spring start
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8))).compact();
    }

    private ResultActions as(String token, MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(token == null ? request : request.header("Authorization", "Bearer " + token));
    }

    private void create(String json) throws Exception {
        as(admin, post("/admin/discounts").contentType(MediaType.APPLICATION_JSON).content(json)).andExpect(status().isCreated());
    }

    private ResultActions check(String token, String code, String items, String email) throws Exception {
        return as(token, post("/check").contentType(MediaType.APPLICATION_JSON).content("""
                {"code":"%s","items":%s%s}""".formatted(code, items, email == null ? "" : ",\"email\":\"" + email + "\"")));
    }

    private ResultActions redeem(String orderRef, String code, long subtotalCents, String email, String username,
                                 boolean confirmed) throws Exception {
        return mvc.perform(post("/internal/redemptions").header("X-Internal-Api-Key", KEY)
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"orderRef":"%s","code":"%s","subtotalCents":%d,"email":%s,"username":%s,"confirmed":%s}"""
                        .formatted(orderRef, code, subtotalCents, email == null ? "null" : "\"" + email + "\"",
                                username == null ? "null" : "\"" + username + "\"", confirmed)));
    }

    private void internal(String path) throws Exception {
        mvc.perform(post(path).header("X-Internal-Api-Key", KEY)).andExpect(status().isNoContent());
    }

    @Test
    void adminsManageCodes() throws Exception {
        as(token("jane", "USER"), get("/admin/discounts")).andExpect(status().isForbidden());
        mvc.perform(get("/admin/discounts")).andExpect(status().isUnauthorized());
        create("""
                {"code":"save10","type":"PERCENT","amount":10,"minSubtotal":50}""");
        as(admin, post("/admin/discounts").contentType(MediaType.APPLICATION_JSON).content("""
                {"code":"SAVE10","type":"FIXED","amount":1}""")).andExpect(status().isConflict());
        as(admin, post("/admin/discounts").contentType(MediaType.APPLICATION_JSON).content("""
                {"code":"TOO-MUCH","type":"PERCENT","amount":150}"""))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.details.amount").exists());
        as(admin, post("/admin/discounts").contentType(MediaType.APPLICATION_JSON).content("""
                {"code":"no spaces","type":"FIXED","amount":1}"""))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.details.code").exists());

        String list = as(admin, get("/admin/discounts")).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].code").value("SAVE10"))
                .andExpect(jsonPath("$[0].label").value("10% off orders of 50.00 USD or more"))
                .andExpect(jsonPath("$[0].active").value(true))
                .andExpect(jsonPath("$[0].uses").value(0))
                .andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(list, "$[0].id")).longValue();

        // a used code cannot be renamed, but can be changed or deleted
        redeem("order-1", "SAVE10", 8000, "a@example.com", null, true).andExpect(status().isOk());
        as(admin, put("/admin/discounts/" + id).contentType(MediaType.APPLICATION_JSON).content("""
                {"code":"SAVE15","type":"PERCENT","amount":10}""")).andExpect(status().isConflict());
        as(admin, put("/admin/discounts/" + id).contentType(MediaType.APPLICATION_JSON).content("""
                {"code":"SAVE10","type":"PERCENT","amount":15,"active":false}"""))
                .andExpect(jsonPath("$.uses").value(1)).andExpect(jsonPath("$.active").value(false));
        as(admin, delete("/admin/discounts/" + id)).andExpect(status().isNoContent());
        assertThat(redemptions.findByOrderRef("order-1")).isPresent(); // history is kept
    }

    @Test
    void storefrontChecksCodesAgainstCatalogPrices() throws Exception {
        create("""
                {"code":"SAVE10","type":"PERCENT","amount":10,"minSubtotal":50}""");
        create("""
                {"code":"OLD","type":"FIXED","amount":5,"expiresAt":"2020-01-01T00:00:00Z"}""");
        create("""
                {"code":"PAUSED","type":"FIXED","amount":5,"active":false}""");
        create("""
                {"code":"BIG","type":"FIXED","amount":500}""");
        String oneDress = "[{\"productId\":1,\"quantity\":1}]";
        String twoDresses = "[{\"productId\":1,\"quantity\":2}]";

        check(null, "save10", oneDress, null).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error").value("Spend 50.00 USD or more on items to use this code."))
                .andExpect(jsonPath("$.details.discountCode").exists());
        check(null, " save10 ", twoDresses, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("SAVE10"))
                .andExpect(jsonPath("$.subtotal").value(80.0))
                .andExpect(jsonPath("$.discount").value(8.0));
        // hidden products are not priced
        check(null, "save10", "[{\"productId\":1,\"quantity\":1},{\"productId\":3,\"quantity\":1}]", null)
                .andExpect(status().isUnprocessableContent());
        check(null, "NOPE", twoDresses, null).andExpect(jsonPath("$.error").value("This code is not valid."));
        check(null, "PAUSED", twoDresses, null).andExpect(jsonPath("$.error").value("This code is not valid."));
        check(null, "OLD", twoDresses, null).andExpect(jsonPath("$.error").value("This code has expired."));
        check(null, "BIG", oneDress, null).andExpect(jsonPath("$.discount").value(40.0)); // never below zero
    }

    @Test
    void limitedCodesCountRedemptionsHoldsAndReleases() throws Exception {
        create("""
                {"code":"ONE-LEFT","type":"FIXED","amount":2,"usageLimit":1}""");
        String scarf = "[{\"productId\":1,\"quantity\":1}]";

        mvc.perform(post("/internal/redemptions").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());

        // a card checkout holds the last use while the customer pays
        redeem("order-1", "one-left", 1500, "jane@example.com", null, false)
                .andExpect(status().isOk()).andExpect(jsonPath("$.discountCents").value(200));
        redeem("order-1", "one-left", 1500, "jane@example.com", null, false) // a retry returns the same answer
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value("ONE-LEFT"));
        check(null, "ONE-LEFT", scarf, null).andExpect(jsonPath("$.error").value("This code has been used up."));
        redeem("order-2", "ONE-LEFT", 1500, null, null, true).andExpect(status().isUnprocessableContent());

        // the hold ran out without payment: the use is free again
        var held = redemptions.findByOrderRef("order-1").orElseThrow();
        held.setHoldUntil(Instant.now().minusSeconds(1));
        redemptions.save(held);
        check(null, "ONE-LEFT", scarf, null).andExpect(status().isOk());

        // cash on delivery takes it at once; cancelling gives it back
        redeem("order-2", "ONE-LEFT", 1500, null, "sam", true).andExpect(status().isOk());
        check(null, "ONE-LEFT", scarf, null).andExpect(jsonPath("$.error").value("This code has been used up."));
        as(admin, get("/admin/discounts")).andExpect(jsonPath("$[0].uses").value(1));
        internal("/internal/redemptions/order-2/release");
        internal("/internal/redemptions/unknown/release");
        check(null, "ONE-LEFT", scarf, null).andExpect(status().isOk());

        // a paid card order is confirmed even if its hold ran out
        internal("/internal/redemptions/order-1/confirm");
        assertThat(redemptions.findByOrderRef("order-1").orElseThrow().getStatus()).isEqualTo(RedemptionStatus.CONFIRMED);
        as(admin, get("/admin/discounts")).andExpect(jsonPath("$[0].uses").value(1));
    }

    @Test
    void oncePerCustomerGoesByEmailOrAccount() throws Exception {
        create("""
                {"code":"WELCOME","type":"PERCENT","amount":20,"oncePerCustomer":true}""");
        String scarf = "[{\"productId\":1,\"quantity\":1}]";
        redeem("order-1", "WELCOME", 4000, "jane@example.com", "jane", true).andExpect(status().isOk())
                .andExpect(jsonPath("$.discountCents").value(800));

        check(null, "WELCOME", scarf, "Jane@Example.com")
                .andExpect(jsonPath("$.error").value("You have already used this code."));
        check(token("jane", "USER"), "WELCOME", scarf, null)
                .andExpect(jsonPath("$.error").value("You have already used this code."));
        check(token("jane", "USER"), "WELCOME", scarf, "other@example.com")
                .andExpect(jsonPath("$.error").value("You have already used this code."));
        check(token("sam", "USER"), "WELCOME", scarf, "sam@example.com").andExpect(status().isOk())
                .andExpect(jsonPath("$.discount").value(8.0));
        mvc.perform(post("/internal/quote").header("X-Internal-Api-Key", KEY).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"WELCOME\",\"subtotalCents\":4000,\"email\":\"jane@example.com\"}"))
                .andExpect(status().isUnprocessableContent());
        mvc.perform(post("/internal/quote").header("X-Internal-Api-Key", KEY).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"WELCOME\",\"subtotalCents\":4000,\"email\":\"new@example.com\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.label").value("20% off"));
        as(admin, get("/admin/discounts")).andExpect(jsonPath("$[*].code").value(contains("WELCOME")));
    }
}
