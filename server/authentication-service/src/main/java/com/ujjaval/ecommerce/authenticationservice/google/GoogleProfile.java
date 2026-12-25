package com.ujjaval.ecommerce.authenticationservice.google;

/** The verified identity from a Google ID token. */
public record GoogleProfile(String subject, String email, String givenName, String familyName) {
}
