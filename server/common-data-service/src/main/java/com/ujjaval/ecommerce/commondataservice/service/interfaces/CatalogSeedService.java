package com.ujjaval.ecommerce.commondataservice.service.interfaces;

public interface CatalogSeedService {

    /**
     * Loads the product catalog from src/main/resources/seed_data into an empty database.
     * Does nothing when products already exist, so restarts never duplicate the catalog.
     */
    boolean seedCatalogIfEmpty();
}
