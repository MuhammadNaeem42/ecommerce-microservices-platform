package com.ujjaval.ecommerce.authenticationservice.google;

import java.util.Optional;

public interface GoogleTokenVerifier {

    boolean isConfigured();

    /** The OAuth client id the browser must use, or null when Google sign-in is off. */
    String clientId();

    /** Returns the profile for a valid ID token whose email Google has verified, or empty otherwise. */
    Optional<GoogleProfile> verify(String idToken);
}
