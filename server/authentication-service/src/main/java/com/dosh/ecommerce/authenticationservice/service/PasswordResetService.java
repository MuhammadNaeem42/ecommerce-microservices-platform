package com.dosh.ecommerce.authenticationservice.service;

import com.dosh.ecommerce.authenticationservice.client.NotificationClient;
import com.dosh.ecommerce.authenticationservice.dao.PasswordResetTokenRepository;
import com.dosh.ecommerce.authenticationservice.dao.UserInfoRepository;
import com.dosh.ecommerce.authenticationservice.dto.AuthDtos.AuthResponse;
import com.dosh.ecommerce.authenticationservice.dto.AuthDtos.UserView;
import com.dosh.ecommerce.authenticationservice.entity.PasswordResetToken;
import com.dosh.ecommerce.authenticationservice.entity.UserInfo;
import com.dosh.ecommerce.authenticationservice.exception.ApiException;
import com.dosh.ecommerce.authenticationservice.security.JwtService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.concurrent.Executor;

/**
 * "Forgot password": emails a link that works once, for a short time. Asking always gets the same answer and
 * takes the same time whether or not the account exists, so the form cannot be used to find accounts.
 */
@Service
public class PasswordResetService {

    private static final Logger log = LoggerFactory.getLogger(PasswordResetService.class);
    /** At most one new link per account per minute; the email already sent stays valid. */
    static final Duration RESEND_GAP = Duration.ofMinutes(1);

    private final UserInfoRepository users;
    private final PasswordResetTokenRepository tokens;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final NotificationClient notifications;
    private final Executor executor;
    private final Duration ttl;
    private final SecureRandom random = new SecureRandom();

    public PasswordResetService(UserInfoRepository users, PasswordResetTokenRepository tokens,
                                PasswordEncoder passwordEncoder, JwtService jwtService,
                                NotificationClient notifications,
                                @Qualifier("passwordResetExecutor") Executor executor,
                                @Value("${password-reset.ttl-minutes:30}") long ttlMinutes) {
        this.users = users;
        this.tokens = tokens;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.notifications = notifications;
        this.executor = executor;
        this.ttl = Duration.ofMinutes(ttlMinutes);
    }

    /** Emails a reset link if an enabled account uses this address. The work happens in the background. */
    public void requestReset(String email) {
        String normalized = email.trim().toLowerCase(Locale.ROOT);
        executor.execute(() -> {
            try {
                issue(normalized);
            } catch (RuntimeException e) {
                log.warn("Could not create a password reset link: {}", e.getMessage());
            }
        });
    }

    void issue(String email) {
        UserInfo user = users.findByEmail(email).orElse(null);
        if (user == null || user.isDisabled()) {
            return;
        }
        Instant now = Instant.now();
        if (tokens.existsByUserIdAndCreatedAtAfter(user.getUserId(), now.minus(RESEND_GAP))) {
            return;
        }
        tokens.deleteExpiredBefore(now.minus(Duration.ofDays(1)));
        String secret = randomSecret();
        PasswordResetToken token = tokens.save(new PasswordResetToken(user.getUserId(), sha256(secret), now, now.plus(ttl)));
        if (!notifications.sendPasswordReset("password-reset-" + token.getId(), user.getEmail(), user.getFirstName(),
                secret, token.getExpiresAt())) {
            log.warn("The password reset email for account {} was not handed over; they can ask again.", user.getUserId());
        }
    }

    /** Sets a new password from a reset link and signs the customer in. */
    @Transactional
    public AuthResponse reset(String secret, String newPassword) {
        Instant now = Instant.now();
        PasswordResetToken token = tokens.findByTokenHash(sha256(secret.trim()))
                .filter(t -> t.getUsedAt() == null && t.getExpiresAt().isAfter(now))
                .orElseThrow(PasswordResetService::linkNotValid);
        if (tokens.markUsed(token.getId(), now) == 0) {
            throw linkNotValid();
        }
        UserInfo user = users.findById(token.getUserId()).orElseThrow(PasswordResetService::linkNotValid);
        if (user.isDisabled()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "This account has been disabled. Contact the store for help.");
        }
        user.setPassword(passwordEncoder.encode(newPassword));
        user.setPasswordChangedAt(now);
        user.setLastLoginAt(now);
        tokens.markAllUsed(user.getUserId(), now);
        users.save(user);
        log.info("Password reset for account {}", user.getUserId());
        JwtService.IssuedToken issued = jwtService.issue(user);
        return new AuthResponse(issued.token(), issued.expiresAt(), UserView.of(user));
    }

    private static ApiException linkNotValid() {
        return new ApiException(HttpStatus.BAD_REQUEST,
                "This link has expired or was already used. Ask for a new one.");
    }

    private String randomSecret() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
