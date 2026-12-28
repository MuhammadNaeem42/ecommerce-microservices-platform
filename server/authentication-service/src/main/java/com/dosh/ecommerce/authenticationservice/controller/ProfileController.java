package com.dosh.ecommerce.authenticationservice.controller;

import com.dosh.ecommerce.authenticationservice.dto.AuthDtos.*;
import com.dosh.ecommerce.authenticationservice.service.ProfileService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** The signed-in customer's own account. */
@RestController
@RequestMapping("/auth/me")
public class ProfileController {

    private final ProfileService profile;

    public ProfileController(ProfileService profile) {
        this.profile = profile;
    }

    @PatchMapping
    public AuthResponse update(Authentication auth, @Valid @RequestBody UpdateProfileRequest request) {
        return profile.updateProfile(auth.getName(), request);
    }

    @PostMapping("/password")
    public AuthResponse changePassword(Authentication auth, @Valid @RequestBody ChangePasswordRequest request) {
        return profile.changePassword(auth.getName(), request);
    }

    @GetMapping("/addresses")
    public List<AddressView> addresses(Authentication auth) {
        return profile.addresses(auth.getName());
    }

    @PostMapping("/addresses")
    @ResponseStatus(HttpStatus.CREATED)
    public AddressView add(Authentication auth, @Valid @RequestBody AddressRequest request) {
        return profile.addAddress(auth.getName(), request);
    }

    @PutMapping("/addresses/{id}")
    public AddressView update(Authentication auth, @PathVariable Long id, @Valid @RequestBody AddressRequest request) {
        return profile.updateAddress(auth.getName(), id, request);
    }

    @DeleteMapping("/addresses/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(Authentication auth, @PathVariable Long id) {
        profile.deleteAddress(auth.getName(), id);
    }
}
