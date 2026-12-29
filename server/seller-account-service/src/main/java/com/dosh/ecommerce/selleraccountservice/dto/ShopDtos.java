package com.dosh.ecommerce.selleraccountservice.dto;

import com.dosh.ecommerce.selleraccountservice.entity.ShopStatus;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;

public final class ShopDtos {

    private ShopDtos() {
    }

    /** Letters (any language), digits, spaces and & ' . , - only, so a shop name reads as a name. */
    static final String NAME = "^[\\p{L}\\p{N}][\\p{L}\\p{N} &'.,-]*$";

    /** Applying to sell, or changing the shop's details. */
    public record ShopRequest(
            @NotBlank(message = "Give your shop a name") @Size(min = 2, max = 60, message = "Use 2 to 60 characters")
            @Pattern(regexp = NAME, message = "Use letters, numbers, spaces and & ' . , - only") String name,
            @Size(max = 1000, message = "Keep it under 1000 characters") String description,
            @NotBlank(message = "Enter an email for the store to reach you") @Email(message = "Enter a valid email")
            @Size(max = 254) String contactEmail) {

        public ShopRequest {
            name = name == null ? null : name.strip().replaceAll("\\s+", " ");
            description = description == null || description.isBlank() ? null : description.strip();
            contactEmail = contactEmail == null ? null : contactEmail.strip();
        }
    }

    public record DecisionRequest(@Size(max = 500, message = "Keep it under 500 characters") String reason) {
    }

    /** What anyone sees on a shop's page. */
    public record ShopProfile(Long id, String name, String slug, String description, Instant since) {
    }

    /** The seller's own view of their shop. */
    public record MyShop(Long id, String name, String slug, String description, String contactEmail, ShopStatus status,
                         String statusNote, Instant createdAt, Instant decidedAt) {
    }

    public record AdminShopRow(Long id, String name, String slug, String ownerUsername, String contactEmail,
                               ShopStatus status, Instant createdAt, Instant decidedAt) {
    }

    public record AdminShop(Long id, String name, String slug, String description, String ownerUsername,
                            Long ownerUserId, String contactEmail, ShopStatus status, String statusNote,
                            Instant createdAt, Instant updatedAt, Instant decidedAt, String decidedBy,
                            boolean catalogUpToDate) {
    }

    public record ShopCounts(long pending, long approved, long rejected, long suspended) {
    }

    public record PageResponse<T>(List<T> items, long total, int page, int size) {
    }

    /** For the other services: who runs a shop and where to email it. */
    public record ShopContact(Long id, String name, String slug, ShopStatus status, String ownerUsername,
                              String contactEmail) {
    }
}
