package com.ujjaval.ecommerce.selleraccountservice.entity.nosql;

import lombok.*;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@ToString
public class SellerAccountNotification {

    /** 0 = info, 1 = warning, 2 = critical. */
    private int severityLevel;

    private boolean starred;

    private String notificationMsg;

    private String timestamp;
}
