package com.dosh.ecommerce.reviewservice;

import com.jayway.jsonpath.JsonPath;
import com.dosh.ecommerce.reviewservice.client.CatalogClient;
import com.dosh.ecommerce.reviewservice.client.CatalogClient.CatalogProduct;
import com.dosh.ecommerce.reviewservice.client.PurchaseClient;
import com.dosh.ecommerce.reviewservice.repository.RatingRepository;
import com.dosh.ecommerce.reviewservice.repository.ReviewRepository;
import com.dosh.ecommerce.reviewservice.service.RatingSync;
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
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ReviewApiTest {

    private static final String SECRET = "unit-test-secret-unit-test-secret";
    private static final long DRESS = 4, SKIRT = 5, HIDDEN = 6;

    @Autowired private MockMvc mvc;
    @Autowired private ReviewRepository reviews;
    @Autowired private RatingRepository ratings;
    @Autowired private RatingSync ratingSync;
    @MockitoBean private CatalogClient catalog;
    @MockitoBean private PurchaseClient purchases;

    private final String admin = token("boss", "ADMIN", null);
    private final String jane = token("jane", "USER", "Jane D.");
    private final String sam = token("sam", "USER", "Sam K.");

    @BeforeEach
    void setUp() {
        reviews.deleteAll();
        ratings.deleteAll();
        Map<Long, CatalogProduct> products = Map.of(
                DRESS, product(DRESS, "Linen Wrap Dress", true),
                SKIRT, product(SKIRT, "Pleated Skirt", true),
                HIDDEN, product(HIDDEN, "Old Coat", false));
        when(catalog.lookup(anyCollection())).thenAnswer(call -> {
            Map<Long, CatalogProduct> found = new HashMap<>();
            for (Object id : (java.util.Collection<?>) call.getArgument(0)) {
                if (products.containsKey(id)) {
                    found.put((Long) id, products.get(id));
                }
            }
            return found;
        });
        when(catalog.sendRating(any(), any(), anyInt())).thenReturn(true);
        when(purchases.hasReceived(any(), any())).thenReturn(PurchaseClient.Answer.NO);
        when(purchases.hasReceived(eq("jane"), eq(DRESS))).thenReturn(PurchaseClient.Answer.YES);
        when(purchases.hasReceived(eq("sam"), eq(DRESS))).thenReturn(PurchaseClient.Answer.YES);
    }

    private static CatalogProduct product(long id, String name, boolean active) {
        return new CatalogProduct(id, name, new BigDecimal("39.99"), null, "Acme", 3, active, null, 0);
    }

    private static String token(String username, String role, String name) {
        var builder = Jwts.builder().subject(username).claim("roles", List.of(role));
        if (name != null) {
            builder.claim("name", name);
        }
        return builder.expiration(new Date(System.currentTimeMillis() + 3_600_000)) // an hour: built before a possibly slow Spring start
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8))).compact();
    }

    private ResultActions as(String token, MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.header("Authorization", "Bearer " + token));
    }

    private ResultActions write(String token, long product, String json) throws Exception {
        return as(token, put("/products/" + product + "/reviews/mine").contentType(MediaType.APPLICATION_JSON).content(json));
    }

    @Test
    void onlyCustomersWhoReceivedAProductCanReviewIt() throws Exception {
        mvc.perform(get("/products/" + DRESS + "/reviews")).andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.count").value(0))
                .andExpect(jsonPath("$.summary.average").value(nullValue()));
        mvc.perform(get("/products/" + DRESS + "/reviews/mine")).andExpect(status().isUnauthorized());
        mvc.perform(put("/products/" + DRESS + "/reviews/mine").contentType(MediaType.APPLICATION_JSON)
                .content("{\"rating\":5}")).andExpect(status().isUnauthorized());

        // not delivered yet: no review
        as(jane, get("/products/" + SKIRT + "/reviews/mine"))
                .andExpect(jsonPath("$.canReview").value(false))
                .andExpect(jsonPath("$.reason").value(containsString("delivered")));
        write(jane, SKIRT, "{\"rating\":1}").andExpect(status().isForbidden());
        // payment-service down: say so rather than refuse
        when(purchases.hasReceived(eq("jane"), eq(SKIRT))).thenReturn(PurchaseClient.Answer.UNKNOWN);
        write(jane, SKIRT, "{\"rating\":1}").andExpect(status().isServiceUnavailable());
        // hidden or unknown products cannot be reviewed
        write(jane, HIDDEN, "{\"rating\":1}").andExpect(status().isNotFound());
        write(jane, 999, "{\"rating\":1}").andExpect(status().isNotFound());

        as(jane, get("/products/" + DRESS + "/reviews/mine"))
                .andExpect(jsonPath("$.canReview").value(true))
                .andExpect(jsonPath("$.review").value(nullValue()));
        write(jane, DRESS, "{\"rating\":6}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details.rating").exists());
        write(jane, DRESS, "{\"rating\":4,\"title\":\"  Lovely fabric \",\"body\":\"Runs a little small.\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.author").value("Jane D."))
                .andExpect(jsonPath("$.title").value("Lovely fabric"));
        verify(catalog).sendRating(DRESS, new BigDecimal("4.00"), 1);
        // writing again edits the same review
        write(jane, DRESS, "{\"rating\":5,\"title\":\"Lovely fabric\",\"body\":\"\"}").andExpect(status().isOk());
        write(sam, DRESS, "{\"rating\":2,\"body\":\"Colour faded after one wash.\"}").andExpect(status().isOk());
        verify(catalog).sendRating(DRESS, new BigDecimal("3.50"), 2);
        assertThat(ratings.findById(DRESS).orElseThrow().isSentToCatalog()).isTrue();

        mvc.perform(get("/products/" + DRESS + "/reviews")).andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.count").value(2))
                .andExpect(jsonPath("$.summary.average").value(3.5))
                .andExpect(jsonPath("$.summary.distribution[4]").value(1))
                .andExpect(jsonPath("$.summary.distribution[1]").value(1))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].rating").value(2)) // newest first: sam wrote after jane
                .andExpect(jsonPath("$.items[1].body").value(nullValue())) // an empty body is stored as none
                .andExpect(jsonPath("$.items[*].author").value(containsInAnyOrder("Jane D.", "Sam K.")));
        mvc.perform(get("/products/" + DRESS + "/reviews").param("sort", "lowest"))
                .andExpect(jsonPath("$.items[0].rating").value(2));
        mvc.perform(get("/products/" + DRESS + "/reviews").param("sort", "highest"))
                .andExpect(jsonPath("$.items[0].rating").value(5));
        // a token without a name shows a neutral author
        when(purchases.hasReceived(eq("boss"), eq(DRESS))).thenReturn(PurchaseClient.Answer.YES);
        write(admin, DRESS, "{\"rating\":3}").andExpect(jsonPath("$.author").value("Customer"));
        as(admin, delete("/products/" + DRESS + "/reviews/mine")).andExpect(status().isNoContent());

        // moderation: a hidden review is neither shown nor counted
        as(jane, get("/admin/reviews")).andExpect(status().isForbidden());
        String list = as(admin, get("/admin/reviews").param("q", "faded")).andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].username").value("sam"))
                .andExpect(jsonPath("$.items[0].productName").value("Linen Wrap Dress"))
                .andReturn().getResponse().getContentAsString();
        long samReview = ((Number) JsonPath.read(list, "$.items[0].id")).longValue();
        as(admin, get("/admin/reviews").param("q", "linen wrap")).andExpect(jsonPath("$.total").value(2));
        as(admin, patch("/admin/reviews/" + samReview).contentType(MediaType.APPLICATION_JSON)
                .content("{\"hidden\":true}")).andExpect(status().isNoContent());
        mvc.perform(get("/products/" + DRESS + "/reviews"))
                .andExpect(jsonPath("$.summary.count").value(1))
                .andExpect(jsonPath("$.items.length()").value(1));
        verify(catalog, times(2)).sendRating(DRESS, new BigDecimal("5.00"), 1); // also after jane changed to 5
        as(admin, get("/admin/reviews").param("hidden", "true")).andExpect(jsonPath("$.total").value(1));
        as(admin, get("/admin/reviews").param("rating", "5")).andExpect(jsonPath("$.total").value(1));

        // customers can delete their own review; the rating follows
        as(jane, delete("/products/" + DRESS + "/reviews/mine")).andExpect(status().isNoContent());
        verify(catalog).sendRating(DRESS, null, 0);
        as(admin, delete("/admin/reviews/" + samReview)).andExpect(status().isNoContent());
        as(admin, get("/admin/reviews")).andExpect(jsonPath("$.total").value(0));
        as(admin, delete("/admin/reviews/" + samReview)).andExpect(status().isNotFound());
    }

    @Test
    void customersSeeWhichOfTheirItemsTheyReviewed() throws Exception {
        mvc.perform(get("/reviews/mine").param("productIds", "4")).andExpect(status().isUnauthorized());
        write(jane, DRESS, "{\"rating\":4,\"body\":\"Lovely linen\"}").andExpect(status().isOk());
        write(sam, DRESS, "{\"rating\":2}").andExpect(status().isOk());
        as(jane, get("/reviews/mine").param("productIds", DRESS + ", " + SKIRT + ",,"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].productId").value(DRESS))
                .andExpect(jsonPath("$[0].rating").value(4))
                .andExpect(jsonPath("$[0].hidden").value(false));
        as(jane, get("/reviews/mine").param("productIds", "")).andExpect(jsonPath("$.length()").value(0));
        as(jane, get("/reviews/mine").param("productIds", "4,abc")).andExpect(status().isBadRequest());
    }

    @Test
    void ratingsTheCatalogMissedAreSentAgain() throws Exception {
        when(catalog.sendRating(any(), any(), anyInt())).thenReturn(false);
        write(jane, DRESS, "{\"rating\":4}").andExpect(status().isOk());
        assertThat(ratings.findById(DRESS).orElseThrow().isSentToCatalog()).isFalse();

        when(catalog.sendRating(any(), any(), anyInt())).thenReturn(true);
        ratingSync.sendPending();
        verify(catalog, times(2)).sendRating(DRESS, new BigDecimal("4.00"), 1);
        assertThat(ratings.findById(DRESS).orElseThrow().isSentToCatalog()).isTrue();
        ratingSync.sendPending(); // nothing left to send
        verify(catalog, times(2)).sendRating(any(), any(), anyInt());
    }

    @Test
    void deletedProductsTakeTheirReviewsWithThem() throws Exception {
        write(jane, DRESS, "{\"rating\":4}").andExpect(status().isOk());
        mvc.perform(delete("/internal/products/" + DRESS)).andExpect(status().isUnauthorized());
        mvc.perform(delete("/internal/products/" + DRESS).header("X-Internal-Api-Key", "wrong"))
                .andExpect(status().isUnauthorized());
        mvc.perform(delete("/internal/products/" + DRESS).header("X-Internal-Api-Key", "internal-test-key"))
                .andExpect(status().isNoContent());
        assertThat(reviews.count()).isZero();
        assertThat(ratings.findById(DRESS)).isEmpty();
        // admins still see reviews whose product the catalog cannot name, under the stored name
        when(purchases.hasReceived(eq("jane"), eq(SKIRT))).thenReturn(PurchaseClient.Answer.YES);
        write(jane, SKIRT, "{\"rating\":3}").andExpect(status().isOk());
        when(catalog.lookup(anyCollection())).thenThrow(new com.dosh.ecommerce.reviewservice.exception.ApiException(
                org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE, "down"));
        as(admin, get("/admin/reviews")).andExpect(jsonPath("$.items[0].productName").value("Pleated Skirt"));
    }
}
