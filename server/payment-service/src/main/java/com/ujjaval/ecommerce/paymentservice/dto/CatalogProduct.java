package com.ujjaval.ecommerce.paymentservice.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

/** The subset of common-data-service's ProductInfo that checkout needs. */
@Getter
@Setter
@NoArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class CatalogProduct {

    private int id;
    private String name;
    private BigDecimal price;
    private String imageURL;
    private Brand productBrandCategory;

    @Getter
    @Setter
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Brand {
        private String type;
    }

    public String brandName() {
        return productBrandCategory != null ? productBrandCategory.getType() : null;
    }
}
