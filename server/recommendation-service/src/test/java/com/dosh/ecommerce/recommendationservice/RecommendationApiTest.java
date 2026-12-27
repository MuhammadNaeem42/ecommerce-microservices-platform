package com.dosh.ecommerce.recommendationservice;

import com.dosh.ecommerce.recommendationservice.repository.PurchaseLineRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class RecommendationApiTest {

    @Autowired private MockMvc mvc;
    @Autowired private PurchaseLineRepository lines;

    @BeforeEach
    void clean() {
        lines.deleteAll();
    }

    private ResultActions placed(String ref, String productIds, String placedAt) throws Exception {
        return mvc.perform(put("/internal/purchases/" + ref).header("X-Internal-Api-Key", "internal-test-key")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"productIds\":" + productIds + ",\"placedAt\":\"" + placedAt + "\"}"));
    }

    @Test
    void onlyPaymentServiceCanReportOrders() throws Exception {
        mvc.perform(put("/internal/purchases/order-1").contentType(MediaType.APPLICATION_JSON)
                .content("{\"productIds\":[1,2]}")).andExpect(status().isUnauthorized());
        mvc.perform(put("/internal/purchases/order-1").header("X-Internal-Api-Key", "wrong")
                .contentType(MediaType.APPLICATION_JSON).content("{\"productIds\":[1,2]}")).andExpect(status().isUnauthorized());
        placed("order-1", "[]", "2026-01-01T00:00:00Z").andExpect(status().isBadRequest());
        assertThat(lines.count()).isZero();
    }

    @Test
    void customersAlsoBoughtComesFromPlacedOrders() throws Exception {
        placed("order-1", "[1,2,3]", "2026-01-01T10:00:00Z").andExpect(status().isNoContent());
        placed("order-2", "[1,2]", "2026-01-02T10:00:00Z").andExpect(status().isNoContent());
        placed("order-3", "[1,4]", "2026-01-03T10:00:00Z").andExpect(status().isNoContent());
        placed("order-3", "[1,4]", "2026-01-03T10:00:00Z").andExpect(status().isNoContent()); // resent: counted once
        placed("order-4", "[5,6]", "2026-01-04T10:00:00Z").andExpect(status().isNoContent());

        // 2 shares two orders with 1; 4 and 3 one each, 4 more recently
        mvc.perform(get("/bought-together").param("productIds", "1")).andExpect(status().isOk())
                .andExpect(jsonPath("$").value(contains(2, 4, 3)));
        // 3 and 4 share one order each with 1 or 2; 4 was bought more recently
        mvc.perform(get("/bought-together").param("productIds", "1,2").param("limit", "1"))
                .andExpect(jsonPath("$").value(contains(4)));
        mvc.perform(get("/bought-together").param("productIds", "9")).andExpect(jsonPath("$").isEmpty());
        mvc.perform(get("/bought-together").param("productIds", "x")).andExpect(jsonPath("$").isEmpty());

        // a cancelled order stops counting
        mvc.perform(delete("/internal/purchases/order-2").header("X-Internal-Api-Key", "internal-test-key"))
                .andExpect(status().isNoContent());
        mvc.perform(get("/bought-together").param("productIds", "1"))
                .andExpect(jsonPath("$").value(contains(4, 3, 2)));
        mvc.perform(delete("/internal/purchases/unknown").header("X-Internal-Api-Key", "internal-test-key"))
                .andExpect(status().isNoContent());
    }
}
