package com.dosh.ecommerce.authenticationservice.dto;

import com.dosh.ecommerce.authenticationservice.entity.Role;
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

    public record UserView(int id, String username, String email, String firstName, String lastName,
                           Role role, boolean disabled, boolean googleAccount,
                           Instant createdAt, Instant lastLoginAt) {

        public static UserView of(UserInfo u) {
            return new UserView(u.getUserId(), u.getUsername(), u.getEmail(), u.getFirstName(), u.getLastName(),
                    u.getRole(), u.isDisabled(), u.isGoogleAccount(), u.getCreatedAt(), u.getLastLoginAt());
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
