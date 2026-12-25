package com.ujjaval.ecommerce.authenticationservice.google;

import java.util.Optional;

public interface GoogleTokenVerifier {

    boolean isConfigured();

    /** Returns the profile for a valid ID token whose email Google has verified, or empty otherwise. */
    Optional<GoogleProfile> verify(String idToken);
}
