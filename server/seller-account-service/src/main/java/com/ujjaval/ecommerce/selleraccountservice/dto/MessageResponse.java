package com.ujjaval.ecommerce.selleraccountservice.dto;

import com.ujjaval.ecommerce.selleraccountservice.entity.nosql.SellerMessageDetails;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public class MessageResponse {
    private final String threadId;
    private final SellerMessageDetails message;
}
