package com.dosh.ecommerce.selleraccountservice.dto;

import com.dosh.ecommerce.selleraccountservice.entity.nosql.SellerMessageDetails;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public class MessageResponse {
    private final String threadId;
    private final SellerMessageDetails message;
}
