package com.ujjaval.ecommerce.selleraccountservice.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

/**
 * Reads the username from a JWT issued by authentication-service. Both services sign/verify with the
 * shared JWT_SECRET.
 */
@Component
public class JwtUsernameResolver {

    private static final Logger log = LoggerFactory.getLogger(JwtUsernameResolver.class);
    private static final String BEARER = "Bearer ";

    private final SecretKey key;

    public JwtUsernameResolver(@Value("${security.jwt.secret:}") String secret) {
        if (secret == null || secret.trim().length() < 32) {
            log.warn("JWT_SECRET is missing or shorter than 32 characters: authenticated seller endpoints will reject every request.");
            this.key = null;
        } else {
            this.key = Keys.hmacShaKeyFor(secret.trim().getBytes(StandardCharsets.UTF_8));
        }
    }

    /** Returns the username for a valid, unexpired token, or empty for a missing or invalid one. */
    public Optional<String> resolve(String authorizationHeader) {
        if (key == null || authorizationHeader == null || !authorizationHeader.startsWith(BEARER)) {
            return Optional.empty();
        }
        String token = authorizationHeader.substring(BEARER.length()).trim();
        try {
            Claims claims = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
            return Optional.ofNullable(claims.getSubject());
        } catch (JwtException | IllegalArgumentException e) {
            log.debug("Ignoring invalid JWT: {}", e.getMessage());
            return Optional.empty();
        }
    }
}
