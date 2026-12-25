package com.ujjaval.ecommerce.commondataservice;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Exercises every catalog query against the seeded data (counts come from seed_data/web-data.txt). */
@SpringBootTest
@AutoConfigureMockMvc
class CatalogApiTest {

    @Autowired
    private MockMvc mvc;

    @Test
    void homeScreenHasBrandsApparelsAndCarousel() throws Exception {
        mvc.perform(get("/home"))
                .andExpect(status().isOk())
                // 6 brand tiles are seeded, but Mango has no products so it is skipped
                .andExpect(jsonPath("$.brands.length()").value(5))
                .andExpect(jsonPath("$.apparels.length()").value(6))
                .andExpect(jsonPath("$.carousels.length()").value(9))
                .andExpect(jsonPath("$.brands[0].imageURL").value(startsWith("https://")));
    }

    @Test
    void tabsListBrandsAndApparelsPerGender() throws Exception {
        mvc.perform(get("/tabs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.women.brands.length()").value(10))
                .andExpect(jsonPath("$.men.apparels.length()").value(greaterThan(0)))
                .andExpect(jsonPath("$.homeAndLiving.brands[0].value").isString());
    }

    @Test
    void productsAreFilteredSortedAndPaged() throws Exception {
        // gender 1 = Women (295 products), price range 1 = Under $50 (32 of them)
        mvc.perform(get("/products").param("q", "genders=1::prices=1::sortby=3::page=0,16"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalCount").value(32))
                .andExpect(jsonPath("$.products.length()").value(16))
                .andExpect(jsonPath("$.products[0].price").value(10.0))
                .andExpect(jsonPath("$.products[0].name").value("Women Solid Parallel Trousers"));

        mvc.perform(get("/products").param("q", "genders=1::page=16,16"))
                .andExpect(jsonPath("$.totalCount").value(295))
                .andExpect(jsonPath("$.products.length()").value(16));

        mvc.perform(get("/products").param("q", "category=all::sortby=4::page=0,5"))
                .andExpect(jsonPath("$.totalCount").value(1114))
                // the most expensive products are in the "Above $400" range
                .andExpect(jsonPath("$.products[0].price").value(greaterThan(400.0)));
    }

    @Test
    void filterAttributesCountProductsPerCategory() throws Exception {
        mvc.perform(get("/filter").param("q", "genders=1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.genders.length()").value(6))
                .andExpect(jsonPath("$.genders[?(@.value=='Women')].totalItems").value(contains(295)))
                .andExpect(jsonPath("$.prices[0].totalItems").value(32))
                .andExpect(jsonPath("$.sortby.length()").value(4))
                .andExpect(jsonPath("$.brands[0].totalItems").value(greaterThan(0)));
    }

    @Test
    void searchSuggestionListContainsAllKeywordGroups() throws Exception {
        mvc.perform(get("/search-suggestion-list"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.genderKeywords.length()").value(6))
                .andExpect(jsonPath("$.apparelKeywords.length()").value(37))
                .andExpect(jsonPath("$.brandKeywords.length()").value(273))
                .andExpect(jsonPath("$.productKeywords.length()").value(725))
                .andExpect(jsonPath("$.threeAttrKeywords[0].attr1_type").isString())
                .andExpect(jsonPath("$.genderApparelKeywords[0].attr2_id").isNumber());
    }
}
