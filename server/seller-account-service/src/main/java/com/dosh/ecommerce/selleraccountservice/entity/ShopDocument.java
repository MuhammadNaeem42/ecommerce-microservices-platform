package com.dosh.ecommerce.selleraccountservice.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;

/**
 * A document a seller sent to verify their shop (an identity card, a business registration). The file itself is kept
 * in private storage, never served to the public: only the shop's owner and the store's admins can open it.
 */
@Entity
@Table(name = "seller_document", indexes = @Index(columnList = "shop_id"))
public class ShopDocument {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "shop_id")
    private Shop shop;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 30)
    private DocumentKind kind;

    /** The name of the file the seller sent (shown back, never used as a path). */
    @Column(nullable = false, length = 200)
    private String originalName;

    @Column(nullable = false, length = 100)
    private String contentType;

    private long sizeBytes;

    /** Where it is kept, relative to the documents folder: generated, never from the seller. */
    @Column(nullable = false, unique = true, length = 80)
    private String storedName;

    @Column(nullable = false, length = 64)
    private String sha256;

    @Column(nullable = false)
    private Instant uploadedAt;

    @Column(length = 100)
    private String uploadedBy;

    protected ShopDocument() {
    }

    public ShopDocument(Shop shop, DocumentKind kind, String originalName, String contentType, long sizeBytes,
                        String storedName, String sha256, String uploadedBy) {
        this.shop = shop;
        this.kind = kind;
        this.originalName = originalName;
        this.contentType = contentType;
        this.sizeBytes = sizeBytes;
        this.storedName = storedName;
        this.sha256 = sha256;
        this.uploadedBy = uploadedBy;
        this.uploadedAt = Instant.now();
    }

    public Long getId() { return id; }
    public Shop getShop() { return shop; }
    public DocumentKind getKind() { return kind; }
    public String getOriginalName() { return originalName; }
    public String getContentType() { return contentType; }
    public long getSizeBytes() { return sizeBytes; }
    public String getStoredName() { return storedName; }
    public String getSha256() { return sha256; }
    public Instant getUploadedAt() { return uploadedAt; }
    public String getUploadedBy() { return uploadedBy; }
}
