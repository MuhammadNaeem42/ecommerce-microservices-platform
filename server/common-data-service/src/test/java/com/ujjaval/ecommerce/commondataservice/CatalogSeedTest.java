package com.ujjaval.ecommerce.commondataservice;

import com.ujjaval.ecommerce.commondataservice.dao.sql.info.ProductInfoRepository;
import com.ujjaval.ecommerce.commondataservice.service.interfaces.CatalogSeedService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class CatalogSeedTest {

    @Autowired
    private CatalogSeedService catalogSeedService;

    @Autowired
    private ProductInfoRepository productInfoRepository;

    @Autowired
    private MockMvc mvc;

    @Test
    void catalogIsSeededOnceOnStartupAndNotDuplicated() {
        long afterStartup = productInfoRepository.count();
        assertThat(afterStartup).isEqualTo(1114);

        catalogSeedService.seedCatalogIfEmpty();
        catalogSeedService.seedCatalogIfEmpty();

        assertThat(productInfoRepository.count()).isEqualTo(afterStartup);
    }

    @Test
    void productsCanBeLookedUpByIdWithPrices() throws Exception {
        mvc.perform(get("/products").param("product_id", "1,2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.1.name").value("Solid A-Line Top"))
                .andExpect(jsonPath("$.1.price").value(306.0))
                .andExpect(jsonPath("$.2.productBrandCategory.type").value("Harpa"));
    }
}
