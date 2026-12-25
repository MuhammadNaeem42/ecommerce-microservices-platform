package com.ujjaval.ecommerce.paymentservice.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/** Store rules for cash on delivery, from COD_* environment variables. */
@Component
public class CashOnDeliverySettings {

    private final boolean enabled;
    private final long feeCents;
    private final long maxOrderCents;
    private final int maxOpenOrdersPerCustomer;

    public CashOnDeliverySettings(@Value("${cod.enabled:true}") boolean enabled,
                                  @Value("${cod.fee:0}") BigDecimal fee,
                                  @Value("${cod.max-order-total:0}") BigDecimal maxOrderTotal,
                                  @Value("${cod.max-open-orders-per-customer:3}") int maxOpenOrdersPerCustomer) {
        if (fee.signum() < 0 || maxOrderTotal.signum() < 0 || maxOpenOrdersPerCustomer < 1) {
            throw new IllegalStateException("COD_FEE and COD_MAX_ORDER_TOTAL must be 0 or more, "
                    + "COD_MAX_OPEN_ORDERS at least 1.");
        }
        this.enabled = enabled;
        this.feeCents = Money.toCents(fee);
        this.maxOrderCents = Money.toCents(maxOrderTotal);
        this.maxOpenOrdersPerCustomer = maxOpenOrdersPerCustomer;
    }

    public boolean enabled() { return enabled; }
    public long feeCents() { return feeCents; }
    /** 0 means no limit. */
    public long maxOrderCents() { return maxOrderCents; }
    /** Unpaid cash orders one account may have on the way at once; they hold stock without payment. */
    public int maxOpenOrdersPerCustomer() { return maxOpenOrdersPerCustomer; }
}
