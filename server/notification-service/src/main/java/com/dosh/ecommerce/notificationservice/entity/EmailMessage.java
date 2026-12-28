package com.dosh.ecommerce.notificationservice.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;

/**
 * One email, rendered when it was asked for and kept until it is sent. The key makes asking twice harmless (the
 * other services retry), and sensitive emails (password resets) lose their body once sent or expired.
 */
@Entity
@Table(name = "email_message", indexes = {
        @Index(name = "idx_email_due", columnList = "status, nextAttemptAt"),
        @Index(name = "idx_email_reference", columnList = "reference")
})
public class EmailMessage {

    public static final String REMOVED_BODY = "[Removed after sending: it contained a sign-in link.]";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 120)
    private String dedupeKey;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 30)
    private EmailKind kind;

    @Column(nullable = false, length = 254)
    private String recipient;

    @Column(nullable = false, length = 300)
    private String subject;

    // Large enough for any order email (MEDIUMTEXT on MySQL; a plain @Lob there would be 255-byte TINYTEXT).
    @Lob
    @Column(nullable = false, length = 1_000_000)
    private String textBody;

    @Lob
    @Column(nullable = false, length = 1_000_000)
    private String htmlBody;

    /** What the email is about, e.g. "order-12", for finding it again. */
    @Column(length = 60)
    private String reference;

    @Column(name = "is_sensitive", nullable = false) // SENSITIVE is a reserved word in MySQL
    private boolean sensitive;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 10)
    private EmailStatus status = EmailStatus.PENDING;

    private int attempts;

    private Instant nextAttemptAt;

    /** Not sent after this (a reset link that has run out is no use). */
    private Instant expiresAt;

    @Column(length = 500)
    private String lastError;

    private Instant createdAt;
    private Instant sentAt;

    protected EmailMessage() {
    }

    public EmailMessage(String dedupeKey, EmailKind kind, String recipient, RenderedEmail email, String reference,
                        boolean sensitive, Instant expiresAt) {
        this.dedupeKey = dedupeKey;
        this.kind = kind;
        this.recipient = recipient;
        this.subject = email.subject();
        this.textBody = email.text();
        this.htmlBody = email.html();
        this.reference = reference;
        this.sensitive = sensitive;
        this.expiresAt = expiresAt;
        this.createdAt = Instant.now();
        this.nextAttemptAt = this.createdAt;
    }

    public void markSent() {
        status = EmailStatus.SENT;
        sentAt = Instant.now();
        lastError = null;
        scrubIfSensitive();
    }

    public void markExpired() {
        status = EmailStatus.EXPIRED;
        scrubIfSensitive();
    }

    /** Records a failed try: tried again at retryAt, or given up when retryAt is null. */
    public void markAttemptFailed(String error, Instant retryAt) {
        attempts++;
        lastError = error == null ? "Unknown error" : error.length() > 500 ? error.substring(0, 500) : error;
        if (retryAt == null) {
            status = EmailStatus.FAILED;
            scrubIfSensitive();
        } else {
            nextAttemptAt = retryAt;
        }
    }

    /** Sends a failed email again, from the first try. */
    public void retry() {
        status = EmailStatus.PENDING;
        attempts = 0;
        nextAttemptAt = Instant.now();
    }

    private void scrubIfSensitive() {
        if (sensitive) {
            textBody = REMOVED_BODY;
            htmlBody = "<p>" + REMOVED_BODY + "</p>";
        }
    }

    public Long getId() { return id; }
    public String getDedupeKey() { return dedupeKey; }
    public EmailKind getKind() { return kind; }
    public String getRecipient() { return recipient; }
    public String getSubject() { return subject; }
    public String getTextBody() { return textBody; }
    public String getHtmlBody() { return htmlBody; }
    public String getReference() { return reference; }
    public boolean isSensitive() { return sensitive; }
    public EmailStatus getStatus() { return status; }
    public int getAttempts() { return attempts; }
    public Instant getNextAttemptAt() { return nextAttemptAt; }
    public Instant getExpiresAt() { return expiresAt; }
    public String getLastError() { return lastError; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getSentAt() { return sentAt; }
}
