package com.dosh.ecommerce.authenticationservice.entity;

import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(name = "user_info")
public class UserInfo {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private int userId;

    private String firstName;

    private String lastName;

    @Column(unique = true, nullable = false)
    private String username;

    @Column(nullable = false)
    private String password;

    @Column(unique = true, nullable = false)
    private String email;

    /** Null only on rows created before roles existed; read through {@link #getRole()} as USER. */
    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private Role role;

    /** Stored as "disabled" so rows created before this column existed stay enabled. */
    private boolean disabled;

    /** True for accounts created through Google sign-in, which have no usable password. */
    private boolean googleAccount;

    private Instant createdAt;

    private Instant lastLoginAt;

    /** When the customer last chose a password (signup, change or reset); null for Google accounts that never did. */
    private Instant passwordChangedAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
        if (role == null) {
            role = Role.USER;
        }
    }

    public int getUserId() { return userId; }
    public String getFirstName() { return firstName; }
    public void setFirstName(String firstName) { this.firstName = firstName; }
    public String getLastName() { return lastName; }
    public void setLastName(String lastName) { this.lastName = lastName; }
    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }
    public String getPassword() { return password; }
    public void setPassword(String password) { this.password = password; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public Role getRole() { return role == null ? Role.USER : role; }
    public void setRole(Role role) { this.role = role; }
    public boolean isDisabled() { return disabled; }
    public void setDisabled(boolean disabled) { this.disabled = disabled; }
    public boolean isGoogleAccount() { return googleAccount; }
    public void setGoogleAccount(boolean googleAccount) { this.googleAccount = googleAccount; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getLastLoginAt() { return lastLoginAt; }
    public void setLastLoginAt(Instant lastLoginAt) { this.lastLoginAt = lastLoginAt; }
    public Instant getPasswordChangedAt() { return passwordChangedAt; }
    public void setPasswordChangedAt(Instant passwordChangedAt) { this.passwordChangedAt = passwordChangedAt; }

    /** False only for Google accounts that never chose a password: they don't know the random one. */
    public boolean hasPassword() { return !googleAccount || passwordChangedAt != null; }
}
