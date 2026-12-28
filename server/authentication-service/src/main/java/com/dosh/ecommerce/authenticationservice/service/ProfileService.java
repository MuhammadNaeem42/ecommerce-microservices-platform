package com.dosh.ecommerce.authenticationservice.service;

import com.dosh.ecommerce.authenticationservice.dao.PasswordResetTokenRepository;
import com.dosh.ecommerce.authenticationservice.dao.UserAddressRepository;
import com.dosh.ecommerce.authenticationservice.dao.UserInfoRepository;
import com.dosh.ecommerce.authenticationservice.dto.AuthDtos.*;
import com.dosh.ecommerce.authenticationservice.entity.UserAddress;
import com.dosh.ecommerce.authenticationservice.entity.UserInfo;
import com.dosh.ecommerce.authenticationservice.exception.ApiException;
import com.dosh.ecommerce.authenticationservice.security.JwtService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** What signed-in customers change about their own account: name, password and saved addresses. */
@Service
public class ProfileService {

    private static final Logger log = LoggerFactory.getLogger(ProfileService.class);
    static final int MAX_ADDRESSES = 10;

    private final UserInfoRepository users;
    private final UserAddressRepository addresses;
    private final PasswordResetTokenRepository resetTokens;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public ProfileService(UserInfoRepository users, UserAddressRepository addresses,
                          PasswordResetTokenRepository resetTokens, PasswordEncoder passwordEncoder,
                          JwtService jwtService) {
        this.users = users;
        this.addresses = addresses;
        this.resetTokens = resetTokens;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    /** A new token comes back because the name is in it (reviews show "First L."). */
    @Transactional
    public AuthResponse updateProfile(String username, UpdateProfileRequest request) {
        UserInfo user = current(username);
        user.setFirstName(request.firstName().trim());
        user.setLastName(request.lastName().trim());
        return tokenFor(user);
    }

    @Transactional
    public AuthResponse changePassword(String username, ChangePasswordRequest request) {
        UserInfo user = current(username);
        if (!user.hasPassword()) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "You sign in with Google and have no password yet. Use the emailed link to choose one.");
        }
        if (!passwordEncoder.matches(request.currentPassword(), user.getPassword())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Check your current password.",
                    Map.of("currentPassword", "That isn't your current password."));
        }
        if (request.currentPassword().equals(request.newPassword())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Choose a different password.",
                    Map.of("newPassword", "This is your current password. Choose a new one."));
        }
        Instant now = Instant.now();
        user.setPassword(passwordEncoder.encode(request.newPassword()));
        user.setPasswordChangedAt(now);
        resetTokens.markAllUsed(user.getUserId(), now); // links asked for earlier no longer work
        log.info("Password changed for account {}", user.getUserId());
        return tokenFor(user);
    }

    // ---- saved addresses ----

    public List<AddressView> addresses(String username) {
        return addresses.findForUser(current(username).getUserId()).stream().map(AddressView::of).toList();
    }

    @Transactional
    public AddressView addAddress(String username, AddressRequest request) {
        UserInfo user = current(username);
        long count = addresses.countByUserId(user.getUserId());
        if (count >= MAX_ADDRESSES) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "You can save up to " + MAX_ADDRESSES + " addresses. Delete one you no longer use first.");
        }
        UserAddress address = new UserAddress(user.getUserId());
        apply(address, request);
        address.setDefaultAddress(request.isDefault() || count == 0);
        address = addresses.save(address);
        if (address.isDefaultAddress()) {
            addresses.clearOtherDefaults(user.getUserId(), address.getId());
        }
        return AddressView.of(address);
    }

    @Transactional
    public AddressView updateAddress(String username, Long id, AddressRequest request) {
        UserAddress address = owned(username, id);
        apply(address, request);
        // the default can be moved to another address, not switched off: checkout needs one to start with
        if (request.isDefault() && !address.isDefaultAddress()) {
            address.setDefaultAddress(true);
            addresses.saveAndFlush(address);
            addresses.clearOtherDefaults(address.getUserId(), address.getId());
        }
        return AddressView.of(address);
    }

    @Transactional
    public void deleteAddress(String username, Long id) {
        UserAddress address = owned(username, id);
        addresses.delete(address);
        addresses.flush();
        if (address.isDefaultAddress()) {
            addresses.findForUser(address.getUserId()).stream().findFirst()
                    .ifPresent(next -> next.setDefaultAddress(true));
        }
    }

    // ---- helpers ----

    private static void apply(UserAddress a, AddressRequest r) {
        a.setLabel(blankToNull(r.label()));
        a.setFirstName(r.firstName().trim());
        a.setLastName(r.lastName().trim());
        a.setPhoneNumber(r.phoneNumber().trim());
        a.setAddressLine1(r.addressLine1().trim());
        a.setAddressLine2(blankToNull(r.addressLine2()));
        a.setCity(r.city().trim());
        a.setStateCode(r.stateCode().trim().toUpperCase(Locale.ROOT));
        a.setZipCode(r.zipCode().trim());
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private UserAddress owned(String username, Long id) {
        // someone else's address is "not found", the same as one that doesn't exist
        return addresses.findByIdAndUserId(id, current(username).getUserId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Address not found."));
    }

    private UserInfo current(String username) {
        UserInfo user = users.findByUsername(username)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Account not found."));
        if (user.isDisabled()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "This account has been disabled. Contact the store for help.");
        }
        return user;
    }

    private AuthResponse tokenFor(UserInfo user) {
        JwtService.IssuedToken token = jwtService.issue(user);
        return new AuthResponse(token.token(), token.expiresAt(), UserView.of(user));
    }
}
