package com.dosh.ecommerce.financeservice.entity;

/** REQUESTED: waiting for the store; PAID: sent, with the transfer's reference; REJECTED and CANCELLED: money back on the balance. */
public enum PayoutStatus { REQUESTED, PAID, REJECTED, CANCELLED }
