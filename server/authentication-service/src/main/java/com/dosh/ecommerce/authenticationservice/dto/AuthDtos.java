package com.dosh.ecommerce.authenticationservice.dto;

import com.dosh.ecommerce.authenticationservice.entity.Role;
import com.dosh.ecommerce.authenticationservice.entity.UserAddress;
import com.dosh.ecommerce.authenticationservice.entity.UserInfo;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;

public final class AuthDtos {

    private AuthDtos() {
    }

    public record SignupRequest(
            @NotBlank(message = "Username is required")
            @Pattern(regexp = "^[A-Za-z0-9._-]{3,50}$",
                    message = "Username must be 3-50 characters: letters, digits, '.', '_' or '-'")
            String username,
            @NotBlank(message = "Email is required") @Email(message = "Enter a valid email address")
            @Size(max = 254) String email,
            @NotBlank(message = "Password is required")
            @Size(min = 8, max = 128, message = "Password must be 8 to 128 characters") String password,
            @NotBlank(message = "First name is required") @Size(max = 60) String firstName,
            @NotBlank(message = "Last name is required") @Size(max = 60) String lastName) {
    }

    /** "login" accepts a username or an email address. */
    public record LoginRequest(
            @NotBlank(message = "Username or email is required") String login,
            @NotBlank(message = "Password is required") String password) {
    }

    public record ForgotPasswordRequest(
            @NotBlank(message = "Email is required") @Email(message = "Enter a valid email address")
            @Size(max = 254) String email) {

        public ForgotPasswordRequest {
            email = email == null ? null : email.trim(); // pasted addresses often carry spaces
        }
    }

    public record ResetPasswordRequest(
            @NotBlank(message = "The reset link is incomplete") @Size(max = 200) String token,
            @NotBlank(message = "Password is required")
            @Size(min = 8, max = 128, message = "Password must be 8 to 128 characters") String password) {
    }

    public record MessageResponse(String message) {
    }

    public record GoogleLoginRequest(@NotBlank(message = "Google credential is missing") String credential) {
    }

    /** hasPassword: false for Google accounts that never chose a password (they set one with a reset link). */
    public record UserView(int id, String username, String email, String firstName, String lastName,
                           Role role, boolean disabled, boolean googleAccount, boolean hasPassword,
                           Instant createdAt, Instant lastLoginAt, Instant passwordChangedAt) {

        public static UserView of(UserInfo u) {
            return new UserView(u.getUserId(), u.getUsername(), u.getEmail(), u.getFirstName(), u.getLastName(),
                    u.getRole(), u.isDisabled(), u.isGoogleAccount(), u.hasPassword(), u.getCreatedAt(),
                    u.getLastLoginAt(), u.getPasswordChangedAt());
        }
    }

    public record UpdateProfileRequest(
            @NotBlank(message = "First name is required") @Size(max = 60, message = "At most 60 characters") String firstName,
            @NotBlank(message = "Last name is required") @Size(max = 60, message = "At most 60 characters") String lastName) {
    }

    public record ChangePasswordRequest(
            @NotBlank(message = "Enter your current password") @Size(max = 128) String currentPassword,
            @NotBlank(message = "Enter a new password")
            @Size(min = 8, max = 128, message = "Password must be 8 to 128 characters") String newPassword) {
    }

    /** A delivery address in the customer's address book; the same rules as the checkout form. */
    public record AddressRequest(
            @Size(max = 40, message = "At most 40 characters") String label,
            @NotBlank(message = "First name is required") @Size(max = 60) String firstName,
            @NotBlank(message = "Last name is required") @Size(max = 60) String lastName,
            @NotBlank(message = "Phone is required") @Pattern(regexp = "^\\(?\\d{3}\\)?[-. ]?\\d{3}[-. ]?\\d{4}$",
                    message = "Enter a 10-digit phone number") String phoneNumber,
            @NotBlank(message = "Address is required") @Size(max = 200) String addressLine1,
            @Size(max = 200) String addressLine2,
            @NotBlank(message = "City is required") @Size(max = 100) String city,
            @NotBlank(message = "State is required") @Pattern(regexp = "^[A-Z]{2}$", message = "Use the 2-letter state code")
            String stateCode,
            @NotBlank(message = "ZIP code is required") @Pattern(regexp = "^\\d{5}(-\\d{4})?$", message = "Enter a valid ZIP code")
            String zipCode,
            boolean isDefault) {

        public AddressRequest {
            // checked after tidying, so " tx " and "73301 " are accepted like at checkout
            stateCode = stateCode == null ? null : stateCode.trim().toUpperCase(java.util.Locale.ROOT);
            zipCode = zipCode == null ? null : zipCode.trim();
            phoneNumber = phoneNumber == null ? null : phoneNumber.trim();
        }
    }

    public record AddressView(Long id, String label, String firstName, String lastName, String phoneNumber,
                              String addressLine1, String addressLine2, String city, String stateCode, String zipCode,
                              boolean isDefault) {

        public static AddressView of(UserAddress a) {
            return new AddressView(a.getId(), a.getLabel(), a.getFirstName(), a.getLastName(), a.getPhoneNumber(),
                    a.getAddressLine1(), a.getAddressLine2(), a.getCity(), a.getStateCode(), a.getZipCode(),
                    a.isDefaultAddress());
        }
    }

    public record AuthResponse(String token, Instant expiresAt, UserView user) {
    }

    /** Public settings the browser needs before sign-in. */
    public record AuthConfig(String googleClientId) {
    }

    public record UpdateUserRequest(Role role, Boolean disabled) {
    }

    public record PageResponse<T>(List<T> items, long total, int page, int size) {
    }

    public record UserStats(long total, long admins, long disabled, long newLast30Days) {
    }
}
