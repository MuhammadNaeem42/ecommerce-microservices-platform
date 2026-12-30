package com.dosh.ecommerce.financeservice.entity;

/** What moved a shop's balance. Credits are positive, debits negative. */
public enum EntryType {
    /** The items of a delivered package, at the shop's prices. */
    SALE("Sale"),
    /** The package's share of what the customer paid for delivery: the shop sends it itself. */
    DELIVERY("Delivery charge"),
    /** The store's commission on the items. */
    COMMISSION("Commission"),
    /** Cash on delivery: the shop's courier kept the customer's cash. */
    CASH_COLLECTED("Cash collected by your courier"),
    /** A return refunded to the customer. */
    REFUND("Refund"),
    /** The commission on refunded items, given back. */
    COMMISSION_REFUND("Commission given back"),
    /** Set by an admin, with the reason. */
    ADJUSTMENT("Adjustment"),
    /** Money paid out to the shop's bank account (taken off when asked for). */
    PAYOUT("Payout"),
    /** A payout that was cancelled or rejected: back on the balance. */
    PAYOUT_RETURNED("Payout returned");

    private final String label;

    EntryType(String label) {
        this.label = label;
    }

    public String label() { return label; }
}
