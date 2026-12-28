package com.dosh.ecommerce.authenticationservice.controller;

import com.dosh.ecommerce.authenticationservice.dto.AuthDtos.*;
import com.dosh.ecommerce.authenticationservice.service.AccountService;
import com.dosh.ecommerce.authenticationservice.service.PasswordResetService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/auth")
public class AuthController {

    private final AccountService accounts;
    private final PasswordResetService passwordReset;

    public AuthController(AccountService accounts, PasswordResetService passwordReset) {
        this.accounts = accounts;
        this.passwordReset = passwordReset;
    }

    /** Always the same answer, so the form cannot tell anyone which emails have accounts. */
    @PostMapping("/password/forgot")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public MessageResponse forgotPassword(@Valid @RequestBody ForgotPasswordRequest request) {
        passwordReset.requestReset(request.email());
        return new MessageResponse("If an account uses that email, we've sent it a link to choose a new password.");
    }

    @PostMapping("/password/reset")
    public AuthResponse resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        return passwordReset.reset(request.token(), request.password());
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
