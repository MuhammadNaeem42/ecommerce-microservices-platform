package com.dosh.ecommerce.paymentservice.entity;

/** PENDING: the items go back in stock as soon as the catalog answers (retried every minute). */
public enum RestockStatus {
    NOT_REQUESTED, PENDING, DONE, FAILED
}
