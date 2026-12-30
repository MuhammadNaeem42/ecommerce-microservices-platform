package com.dosh.ecommerce.notificationservice.service;

import com.dosh.ecommerce.notificationservice.dto.NotificationDtos.*;
import com.dosh.ecommerce.notificationservice.entity.*;
import com.dosh.ecommerce.notificationservice.exception.ApiException;
import com.dosh.ecommerce.notificationservice.mail.EmailTemplates;
import com.dosh.ecommerce.notificationservice.mail.MailTransport;
import com.dosh.ecommerce.notificationservice.repository.EmailMessageRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;

/**
 * Keeps every email until the mail server has it. Asking twice with the same key gives back the first email, so
 * callers can retry freely. A failed send is tried again later (1 minute, then longer gaps, about 4 hours in all).
 */
@Service
public class EmailOutbox {

    private static final Logger log = LoggerFactory.getLogger(EmailOutbox.class);
    static final List<Duration> RETRY_GAPS = List.of(Duration.ofMinutes(1), Duration.ofMinutes(2), Duration.ofMinutes(5),
            Duration.ofMinutes(10), Duration.ofMinutes(30), Duration.ofHours(1), Duration.ofHours(2));
    private static final int MAX_PAGE_SIZE = 100;

    private final EmailMessageRepository emails;
    private final EmailTemplates templates;
    private final MailTransport transport;
    private final TransactionTemplate tx;

    public EmailOutbox(EmailMessageRepository emails, EmailTemplates templates, MailTransport transport,
                       TransactionTemplate tx) {
        this.emails = emails;
        this.templates = templates;
        this.transport = transport;
        this.tx = tx;
    }

    public EmailQueued queueOrderEmail(OrderEmailRequest r) {
        EmailKind kind = switch (r.event()) {
            case PLACED -> EmailKind.ORDER_PLACED;
            case SHIPPED -> EmailKind.ORDER_SHIPPED;
            case DELIVERED -> EmailKind.ORDER_DELIVERED;
            case CANCELLED -> EmailKind.ORDER_CANCELLED;
            case PACKAGE_SHIPPED -> EmailKind.ORDER_PACKAGE_SHIPPED;
            case PACKAGE_REJECTED -> EmailKind.ORDER_PACKAGE_REJECTED;
        };
        if ((r.event() == OrderEvent.PACKAGE_SHIPPED || r.event() == OrderEvent.PACKAGE_REJECTED) && r.order().pkg() == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "A package email needs the package.");
        }
        return queue(r.key(), () -> new EmailMessage(r.key(), kind, normalize(r.to()), templates.order(r.event(), r.order()),
                "order-" + r.order().orderId(), false, null));
    }

    public EmailQueued queueReturnEmail(ReturnEmailRequest r) {
        EmailKind kind = switch (r.event()) {
            case APPROVED -> EmailKind.RETURN_APPROVED;
            case REJECTED -> EmailKind.RETURN_REJECTED;
            case REFUNDED -> EmailKind.RETURN_REFUNDED;
        };
        return queue(r.key(), () -> new EmailMessage(r.key(), kind, normalize(r.to()),
                templates.returnDecision(r.event(), r.details()), "order-" + r.details().orderId(), false, null));
    }

    public EmailQueued queueBackInStock(BackInStockEmailRequest r) {
        return queue(r.key(), () -> new EmailMessage(r.key(), EmailKind.BACK_IN_STOCK, normalize(r.to()),
                templates.backInStock(r.product()), "product-" + r.product().productId(), false, null));
    }

    public EmailQueued queueLowStock(LowStockEmailRequest r) {
        String reference = r.items().size() == 1 ? "product-" + r.items().getFirst().productId() : null;
        return queue(r.key(), () -> new EmailMessage(r.key(), EmailKind.LOW_STOCK, normalize(r.to()),
                templates.lowStock(r.threshold(), r.items(), r.alreadyLow()), reference, false, null));
    }

    public EmailQueued queueSellerEmail(SellerEmailRequest r) {
        EmailKind kind = EmailKind.valueOf("SELLER_" + r.event().name());
        return queue(r.key(), () -> new EmailMessage(r.key(), kind, normalize(r.to()), templates.seller(r),
                "shop-" + r.shopId(), false, null));
    }

    public EmailQueued queueSellerOrderEmail(SellerOrderEmailRequest r) {
        EmailKind kind = r.event() == SellerOrderEvent.NEW_ORDER ? EmailKind.SELLER_NEW_ORDER : EmailKind.SELLER_ORDER_CANCELLED;
        return queue(r.key(), () -> new EmailMessage(r.key(), kind, normalize(r.to()), templates.sellerOrder(r),
                "order-" + r.orderId(), false, null));
    }

    public EmailQueued queuePayoutEmail(PayoutEmailRequest r) {
        EmailKind kind = switch (r.event()) {
            case REQUESTED -> EmailKind.PAYOUT_REQUESTED;
            case PAID -> EmailKind.PAYOUT_PAID;
            case REJECTED -> EmailKind.PAYOUT_REJECTED;
        };
        return queue(r.key(), () -> new EmailMessage(r.key(), kind, normalize(r.to()), templates.payout(r),
                "payout-" + r.payoutId(), false, null));
    }

    public EmailQueued queuePasswordReset(PasswordResetEmailRequest r) {
        return queue(r.key(), () -> new EmailMessage(r.key(), EmailKind.PASSWORD_RESET, normalize(r.to()),
                templates.passwordReset(r.firstName(), r.token(), r.expiresAt()), null, true, r.expiresAt()));
    }

    private EmailQueued queue(String key, java.util.function.Supplier<EmailMessage> create) {
        var existing = emails.findByDedupeKey(key);
        if (existing.isPresent()) {
            return new EmailQueued(existing.get().getId(), existing.get().getStatus(), true);
        }
        try {
            EmailMessage saved = emails.saveAndFlush(create.get());
            return new EmailQueued(saved.getId(), saved.getStatus(), false);
        } catch (DataIntegrityViolationException e) {
            // the same key arrived twice at once
            EmailMessage first = emails.findByDedupeKey(key).orElseThrow(() -> e);
            return new EmailQueued(first.getId(), first.getStatus(), true);
        }
    }

    /** Sends what is due. Each email is its own transaction, so one bad address does not hold up the rest. */
    @Scheduled(fixedDelayString = "${notifications.send-interval-ms:5000}", initialDelay = 5000)
    public void sendDue() {
        if (!transport.isConfigured()) {
            return;
        }
        for (Long id : emails.findDueIds(Instant.now(), PageRequest.of(0, 20))) {
            tx.executeWithoutResult(status -> emails.findById(id)
                    .filter(m -> m.getStatus() == EmailStatus.PENDING)
                    .ifPresent(this::sendOne));
        }
    }

    private void sendOne(EmailMessage m) {
        if (m.getExpiresAt() != null && Instant.now().isAfter(m.getExpiresAt())) {
            m.markExpired();
            log.info("Email {} ({}) expired before it could be sent", m.getId(), m.getKind());
            return;
        }
        try {
            transport.send(m);
            m.markSent();
            log.info("Sent email {} ({})", m.getId(), m.getKind());
        } catch (Exception e) {
            Instant retryAt = m.getAttempts() < RETRY_GAPS.size() ? Instant.now().plus(RETRY_GAPS.get(m.getAttempts())) : null;
            m.markAttemptFailed(rootMessage(e), retryAt);
            log.warn("Could not send email {} ({}), {}: {}", m.getId(), m.getKind(),
                    retryAt == null ? "giving up" : "retrying at " + retryAt, rootMessage(e));
        }
    }

    // ---- admin ----

    public PageResponse<EmailRow> search(EmailStatus status, String q, int page, int size) {
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        Page<EmailMessage> result = emails.search(status, q == null ? "" : q.trim().toLowerCase(Locale.ROOT),
                PageRequest.of(Math.max(page, 0), safeSize, Sort.by(Sort.Direction.DESC, "id")));
        return new PageResponse<>(result.getContent().stream().map(EmailOutbox::row).toList(), result.getTotalElements(),
                result.getNumber(), result.getSize());
    }

    public EmailDetail detail(Long id) {
        EmailMessage m = emails.findById(id).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Email not found."));
        String text = m.isSensitive() && m.getStatus() == EmailStatus.PENDING
                ? "[Hidden: it contains a sign-in link. It is removed once sent.]" : m.getTextBody();
        return new EmailDetail(m.getId(), m.getKind(), m.getRecipient(), m.getSubject(), m.getStatus(), m.getAttempts(),
                m.getLastError(), m.getReference(), m.getCreatedAt(), m.getSentAt(), text);
    }

    /** Tries a failed email again from the start. Password reset emails cannot be resent: ask for a new link. */
    public EmailRow retry(Long id) {
        return tx.execute(status -> {
            EmailMessage m = emails.findById(id).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Email not found."));
            if (m.getStatus() != EmailStatus.FAILED) {
                throw new ApiException(HttpStatus.CONFLICT, "Only emails that failed can be sent again.");
            }
            if (m.isSensitive()) {
                throw new ApiException(HttpStatus.CONFLICT,
                        "Password reset emails cannot be sent again. The customer can ask for a new link.");
            }
            m.retry();
            return row(m);
        });
    }

    public EmailSummary summary() {
        return new EmailSummary(transport.isConfigured(), transport.isTestMailbox(), transport.from(),
                emails.countByStatus(EmailStatus.PENDING),
                emails.countByStatus(EmailStatus.SENT), emails.countByStatus(EmailStatus.FAILED),
                emails.countByStatus(EmailStatus.EXPIRED));
    }

    private static EmailRow row(EmailMessage m) {
        return new EmailRow(m.getId(), m.getKind(), m.getRecipient(), m.getSubject(), m.getStatus(), m.getAttempts(),
                m.getLastError(), m.getReference(), m.getCreatedAt(), m.getSentAt());
    }

    private static String normalize(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private static String rootMessage(Throwable e) {
        Throwable root = e;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        String message = root.getMessage() == null ? root.getClass().getSimpleName() : root.getMessage();
        return message.replaceAll("\\s+", " ").trim();
    }
}
