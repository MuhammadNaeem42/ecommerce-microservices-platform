package com.dosh.ecommerce.wishlistservice;

import com.dosh.ecommerce.wishlistservice.client.CatalogClient;
import com.dosh.ecommerce.wishlistservice.client.CatalogClient.CatalogProduct;
import com.dosh.ecommerce.wishlistservice.exception.ApiException;
import com.dosh.ecommerce.wishlistservice.repository.WishlistRepository;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.*;

import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class WishlistApiTest {

    private static final String SECRET = "unit-test-secret-unit-test-secret";

    @Autowired private MockMvc mvc;
    @Autowired private WishlistRepository wishlist;
    @MockitoBean private CatalogClient catalog;

    /** What the catalog currently has; tests change it to hide or delete products. */
    private final Map<Long, CatalogProduct> products = new HashMap<>();

    @BeforeEach
    void setUp() {
        wishlist.deleteAll();
        products.clear();
        products.put(1L, new CatalogProduct(1L, "Linen Wrap Dress", new BigDecimal("39.99"), "/images/a.jpg", "Acme", 3, true,
                new BigDecimal("4.50"), 2));
        products.put(2L, new CatalogProduct(2L, "Pleated Skirt", new BigDecimal("25.00"), null, "Acme", 0, true, null, 0));
        products.put(3L, new CatalogProduct(3L, "Draft Top", new BigDecimal("10.00"), null, "Acme", 5, false, null, 0));
        when(catalog.lookup(anyCollection())).thenAnswer(inv -> {
            Collection<Long> ids = inv.getArgument(0);
            Map<Long, CatalogProduct> result = new LinkedHashMap<>();
            ids.forEach(id -> { if (products.containsKey(id)) result.put(id, products.get(id)); });
            return result;
        });
    }

    private static String token(String user) {
        return Jwts.builder().subject(user).claim("roles", List.of("USER"))
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8))).compact();
    }

    private ResultActions as(String token, MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.header("Authorization", "Bearer " + token));
    }

    @Test
    void customersSaveProductsForLater() throws Exception {
        String jane = token("jane");
        mvc.perform(get("/items")).andExpect(status().isUnauthorized());
        mvc.perform(put("/items/1")).andExpect(status().isUnauthorized());

        as(jane, put("/items/1")).andExpect(status().isNoContent());
        as(jane, put("/items/1")).andExpect(status().isNoContent()); // twice is harmless
        as(jane, put("/items/2")).andExpect(status().isNoContent());
        as(jane, put("/items/3")).andExpect(status().isNotFound()); // hidden
        as(jane, put("/items/99")).andExpect(status().isNotFound());

        as(jane, get("/items")).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(2)) // newest first
                .andExpect(jsonPath("$[0].inStock").value(false))
                .andExpect(jsonPath("$[1].name").value("Linen Wrap Dress"))
                .andExpect(jsonPath("$[1].rating").value(4.5))
                .andExpect(jsonPath("$[1].reviewCount").value(2));
        as(token("sam"), get("/items")).andExpect(jsonPath("$").isEmpty());

        // hidden in the catalog: off the list, back when shown again
        CatalogProduct dress = products.get(1L);
        products.put(1L, new CatalogProduct(1L, dress.name(), dress.price(), dress.imageUrl(), dress.brand(), dress.stock(),
                false, null, 0));
        as(jane, get("/items")).andExpect(jsonPath("$.length()").value(1));
        products.put(1L, dress);
        as(jane, get("/items")).andExpect(jsonPath("$.length()").value(2));

        as(jane, delete("/items/2")).andExpect(status().isNoContent());
        as(jane, delete("/items/2")).andExpect(status().isNoContent());
        as(jane, get("/items")).andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void catalogReportsDeletedProducts() throws Exception {
        as(token("jane"), put("/items/1")).andExpect(status().isNoContent());
        as(token("sam"), put("/items/1")).andExpect(status().isNoContent());

        mvc.perform(delete("/internal/products/1")).andExpect(status().isUnauthorized());
        as(token("jane"), delete("/internal/products/1")).andExpect(status().isForbidden());
        mvc.perform(delete("/internal/products/1").header("X-Internal-Api-Key", "internal-test-key"))
                .andExpect(status().isNoContent());
        as(token("jane"), get("/items")).andExpect(jsonPath("$").isEmpty());
        as(token("sam"), get("/items")).andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void catalogOutageIsReportedNotHidden() throws Exception {
        as(token("jane"), put("/items/1")).andExpect(status().isNoContent());
        when(catalog.lookup(anyCollection())).thenThrow(
                new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "The product catalog is unavailable, try again shortly."));
        as(token("jane"), get("/items")).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error").value("The product catalog is unavailable, try again shortly."));
    }
}
