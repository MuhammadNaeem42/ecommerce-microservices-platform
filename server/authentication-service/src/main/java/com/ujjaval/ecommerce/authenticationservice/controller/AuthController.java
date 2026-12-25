package com.ujjaval.ecommerce.authenticationservice.controller;

import com.ujjaval.ecommerce.authenticationservice.dto.AuthDtos.*;
import com.ujjaval.ecommerce.authenticationservice.service.AccountService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/auth")
public class AuthController {

    private final AccountService accounts;

    public AuthController(AccountService accounts) {
        this.accounts = accounts;
    }

    @GetMapping("/config")
    public AuthConfig config() {
        return accounts.publicConfig();
    }

    @PostMapping("/signup")
    @ResponseStatus(HttpStatus.CREATED)
    public AuthResponse signup(@Valid @RequestBody SignupRequest request) {
        return accounts.signup(request);
    }

    @PostMapping("/login")
    public AuthResponse login(@Valid @RequestBody LoginRequest request) {
        return accounts.login(request);
    }

    @PostMapping("/google")
    public AuthResponse google(@Valid @RequestBody GoogleLoginRequest request) {
        return accounts.loginWithGoogle(request);
    }

    @GetMapping("/me")
    public UserView me(Authentication authentication) {
        return accounts.currentUser(authentication.getName());
    }
}
