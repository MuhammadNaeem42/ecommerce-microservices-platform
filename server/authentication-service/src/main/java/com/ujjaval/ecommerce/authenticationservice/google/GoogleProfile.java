package com.ujjaval.ecommerce.authenticationservice.google;

import lombok.AllArgsConstructor;
import lombok.Getter;

/** Identity claims taken from a verified Google ID token. */
@Getter
@AllArgsConstructor
public class GoogleProfile {
    private final String subject;
    private final String email;
    private final String givenName;
    private final String familyName;
}
