package com.ujjaval.ecommerce.authenticationservice.google;

import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier;
import com.google.api.client.http.javanet.NetHttpTransport;
import com.google.api.client.json.gson.GsonFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.util.Collections;
import java.util.Optional;

/**
 * Verifies Google Identity Services credentials: checks the RS256 signature against Google's published
 * keys, the issuer, the expiry and that the audience is this application's OAuth client id.
 */
@Component
public class GoogleIdTokenVerifierAdapter implements GoogleTokenVerifier {

    private static final Logger log = LoggerFactory.getLogger(GoogleIdTokenVerifierAdapter.class);

    private final GoogleIdTokenVerifier verifier;
    private final String clientId;

    public GoogleIdTokenVerifierAdapter(@Value("${google.client-id:}") String clientId) {
        if (clientId == null || clientId.isBlank()) {
            log.warn("GOOGLE_AUTH_CLIENT_ID is not set: Google sign-in is disabled.");
            this.verifier = null;
            this.clientId = null;
        } else {
            this.clientId = clientId.trim();
            this.verifier = new GoogleIdTokenVerifier.Builder(new NetHttpTransport(), GsonFactory.getDefaultInstance())
                    .setAudience(Collections.singletonList(clientId.trim()))
                    .build();
        }
    }

    @Override
    public boolean isConfigured() {
        return verifier != null;
    }

    @Override
    public String clientId() {
        return clientId;
    }

    @Override
    public Optional<GoogleProfile> verify(String idToken) {
        if (verifier == null || idToken == null || idToken.isBlank()) {
            return Optional.empty();
        }
        try {
            GoogleIdToken token = verifier.verify(idToken);
            if (token == null) {
                return Optional.empty();
            }
            GoogleIdToken.Payload payload = token.getPayload();
            if (!Boolean.TRUE.equals(payload.getEmailVerified()) || payload.getEmail() == null) {
                return Optional.empty();
            }
            return Optional.of(new GoogleProfile(payload.getSubject(), payload.getEmail(),
                    (String) payload.get("given_name"), (String) payload.get("family_name")));
        } catch (GeneralSecurityException | IOException | IllegalArgumentException e) {
            log.info("Google ID token rejected: {}", e.getMessage());
            return Optional.empty();
        }
    }
}
