package com.ujjaval.ecommerce.authenticationservice.controller;

import com.ujjaval.ecommerce.authenticationservice.entity.UserInfo;
import com.ujjaval.ecommerce.authenticationservice.google.GoogleProfile;
import com.ujjaval.ecommerce.authenticationservice.google.GoogleTokenVerifier;
import com.ujjaval.ecommerce.authenticationservice.model.AccountCreationRequest;
import com.ujjaval.ecommerce.authenticationservice.model.AccountCreationResponse;
import com.ujjaval.ecommerce.authenticationservice.model.AuthenticationResponse;
import com.ujjaval.ecommerce.authenticationservice.model.GoogleAuthRequest;
import com.ujjaval.ecommerce.authenticationservice.service.AuthDataService;
import com.ujjaval.ecommerce.authenticationservice.service.CustomUserDetailsService;
import com.ujjaval.ecommerce.authenticationservice.util.JwtUtil;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Locale;
import java.util.regex.Pattern;

@RestController
@CrossOrigin(origins = "*", allowedHeaders = "*")
public class AuthController {

    private static final Pattern EMAIL = Pattern.compile("^[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}$", Pattern.CASE_INSENSITIVE);
    private static final Pattern USERNAME = Pattern.compile("^[A-Za-z0-9._@-]{3,50}$");
    private static final int MIN_PASSWORD_LENGTH = 8;

    private final SecureRandom random = new SecureRandom();

    @Autowired
    private AuthenticationManager authenticationManager;

    @Autowired
    private JwtUtil jwtTokenUtil;

    @Autowired
    private CustomUserDetailsService customUserDetailsService;

    @Autowired
    private AuthDataService authDataService;

    @Autowired
    private GoogleTokenVerifier googleTokenVerifier;

    @GetMapping("/test")
    public ResponseEntity<?> test() {
        return ResponseEntity.ok("success");
    }

    @PostMapping("/signup")
    public ResponseEntity<AccountCreationResponse> createAccount(@RequestBody AccountCreationRequest request) {
        String error = validate(request);
        if (error != null) {
            return ResponseEntity.ok(new AccountCreationResponse("failure", error));
        }

        String email = request.getEmail().trim().toLowerCase(Locale.ROOT);

        if (authDataService.findByUsername(request.getUsername()) != null) {
            return ResponseEntity.ok(new AccountCreationResponse("failure", "Username already exist"));
        }

        if (authDataService.findByEmail(email) != null) {
            return ResponseEntity.ok(new AccountCreationResponse("failure", "Email already exist"));
        }

        UserInfo userInfo = new UserInfo();
        userInfo.setEmail(email);
        userInfo.setFirstName(request.getFirstname().trim());
        userInfo.setLastName(request.getLastname().trim());
        userInfo.setPassword(request.getPassword());
        userInfo.setUsername(request.getUsername());

        authDataService.createUserProfile(userInfo);
        return ResponseEntity.ok(new AccountCreationResponse("success", null));
    }

    /** Username and password arrive as HTTP Basic credentials; a JWT is returned on success. */
    @PostMapping("/authenticate")
    public ResponseEntity<AuthenticationResponse> createAuthenticationToken(
            @RequestHeader(value = "Authorization", required = false) String headerData) {

        String[] credentials = decodeBasicCredentials(headerData);
        if (credentials == null) {
            return ResponseEntity.ok(new AuthenticationResponse(null, "Username and password are required.", null));
        }
        String username = credentials[0];
        String password = credentials[1];

        if (authDataService.findByUsername(username) == null) {
            return ResponseEntity.ok(new AuthenticationResponse(null, "Username does not exist.", null));
        }

        try {
            authenticationManager.authenticate(new UsernamePasswordAuthenticationToken(username, password));
        } catch (BadCredentialsException e) {
            return ResponseEntity.ok(new AuthenticationResponse(null, "Incorrect username or password.", null));
        } catch (AuthenticationException e) {
            return ResponseEntity.ok(new AuthenticationResponse(null, "Unable to sign in.", null));
        }

        return ResponseEntity.ok(issueToken(username));
    }

    /**
     * Signs in with a Google Identity Services credential. The ID token is verified on the server; a local
     * account is created on first use (or linked by email) and our own JWT is returned, exactly like
     * /authenticate.
     */
    @PostMapping("/signin-using-google-auth")
    public ResponseEntity<AuthenticationResponse> signInWithGoogle(@RequestBody GoogleAuthRequest request) {
        if (!googleTokenVerifier.isConfigured()) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(new AuthenticationResponse(null, "Google sign-in is not configured on the server.", null));
        }

        GoogleProfile profile = googleTokenVerifier.verify(request.getCredential()).orElse(null);
        if (profile == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(new AuthenticationResponse(null, "Google sign-in failed. Please try again.", null));
        }

        String email = profile.getEmail().trim().toLowerCase(Locale.ROOT);
        UserInfo user = authDataService.findByEmail(email);
        if (user == null) {
            UserInfo newUser = new UserInfo();
            newUser.setUsername(uniqueUsernameFor(email));
            newUser.setEmail(email);
            newUser.setFirstName(profile.getGivenName() != null ? profile.getGivenName() : email.split("@")[0]);
            newUser.setLastName(profile.getFamilyName() != null ? profile.getFamilyName() : "");
            // Google accounts sign in through Google only; this random password is never shown to anyone.
            newUser.setPassword(randomPassword());
            authDataService.createUserProfile(newUser);
            user = authDataService.findByEmail(email);
        }

        return ResponseEntity.ok(issueToken(user.getUsername()));
    }

    private AuthenticationResponse issueToken(String username) {
        UserDetails userDetails = customUserDetailsService.loadUserByUsername(username);
        String jwt = jwtTokenUtil.generateToken(userDetails);
        UserInfo userInfo = authDataService.findByUsername(username);
        return new AuthenticationResponse(jwt, null, userInfo.getFirstName());
    }

    private static String[] decodeBasicCredentials(String header) {
        if (header == null || !header.regionMatches(true, 0, "Basic ", 0, 6)) {
            return null;
        }
        String decoded;
        try {
            decoded = new String(Base64.getDecoder().decode(header.substring(6).trim()), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return null;
        }
        // Split on the first colon only: passwords may contain ':'.
        int colon = decoded.indexOf(':');
        if (colon <= 0 || colon == decoded.length() - 1) {
            return null;
        }
        return new String[]{decoded.substring(0, colon), decoded.substring(colon + 1)};
    }

    private static String validate(AccountCreationRequest r) {
        if (isBlank(r.getUsername()) || isBlank(r.getPassword()) || isBlank(r.getFirstname())
                || isBlank(r.getLastname()) || isBlank(r.getEmail())) {
            return "All fields are required";
        }
        if (!USERNAME.matcher(r.getUsername()).matches()) {
            return "Username must be 3-50 characters: letters, digits, '.', '_', '-' or '@'";
        }
        if (r.getPassword().length() < MIN_PASSWORD_LENGTH) {
            return "Password must be " + MIN_PASSWORD_LENGTH + " characters or more";
        }
        if (!EMAIL.matcher(r.getEmail().trim()).matches()) {
            return "Invalid email address";
        }
        return null;
    }

    private String uniqueUsernameFor(String email) {
        String base = email.length() > 50 ? email.substring(0, 50) : email;
        String candidate = base;
        int suffix = 1;
        while (authDataService.findByUsername(candidate) != null) {
            candidate = base + "-" + suffix++;
        }
        return candidate;
    }

    private String randomPassword() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }
}
