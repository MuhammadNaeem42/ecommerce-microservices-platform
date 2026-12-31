package com.dosh.ecommerce.selleraccountservice.dto;

import com.dosh.ecommerce.selleraccountservice.entity.DocumentKind;
import com.dosh.ecommerce.selleraccountservice.entity.ShopStatus;
import com.dosh.ecommerce.selleraccountservice.entity.VerificationStatus;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.time.LocalDate;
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

    /** An uploaded image (/images/...) or an http(s) address. */
    static final String IMAGE_URL = "^(/images/[A-Za-z0-9._-]{1,120}|https?://[^\\s\"'<>]{1,480})$";

    /** The shop page's logo, banner and policies. Leave one out (or blank) to remove it. */
    public record ProfileRequest(
            @Pattern(regexp = IMAGE_URL, message = "Upload an image") String logoUrl,
            @Pattern(regexp = IMAGE_URL, message = "Upload an image") String bannerUrl,
            @Size(max = 2000, message = "Keep it under 2000 characters") String shippingPolicy,
            @Size(max = 2000, message = "Keep it under 2000 characters") String returnPolicy) {

        public ProfileRequest {
            logoUrl = blankToNull(logoUrl);
            bannerUrl = blankToNull(bannerUrl);
            shippingPolicy = blankToNull(shippingPolicy);
            returnPolicy = blankToNull(returnPolicy);
        }
    }

    /** backOn: the day the shop opens again by itself (optional). message: shown to shoppers. */
    public record HolidayRequest(LocalDate backOn,
                                 @Size(max = 300, message = "Keep it under 300 characters") String message) {

        public HolidayRequest {
            message = blankToNull(message);
        }
    }

    public record DocumentView(Long id, DocumentKind kind, String name, String contentType, long size, Instant uploadedAt) {
    }

    /** The shop's identity check, with the documents sent. note: why they were refused. */
    public record VerificationView(VerificationStatus status, String note, Instant decidedAt, List<DocumentView> documents) {
    }

    static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }

    /** What anyone sees on a shop's page. */
    public record ShopProfile(Long id, String name, String slug, String description, Instant since, String logoUrl,
                              String bannerUrl, String shippingPolicy, String returnPolicy, boolean verified,
                              boolean onHoliday, LocalDate holidayBackOn, String holidayMessage) {
    }

    /** The seller's own view of their shop. */
    public record MyShop(Long id, String name, String slug, String description, String contactEmail, ShopStatus status,
                         String statusNote, Instant createdAt, Instant decidedAt, String logoUrl, String bannerUrl,
                         String shippingPolicy, String returnPolicy, boolean onHoliday, LocalDate holidayBackOn,
                         String holidayMessage, VerificationView verification) {
    }

    public record AdminShopRow(Long id, String name, String slug, String ownerUsername, String contactEmail,
                               ShopStatus status, Instant createdAt, Instant decidedAt, VerificationStatus verification) {
    }

    public record AdminShop(Long id, String name, String slug, String description, String ownerUsername,
                            Long ownerUserId, String contactEmail, ShopStatus status, String statusNote,
                            Instant createdAt, Instant updatedAt, Instant decidedAt, String decidedBy,
                            boolean catalogUpToDate, String logoUrl, String bannerUrl, String shippingPolicy,
                            String returnPolicy, boolean onHoliday, LocalDate holidayBackOn, String holidayMessage,
                            VerificationView verification, String verificationDecidedBy) {
    }

    public record ShopCounts(long pending, long approved, long rejected, long suspended) {
    }

    public record PageResponse<T>(List<T> items, long total, int page, int size) {
    }

    /** For the other services: who runs a shop and where to email it. */
    public record ShopContact(Long id, String name, String slug, ShopStatus status, String ownerUsername,
                              String contactEmail, boolean verified) {
    }
}
