package com.ujjaval.ecommerce.selleraccountservice.entity.nosql;

import lombok.*;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.util.ArrayList;
import java.util.List;

/** Per-seller document holding the high-volume data: message threads, reviews and notifications. */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@ToString
@Document
public class SellerBulkInfo {

    /** Same value as SellerInfo.id. */
    @Id
    private int id;

    private SellerMessage sellerMessage = new SellerMessage();

    private List<SellerReview> sellerReview = new ArrayList<>();

    private List<SellerAccountNotification> sellerAccountNotification = new ArrayList<>();

    public SellerBulkInfo(int id) {
        this.id = id;
    }
}
