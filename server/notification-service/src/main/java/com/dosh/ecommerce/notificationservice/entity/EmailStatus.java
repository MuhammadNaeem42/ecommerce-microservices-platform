package com.dosh.ecommerce.notificationservice.entity;

/** PENDING: waiting to be sent (or retried). FAILED: gave up after many tries. EXPIRED: too late to be useful. */
public enum EmailStatus {
    PENDING, SENT, FAILED, EXPIRED
}
