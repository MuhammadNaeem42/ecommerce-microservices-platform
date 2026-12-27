package com.dosh.ecommerce.authenticationservice.client;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Duration;
import java.time.Instant;

/** Asks notification-service to email a password reset link. */
@Component
public class NotificationClient {

    private static final Logger log = LoggerFactory.getLogger(NotificationClient.class);

    record PasswordResetEmail(String key, String to, String firstName, String token, Instant expiresAt) {
    }

    private final RestClient rest;
    private final String internalKey;

    public NotificationClient(RestClient.Builder builder, @Value("${notification.base-url}") String baseUrl,
                              @Value("${security.internal-api-key:}") String internalKey) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(3));
        factory.setReadTimeout(Duration.ofSeconds(5));
        this.rest = builder.clone().baseUrl(baseUrl.replaceAll("/+$", "")).requestFactory(factory).build();
        this.internalKey = internalKey == null ? "" : internalKey.trim();
        if (this.internalKey.isEmpty()) {
            log.warn("INTERNAL_API_KEY is not set: password reset emails cannot be sent.");
        }
    }

    /** False if notification-service could not be reached or refused the email. */
    public boolean sendPasswordReset(String key, String to, String firstName, String token, Instant expiresAt) {
        if (internalKey.isEmpty()) {
            return false;
        }
        try {
            rest.post().uri("/internal/emails/password-reset").header("X-Internal-Api-Key", internalKey)
                    .body(new PasswordResetEmail(key, to, firstName, token, expiresAt)).retrieve().toBodilessEntity();
            return true;
        } catch (RestClientException e) {
            log.warn("Could not hand a password reset email to notification-service: {}", e.getMessage());
            return false;
        }
    }
}
