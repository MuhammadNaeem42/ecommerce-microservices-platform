package com.ujjaval.ecommerce.authenticationservice.security;

import com.ujjaval.ecommerce.authenticationservice.entity.UserInfo;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Optional;

/**
 * Issues and reads the HMAC-signed JWTs that every service accepts. Claims: sub = username, uid = user id,
 * roles = ["USER"] or ["ADMIN"]. The other services verify with the same JWT_SECRET.
 */
@Service
public class JwtService {

    public static final int MIN_SECRET_LENGTH = 32;

    private final SecretKey key;
    private final Duration lifetime;

    public JwtService(@Value("${security.jwt.secret:}") String secret,
                      @Value("${security.jwt.expiration-hours:24}") long expirationHours) {
        if (secret == null || secret.trim().length() < MIN_SECRET_LENGTH) {
            throw new IllegalStateException("JWT_SECRET must be set to a random string of at least "
                    + MIN_SECRET_LENGTH + " characters (the same value is used by the other services).");
        }
        this.key = Keys.hmacShaKeyFor(secret.trim().getBytes(StandardCharsets.UTF_8));
        this.lifetime = Duration.ofHours(expirationHours);
    }

    public record IssuedToken(String token, Instant expiresAt) {
    }

    public IssuedToken issue(UserInfo user) {
        Instant now = Instant.now();
        Instant expiresAt = now.plus(lifetime);
        String token = Jwts.builder()
                .subject(user.getUsername())
                .claim("uid", user.getUserId())
                .claim("roles", List.of(user.getRole().name()))
                .claim("name", displayName(user))
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiresAt))
                .signWith(key)
                .compact();
        return new IssuedToken(token, expiresAt);
    }

    /** "First L.": what other shoppers see next to a review, so never the username or email. */
    static String displayName(UserInfo user) {
        String first = user.getFirstName() == null ? "" : user.getFirstName().strip();
        String last = user.getLastName() == null ? "" : user.getLastName().strip();
        String name = (first + (last.isEmpty() ? "" : " " + last.substring(0, last.offsetByCodePoints(0, 1)) + "."))
                .strip();
        return name.isEmpty() ? "Customer" : name.length() > 60 ? name.substring(0, 60) : name;
    }

    /** Returns the username of a valid, unexpired token. */
    public Optional<String> usernameOf(String token) {
        try {
            Claims claims = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
            return Optional.ofNullable(claims.getSubject());
        } catch (JwtException | IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
