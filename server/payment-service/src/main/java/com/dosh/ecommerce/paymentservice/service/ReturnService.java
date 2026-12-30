package com.dosh.ecommerce.paymentservice.service;

import com.dosh.ecommerce.paymentservice.client.CatalogClient;
import com.dosh.ecommerce.paymentservice.client.CatalogClient.RestockOutcome;
import com.dosh.ecommerce.paymentservice.client.CatalogClient.StockLine;
import com.dosh.ecommerce.paymentservice.client.NotificationClient;
import com.dosh.ecommerce.paymentservice.dto.OrderDtos.PageResponse;
import com.dosh.ecommerce.paymentservice.dto.ReturnDtos.*;
import com.dosh.ecommerce.paymentservice.entity.*;
import com.dosh.ecommerce.paymentservice.exception.ApiException;
import com.dosh.ecommerce.paymentservice.repository.CustomerOrderRepository;
import com.dosh.ecommerce.paymentservice.repository.OrderRefundRepository;
import com.dosh.ecommerce.paymentservice.repository.OrderReturnRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

import static com.dosh.ecommerce.paymentservice.service.Money.fromCents;

/**
 * Returns of delivered orders. The customer chooses items and a reason; an admin approves (with how to send
 * them back) or rejects (with why), then refunds once the parcel arrives, optionally putting the items back
 * in stock. A refund is recorded against its return, so a retried or doubled click never refunds twice.
 */
@Service
public class ReturnService {

    private static final Logger log = LoggerFactory.getLogger(ReturnService.class);
    private static final int MAX_PAGE_SIZE = 100;

    private final CustomerOrderRepository orders;
    private final OrderReturnRepository returns;
    private final OrderRefundRepository refundRows;
    private final RefundService refunds;
    private final CatalogClient catalog;
    private final NotificationClient notifications;
    private final TransactionTemplate tx;
    private final int windowDays;

    public ReturnService(CustomerOrderRepository orders, OrderReturnRepository returns,
                         OrderRefundRepository refundRows, RefundService refunds, CatalogClient catalog,
                         NotificationClient notifications, TransactionTemplate tx,
                         @Value("${returns.window-days:30}") int windowDays) {
        this.orders = orders;
        this.returns = returns;
        this.refundRows = refundRows;
        this.refunds = refunds;
        this.catalog = catalog;
        this.notifications = notifications;
        this.tx = tx;
        this.windowDays = Math.max(windowDays, 0);
    }

    // ---- customers ----

    @Transactional(readOnly = true)
    public OrderReturns forCustomer(Long orderId, String username) {
        CustomerOrder order = orders.findById(orderId).filter(o -> username.equals(o.getUsername()))
                .orElseThrow(ReturnService::orderNotFound);
        List<OrderReturn> existing = returns.findByOrderIdOrderByIdDesc(orderId);
        List<ReturnableItem> items = returnableItems(order, existing);
        String reason = unavailableReason(order, existing, items);
        return new OrderReturns(reason == null, reason, returnBy(order), windowDays, items,
                existing.stream().map(r -> view(r, order)).toList());
    }

    @Transactional
    public ReturnView request(Long orderId, String username, CreateReturnRequest request) {
        // the order row stays locked until commit: two requests at once cannot both pass the checks
        CustomerOrder order = orders.lockById(orderId).filter(o -> username.equals(o.getUsername()))
                .orElseThrow(ReturnService::orderNotFound);
        List<OrderReturn> existing = returns.findByOrderIdOrderByIdDesc(orderId);
        List<ReturnableItem> items = returnableItems(order, existing);
        String reason = unavailableReason(order, existing, items);
        if (reason != null) {
            throw new ApiException(HttpStatus.CONFLICT, reason);
        }
        Map<Long, Integer> wanted = new LinkedHashMap<>();
        request.items().forEach(l -> wanted.merge(l.orderItemId(), l.quantity(), Integer::sum));
        Map<Long, ReturnableItem> byId = items.stream().collect(Collectors.toMap(ReturnableItem::orderItemId, i -> i));
        wanted.forEach((itemId, quantity) -> {
            ReturnableItem item = byId.get(itemId);
            if (item == null) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "That item is not in this order.");
            }
            if (quantity > item.returnable()) {
                throw new ApiException(HttpStatus.BAD_REQUEST, item.returnable() == 0
                        ? item.productName() + " has already been returned."
                        : "You can return at most " + item.returnable() + " of " + item.productName() + ".");
            }
        });
        OrderReturn saved = returns.save(new OrderReturn(order, username, request.reason(), blankToNull(request.note()),
                wanted.entrySet().stream().map(e -> new OrderReturn.Line(e.getKey(), e.getValue())).toList()));
        sellersToHear(order);
        log.info("Return {} requested for order {}", saved.getId(), orderId);
        return view(saved, order);
    }

    /** The customer changes their mind, until the parcel has been refunded. */
    @Transactional
    public ReturnView withdraw(Long orderId, Long returnId, String username) {
        OrderReturn r = returns.findById(returnId)
                .filter(x -> x.getOrder().getId().equals(orderId) && x.getUsername().equals(username))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Return not found."));
        if (r.getStatus() != ReturnStatus.REQUESTED && r.getStatus() != ReturnStatus.APPROVED) {
            throw new ApiException(HttpStatus.CONFLICT, "This return can no longer be withdrawn.");
        }
        r.setStatus(ReturnStatus.WITHDRAWN);
        sellersToHear(r.getOrder());
        return view(r, r.getOrder());
    }

    // ---- administration ----

    @Transactional(readOnly = true)
    public PageResponse<ReturnRow> search(ReturnStatus status, Long orderId, String q, int page, int size) {
        Page<OrderReturn> result = returns.search(status, orderId, q == null ? "" : q.trim().toLowerCase(Locale.ROOT),
                PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), MAX_PAGE_SIZE), Sort.by(Sort.Direction.DESC, "id")));
        return new PageResponse<>(result.getContent().stream().map(r -> {
            CustomerOrder o = r.getOrder();
            return new ReturnRow(r.getId(), o.getId(), (o.getFirstName() + " " + o.getLastName()).trim(),
                    o.getCustomerEmail(), r.getStatus(), r.getReason(),
                    r.getLines().stream().mapToInt(OrderReturn.Line::getQuantity).sum(),
                    r.getRefundCents() == null ? null : fromCents(r.getRefundCents()), o.getCurrency(), r.getCreatedAt());
        }).toList(), result.getTotalElements(), result.getNumber(), result.getSize());
    }

    @Transactional(readOnly = true)
    public ReturnCounts counts() {
        return new ReturnCounts(returns.countByStatus(ReturnStatus.REQUESTED), returns.countByStatus(ReturnStatus.APPROVED),
                returns.countByStatus(ReturnStatus.REFUNDING));
    }

    @Transactional(readOnly = true)
    public AdminReturnView detail(Long id) {
        OrderReturn r = find(id);
        CustomerOrder o = r.getOrder();
        long refundable = o.getPaymentStatus().isPaid() ? o.refundableCents() : 0;
        return new AdminReturnView(view(r, o), (o.getFirstName() + " " + o.getLastName()).trim(), o.getCustomerEmail(),
                o.getUsername(), o.getPaymentMethod().name(), o.getPaymentStatus().name(), fromCents(o.getTotalCents()),
                fromCents(refundable), fromCents(Math.min(suggestedRefundCents(r, o), refundable)), o.getCurrency(),
                r.getDecidedBy());
    }

    @Transactional
    public AdminReturnView approve(Long id, String note, String actor) {
        OrderReturn r = find(id);
        if (r.getStatus() != ReturnStatus.REQUESTED) {
            throw new ApiException(HttpStatus.CONFLICT, "Only a new request can be approved; this one is " + label(r) + ".");
        }
        r.decide(ReturnStatus.APPROVED, blankToNull(note), actor);
        sellersToHear(r.getOrder());
        return detail(id);
    }

    @Transactional
    public AdminReturnView reject(Long id, String note, String actor) {
        OrderReturn r = find(id);
        if (r.getStatus() != ReturnStatus.REQUESTED && r.getStatus() != ReturnStatus.APPROVED) {
            throw new ApiException(HttpStatus.CONFLICT, "This return is " + label(r) + " and can no longer be rejected.");
        }
        r.decide(ReturnStatus.REJECTED, note.trim(), actor);
        sellersToHear(r.getOrder());
        return detail(id);
    }

    /**
     * Pays the customer back (0 is allowed: received, but nothing to refund) and closes the return. The return
     * is marked REFUNDING first, so a second click or a second admin is turned away while the refund runs.
     */
    public AdminReturnView refund(Long id, BigDecimal amount, boolean restock, String actor) {
        long amountCents = Money.toCents(amount);
        record Start(Long orderId, ReturnStatus previous, long alreadyRefunded) {
        }
        Start start;
        try {
            start = tx.execute(status -> {
                OrderReturn r = find(id);
                ReturnStatus previous = r.getStatus();
                if (previous != ReturnStatus.REQUESTED && previous != ReturnStatus.APPROVED && previous != ReturnStatus.REFUNDING) {
                    throw new ApiException(HttpStatus.CONFLICT, "This return is " + label(r) + ".");
                }
                // money already sent for this return (an earlier attempt that stopped half way) is not sent again
                long already = refundRows.findByReturnId(id).stream()
                        .filter(f -> f.getStatus() != OrderRefund.Status.FAILED)
                        .mapToLong(OrderRefund::getAmountCents).sum();
                CustomerOrder o = r.getOrder();
                long refundable = o.getPaymentStatus().isPaid() ? o.refundableCents() : 0;
                if (already == 0 && amountCents > refundable) {
                    throw new ApiException(HttpStatus.BAD_REQUEST, "You can refund at most " + fromCents(refundable) + " "
                            + o.getCurrency().toUpperCase(Locale.ROOT) + " for this order.");
                }
                r.setStatus(ReturnStatus.REFUNDING);
                return new Start(o.getId(), previous == ReturnStatus.REFUNDING ? ReturnStatus.APPROVED : previous, already);
            });
        } catch (ObjectOptimisticLockingFailureException e) {
            throw new ApiException(HttpStatus.CONFLICT, "This return was just changed by someone else. Reload it and try again.");
        }

        long refunded = start.alreadyRefunded();
        if (refunded == 0 && amountCents > 0) {
            try {
                refunded = refunds.refund(start.orderId(), amountCents, "Return #" + id, actor, id);
            } catch (RuntimeException e) {
                tx.executeWithoutResult(status -> find(id).setStatus(start.previous()));
                throw e;
            }
        }
        long paid = refunded;
        tx.executeWithoutResult(status -> {
            OrderReturn r = find(id);
            r.markRefunded(paid, restock, actor);
            sellersToHear(r.getOrder());
        });
        log.info("Return {} refunded {} by {}", id, fromCents(paid), actor);
        if (restock) {
            restock(id);
        }
        return tx.execute(status -> detail(id));
    }

    /** Puts the return's items back in stock; left PENDING (and retried) while the catalog cannot be reached. */
    public void restock(Long id) {
        record Job(String returnRef, String orderRef, List<StockLine> lines) {
        }
        Job job = tx.execute(status -> {
            OrderReturn r = find(id);
            if (r.getRestock() != RestockStatus.PENDING) {
                return null;
            }
            Map<Long, OrderItem> items = r.getOrder().getItems().stream().collect(Collectors.toMap(OrderItem::getId, i -> i));
            return new Job("return-" + id, r.getOrder().stockReference(), r.getLines().stream()
                    .map(l -> new StockLine(items.get(l.getOrderItemId()).getProductId(),
                            items.get(l.getOrderItemId()).getVariantId(), l.getQuantity()))
                    .toList());
        });
        if (job == null) {
            return;
        }
        RestockOutcome outcome = catalog.restock(job.returnRef(), job.orderRef(), job.lines());
        if (outcome != RestockOutcome.UNAVAILABLE) {
            tx.executeWithoutResult(status -> find(id)
                    .setRestock(outcome == RestockOutcome.DONE ? RestockStatus.DONE : RestockStatus.FAILED));
        }
    }

    @Scheduled(fixedDelayString = "${returns.retry-interval-ms:60000}", initialDelayString = "${returns.retry-interval-ms:60000}")
    public void retryRestock() {
        returns.findIdsByRestock(RestockStatus.PENDING, PageRequest.of(0, 50)).forEach(id -> {
            try {
                restock(id);
            } catch (RuntimeException e) {
                log.warn("Restocking return {} failed: {}", id, e.getMessage());
            }
        });
    }

    /** Tells customers what was decided. Each decision is emailed once (the key makes a retry harmless). */
    @Scheduled(fixedDelayString = "${returns.email-interval-ms:10000}", initialDelayString = "${returns.email-interval-ms:10000}")
    public void sendEmails() {
        for (Long id : returns.findIdsAwaitingEmail(PageRequest.of(0, 20))) {
            try {
                sendEmail(id);
            } catch (RuntimeException e) {
                log.warn("Emailing about return {} failed: {}", id, e.getMessage());
            }
        }
    }

    void sendEmail(Long id) {
        record Pending(long version, ReturnStatus status, NotificationClient.ReturnEmail email) {
        }
        Pending pending = tx.execute(s -> {
            OrderReturn r = find(id);
            ReturnStatus status = r.getStatus();
            if (status == ReturnStatus.REFUNDING) {
                return null; // the refund is still going through: email once it is done
            }
            if (!EnumSet.of(ReturnStatus.APPROVED, ReturnStatus.REJECTED, ReturnStatus.REFUNDED).contains(status)
                    || Arrays.asList(r.getEmailed().split(",")).contains(status.name())) {
                r.setEmailPending(false);
                return null;
            }
            CustomerOrder o = r.getOrder();
            Map<Long, OrderItem> items = o.getItems().stream().collect(Collectors.toMap(OrderItem::getId, i -> i));
            var details = new NotificationClient.ReturnDetails(r.getId(), o.getId(), o.getFirstName(),
                    r.getLines().stream().map(l -> {
                        OrderItem i = items.get(l.getOrderItemId());
                        return new NotificationClient.ReturnItem(i.getProductName(), i.getBrand(), i.getVariantLabel(), l.getQuantity());
                    }).toList(),
                    r.getStoreNote(), r.getRefundCents() == null ? null : fromCents(r.getRefundCents()), o.getCurrency(),
                    o.getPaymentMethod().name());
            return new Pending(r.getVersion(), status, new NotificationClient.ReturnEmail(
                    "return-" + id + ":" + status.name(), o.getCustomerEmail(), status.name(), details));
        });
        if (pending == null || !notifications.returnEmail(pending.email())) {
            return;
        }
        tx.executeWithoutResult(s -> {
            OrderReturn r = find(id);
            r.setEmailed(r.getEmailed().isEmpty() ? pending.status().name() : r.getEmailed() + "," + pending.status().name());
            // a newer decision made meanwhile keeps the flag, so its own email goes out next
            if (r.getStatus() == pending.status()) {
                r.setEmailPending(false);
            }
        });
    }

    // ---- helpers ----

    private List<ReturnableItem> returnableItems(CustomerOrder order, List<OrderReturn> existing) {
        Map<Long, Integer> taken = new HashMap<>();
        existing.stream().filter(r -> r.getStatus().holdsItems())
                .forEach(r -> r.getLines().forEach(l -> taken.merge(l.getOrderItemId(), l.getQuantity(), Integer::sum)));
        return order.getItems().stream()
                .filter(i -> order.packageOf(i).map(SubOrder::isLive).orElse(true)) // rejected packages were never sent
                .map(i -> new ReturnableItem(i.getId(), i.getProductName(), i.getBrand(), i.getImageUrl(), i.getVariantLabel(),
                        fromCents(i.getUnitPriceCents()), i.getQuantity(), Math.max(0, i.getQuantity() - taken.getOrDefault(i.getId(), 0))))
                .toList();
    }

    /** Why a new return cannot be opened, in the customer's words; null when it can. */
    private String unavailableReason(CustomerOrder order, List<OrderReturn> existing, List<ReturnableItem> items) {
        if (order.getFulfillmentStatus() != FulfillmentStatus.DELIVERED) {
            return "Items can be returned once the order has been delivered.";
        }
        if (order.getPaymentStatus() == PaymentStatus.CASH_DUE) {
            return "Returns open once the store has recorded your cash payment.";
        }
        if (!order.getPaymentStatus().isPaid() || order.refundableCents() <= 0) {
            return "This order has been refunded in full.";
        }
        Instant by = returnBy(order);
        if (by != null && Instant.now().isAfter(by)) {
            return "The " + windowDays + "-day return window for this order has closed.";
        }
        if (existing.stream().anyMatch(r -> r.getStatus().isOpen())) {
            return "A return for this order is already in progress.";
        }
        if (items.stream().allMatch(i -> i.returnable() == 0)) {
            return "Every item in this order has already been returned.";
        }
        return null;
    }

    private Instant returnBy(CustomerOrder order) {
        return order.getDeliveredAt() == null ? null : order.getDeliveredAt().plus(Duration.ofDays(windowDays));
    }

    /** The items' share of what was paid for goods: the discount is spread over the items; delivery is not refunded. */
    static long suggestedRefundCents(OrderReturn r, CustomerOrder o) {
        Map<Long, OrderItem> items = o.getItems().stream().collect(Collectors.toMap(OrderItem::getId, i -> i));
        long gross = r.getLines().stream()
                .mapToLong(l -> Math.multiplyExact(items.get(l.getOrderItemId()).getUnitPriceCents(), l.getQuantity())).sum();
        if (o.getSubtotalCents() <= 0 || o.getDiscountCents() <= 0) {
            return gross;
        }
        return BigDecimal.valueOf(gross)
                .multiply(BigDecimal.valueOf(o.getSubtotalCents() - o.getDiscountCents()))
                .divide(BigDecimal.valueOf(o.getSubtotalCents()), 0, RoundingMode.HALF_UP).longValueExact();
    }

    private ReturnView view(OrderReturn r, CustomerOrder o) {
        Map<Long, OrderItem> items = o.getItems().stream().collect(Collectors.toMap(OrderItem::getId, i -> i));
        return new ReturnView(r.getId(), o.getId(), r.getStatus(), r.getReason(), r.getCustomerNote(), r.getStoreNote(),
                r.getLines().stream().map(l -> {
                    OrderItem i = items.get(l.getOrderItemId());
                    return new ReturnLineView(i.getId(), i.getProductName(), i.getBrand(), i.getImageUrl(), i.getVariantLabel(),
                            fromCents(i.getUnitPriceCents()), l.getQuantity());
                }).toList(),
                r.getRefundCents() == null ? null : fromCents(r.getRefundCents()), r.getRestock().name(),
                r.getCreatedAt(), r.getDecidedAt(), r.getRefundedAt());
    }

    private OrderReturn find(Long id) {
        return returns.findById(id).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Return not found."));
    }

    private static String label(OrderReturn r) {
        return r.getStatus().name().toLowerCase(Locale.ROOT);
    }

    private static ApiException orderNotFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "Order not found.");
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    /**
     * A return of a marketplace shop's items holds back the shop's earnings until it is over, and a refund comes off
     * them: the order's outbox tells finance-service. Orders of the store's own products are left alone.
     */
    private static void sellersToHear(CustomerOrder order) {
        if (order.getSubOrders().stream().anyMatch(s -> s.getSellerId() != null)) {
            order.touch();
        }
    }
}
