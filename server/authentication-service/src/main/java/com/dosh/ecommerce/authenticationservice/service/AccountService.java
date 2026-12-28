package com.dosh.ecommerce.authenticationservice.service;

import com.dosh.ecommerce.authenticationservice.dao.UserInfoRepository;
import com.dosh.ecommerce.authenticationservice.dto.AuthDtos.*;
import com.dosh.ecommerce.authenticationservice.entity.Role;
import com.dosh.ecommerce.authenticationservice.entity.UserInfo;
import com.dosh.ecommerce.authenticationservice.exception.ApiException;
import com.dosh.ecommerce.authenticationservice.google.GoogleProfile;
import com.dosh.ecommerce.authenticationservice.google.GoogleTokenVerifier;
import com.dosh.ecommerce.authenticationservice.security.JwtService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class AccountService {

    private static final Logger log = LoggerFactory.getLogger(AccountService.class);
    private static final int MAX_PAGE_SIZE = 100;

    private final UserInfoRepository users;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final GoogleTokenVerifier googleTokenVerifier;
    private final Set<String> adminEmails;
    private final SecureRandom random = new SecureRandom();

    public AccountService(UserInfoRepository users, PasswordEncoder passwordEncoder, JwtService jwtService,
                          GoogleTokenVerifier googleTokenVerifier,
                          @Value("${security.admin-emails:}") String adminEmails) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.googleTokenVerifier = googleTokenVerifier;
        this.adminEmails = Arrays.stream(adminEmails.split(","))
                .map(e -> e.trim().toLowerCase(Locale.ROOT))
                .filter(e -> !e.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
        if (this.adminEmails.isEmpty()) {
            log.warn("ADMIN_EMAILS is not set: nobody can open the admin panel until an account is listed there.");
        }
    }

    /** Fills in roles for rows created before roles existed and promotes the accounts listed in ADMIN_EMAILS. */
    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void applyAdminBootstrap() {
        int updated = users.assignDefaultRole(Role.USER);
        if (updated > 0) {
            log.info("Assigned the USER role to {} existing account(s).", updated);
        }
        if (!adminEmails.isEmpty()) {
            users.findByEmailIn(adminEmails).forEach(this::promoteIfListed);
        }
    }

    @Transactional
    public AuthResponse signup(SignupRequest request) {
        String username = request.username().trim();
        String email = normalizeEmail(request.email());
        if (users.existsByUsername(username)) {
            throw new ApiException(HttpStatus.CONFLICT, "That username is already taken.");
        }
        if (users.existsByEmail(email)) {
            throw new ApiException(HttpStatus.CONFLICT, "An account with that email already exists.");
        }
        UserInfo user = new UserInfo();
        user.setUsername(username);
        user.setEmail(email);
        user.setFirstName(request.firstName().trim());
        user.setLastName(request.lastName().trim());
        user.setPassword(passwordEncoder.encode(request.password()));
        user.setPasswordChangedAt(Instant.now());
        user.setRole(Role.USER);
        promoteIfListed(user);
        user.setLastLoginAt(Instant.now());
        return tokenFor(users.save(user));
    }

    @Transactional
    public AuthResponse login(LoginRequest request) {
        String login = request.login().trim();
        UserInfo user = (login.contains("@") ? users.findByEmail(normalizeEmail(login)) : users.findByUsername(login))
                .orElse(null);
        // Same message for unknown accounts and wrong passwords, so the form cannot be used to find accounts.
        if (user == null || !passwordEncoder.matches(request.password(), user.getPassword())) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Incorrect username/email or password.");
        }
        ensureEnabled(user);
        if (passwordEncoder.upgradeEncoding(user.getPassword())) {
            user.setPassword(passwordEncoder.encode(request.password()));
        }
        promoteIfListed(user);
        user.setLastLoginAt(Instant.now());
        return tokenFor(user);
    }

    @Transactional
    public AuthResponse loginWithGoogle(GoogleLoginRequest request) {
        if (!googleTokenVerifier.isConfigured()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "Google sign-in is not configured on the server.");
        }
        GoogleProfile profile = googleTokenVerifier.verify(request.credential())
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Google sign-in failed. Please try again."));

        String email = normalizeEmail(profile.email());
        UserInfo user = users.findByEmail(email).orElseGet(() -> {
            UserInfo created = new UserInfo();
            created.setUsername(uniqueUsernameFor(email));
            created.setEmail(email);
            created.setFirstName(profile.givenName() != null ? profile.givenName() : email.substring(0, email.indexOf('@')));
            created.setLastName(profile.familyName() != null ? profile.familyName() : "");
            // Google accounts sign in through Google; this random password is never shown or used.
            created.setPassword(passwordEncoder.encode(randomSecret()));
            created.setGoogleAccount(true);
            created.setRole(Role.USER);
            return created;
        });
        ensureEnabled(user);
        promoteIfListed(user);
        user.setLastLoginAt(Instant.now());
        return tokenFor(users.save(user));
    }

    public UserView currentUser(String username) {
        return UserView.of(users.findByUsername(username)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Account not found.")));
    }

    public AuthConfig publicConfig() {
        return new AuthConfig(googleTokenVerifier.clientId());
    }

    // ---- administration ----

    public PageResponse<UserView> search(String q, Role role, Boolean disabled, int page, int size) {
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        Page<UserInfo> result = users.search(q == null ? "" : q.trim().toLowerCase(Locale.ROOT), role, disabled,
                PageRequest.of(Math.max(page, 0), safeSize, Sort.by(Sort.Direction.DESC, "userId")));
        return new PageResponse<>(result.map(UserView::of).getContent(), result.getTotalElements(),
                result.getNumber(), result.getSize());
    }

    @Transactional
    public UserView update(int id, UpdateUserRequest request, String actingUsername) {
        UserInfo user = users.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "User not found."));
        boolean self = user.getUsername().equals(actingUsername);
        if (request.role() != null && request.role() != user.getRole()) {
            if (self && request.role() != Role.ADMIN) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "You cannot remove your own admin rights.");
            }
            if (request.role() != Role.ADMIN && adminEmails.contains(user.getEmail())) {
                throw new ApiException(HttpStatus.BAD_REQUEST,
                        "This account is listed in ADMIN_EMAILS; remove it there to take away admin rights.");
            }
            user.setRole(request.role());
        }
        if (request.disabled() != null && request.disabled() != user.isDisabled()) {
            if (self && request.disabled()) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "You cannot disable your own account.");
            }
            user.setDisabled(request.disabled());
        }
        return UserView.of(user);
    }

    public UserStats stats() {
        return new UserStats(users.count(), users.countByRole(Role.ADMIN), users.countByDisabledTrue(),
                users.countByCreatedAtAfter(Instant.now().minus(Duration.ofDays(30))));
    }

    // ---- helpers ----

    private AuthResponse tokenFor(UserInfo user) {
        JwtService.IssuedToken token = jwtService.issue(user);
        return new AuthResponse(token.token(), token.expiresAt(), UserView.of(user));
    }

    private void ensureEnabled(UserInfo user) {
        if (user.isDisabled()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "This account has been disabled. Contact the store for help.");
        }
    }

    private void promoteIfListed(UserInfo user) {
        if (user.getRole() != Role.ADMIN && adminEmails.contains(user.getEmail())) {
            user.setRole(Role.ADMIN);
            log.info("Granted admin rights to {} (listed in ADMIN_EMAILS).", user.getUsername());
        }
    }

    private String uniqueUsernameFor(String email) {
        String base = email.substring(0, email.indexOf('@')).replaceAll("[^A-Za-z0-9._-]", "");
        if (base.length() < 3) {
            base = (base + "user").substring(0, Math.max(3, base.length()));
        }
        base = base.length() > 40 ? base.substring(0, 40) : base;
        String candidate = base;
        int suffix = 1;
        while (users.existsByUsername(candidate)) {
            candidate = base + suffix++;
        }
        return candidate;
    }

    private String randomSecret() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
