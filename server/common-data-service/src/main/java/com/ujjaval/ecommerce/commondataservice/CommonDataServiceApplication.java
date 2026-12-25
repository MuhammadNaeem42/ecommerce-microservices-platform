package com.ujjaval.ecommerce.commondataservice;

import com.ujjaval.ecommerce.commondataservice.service.interfaces.CatalogSeedService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
@EnableCaching
public class CommonDataServiceApplication {

    public static void main(final String[] args) {
        SpringApplication.run(CommonDataServiceApplication.class, args);
    }

    /** Fills an empty database with the product catalog on startup (set CATALOG_SEED_ENABLED=false to skip). */
    @Bean
    ApplicationRunner seedCatalog(CatalogSeedService catalogSeedService,
                                  @Value("${catalog.seed.enabled:true}") boolean seedEnabled) {
        return args -> {
            if (seedEnabled) {
                catalogSeedService.seedCatalogIfEmpty();
            }
        };
    }
}
