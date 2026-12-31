package com.dosh.ecommerce.selleraccountservice.entity;

/** The shop's identity check. NONE: documents not sent yet; SUBMITTED: waiting for the store; REJECTED: send them again. */
public enum VerificationStatus { NONE, SUBMITTED, VERIFIED, REJECTED }
