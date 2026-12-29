package com.dosh.ecommerce.paymentservice.service;

import com.dosh.ecommerce.paymentservice.dto.OrderDtos.*;
import com.dosh.ecommerce.paymentservice.entity.*;
import com.dosh.ecommerce.paymentservice.exception.ApiException;
import com.dosh.ecommerce.paymentservice.repository.CustomerOrderRepository;
import com.dosh.ecommerce.paymentservice.repository.OrderRefundRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.Locale;

/** Order management for the admin panel. */
@Service
public class AdminOrderService {

    private static final Logger log = LoggerFactory.getLogger(AdminOrderService.class);

    private final CustomerOrderRepository orders;
    private final OrderRefundRepository refunds;
    private final RefundService refundService;
    private final OrderCancellation cancellation;
    private final TransactionTemplate tx;

    public AdminOrderService(CustomerOrderRepository orders, OrderRefundRepository refunds,
                             RefundService refundService, OrderCancellation cancellation, TransactionTemplate tx) {
        this.orders = orders;
        this.refunds = refunds;
        this.refundService = refundService;
        this.cancellation = cancellation;
        this.tx = tx;
    }

    public PageResponse<OrderRow> list(String q, PaymentStatus payment, FulfillmentStatus fulfillment,
                                       boolean includeUnpaid, int page, int size) {
        Page<CustomerOrder> result = orders.findAll(filter(q, payment, fulfillment, includeUnpaid), PageRequest.of(Math.max(page, 0),
                Math.min(Math.max(size, 1), 100), Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"))));
        return new PageResponse<>(result.getContent().stream().map(OrderViews::row).toList(),
                result.getTotalElements(), result.getNumber(), result.getSize());
    }

    /** The orders the admin list shows for these filters (the export uses the same). */
    static Specification<CustomerOrder> filter(String q, PaymentStatus payment, FulfillmentStatus fulfillment,
                                               boolean includeUnpaid) {
        Specification<CustomerOrder> spec = (root, cq, cb) -> cb.conjunction();
        if (payment != null) {
            spec = spec.and((root, cq, cb) -> cb.equal(root.get("paymentStatus"), payment));
        } else if (!includeUnpaid) {
            // Abandoned checkouts are noise in the default list.
            spec = spec.and((root, cq, cb) -> root.get("paymentStatus").in(PaymentStatus.CASH_DUE, PaymentStatus.PAID,
                    PaymentStatus.PARTIALLY_REFUNDED, PaymentStatus.REFUNDED));
        }
        if (fulfillment != null) {
            spec = spec.and((root, cq, cb) -> cb.equal(root.get("fulfillmentStatus"), fulfillment));
        }
        if (q != null && !q.isBlank()) {
            String term = q.trim().toLowerCase(Locale.ROOT).replaceFirst("^#", "");
            if (term.matches("\\d{1,18}")) {
                Long id = Long.valueOf(term);
                spec = spec.and((root, cq, cb) -> cb.equal(root.get("id"), id));
            } else {
                String like = "%" + term.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
                spec = spec.and((root, cq, cb) -> cb.or(
                        cb.like(cb.lower(root.get("customerEmail")), like, '\\'),
                        cb.like(cb.lower(cb.concat(cb.concat(root.get("firstName"), " "), root.get("lastName"))), like, '\\'),
                        cb.like(cb.lower(root.get("username")), like, '\\')));
            }
        }
        return spec;
    }

    public OrderView get(Long id) {
        CustomerOrder order = orders.findById(id).orElseThrow(AdminOrderService::notFound);
        return OrderViews.view(order, refunds.findByOrderIdOrderByIdAsc(id));
    }

    public OrderView updateFulfillment(Long id, FulfillmentRequest request) {
        if (request.status() == FulfillmentStatus.CANCELLED) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Use \"Cancel order\" to cancel; it also refunds and restocks.");
        }
        tx.executeWithoutResult(status -> {
            CustomerOrder order = orders.findById(id).orElseThrow(AdminOrderService::notFound);
            if (!order.getPaymentStatus().isConfirmed() || order.getPaymentStatus() == PaymentStatus.REFUNDED) {
                throw new ApiException(HttpStatus.CONFLICT, "Only paid or cash on delivery orders can be fulfilled.");
            }
            if (order.getFulfillmentStatus() == FulfillmentStatus.CANCELLED) {
                throw new ApiException(HttpStatus.CONFLICT, "This order was cancelled.");
            }
            order.setFulfillmentStatus(request.status());
            if (request.carrier() != null) {
                order.setCarrier(blankToNull(request.carrier()));
            }
            if (request.trackingNumber() != null) {
                order.setTrackingNumber(blankToNull(request.trackingNumber()));
            }
            Instant now = Instant.now();
            switch (request.status()) {
                case SHIPPED -> {
                    if (order.getShippedAt() == null) order.setShippedAt(now);
                    order.setDeliveredAt(null);
                }
                case DELIVERED -> {
                    if (order.getShippedAt() == null) order.setShippedAt(now);
                    if (order.getDeliveredAt() == null) order.setDeliveredAt(now);
                }
                default -> {
                    order.setShippedAt(null);
                    order.setDeliveredAt(null);
                }
            }
        });
        return get(id);
    }

    public OrderView refund(Long id, RefundRequest request, String admin) {
        refundService.refund(id, request.amount() == null ? null : Money.toCents(request.amount()),
                request.reason(), admin);
        return get(id);
    }

    /** Refunds whatever is left, returns the items to stock and marks the order cancelled. */
    public OrderView cancel(Long id, CancelRequest request, String admin) {
        String reason = request.reason() == null || request.reason().isBlank() ? "Cancelled by the store" : request.reason().trim();
        cancellation.cancel(id, reason, admin);
        return get(id);
    }

    /**
     * The courier handed over the cash for a cash on delivery order: it becomes paid (and counts in sales from
     * today) and, since the customer had it in hand to pay, delivered.
     */
    public OrderView recordCashReceived(Long id, String admin) {
        tx.executeWithoutResult(status -> {
            CustomerOrder order = orders.findById(id).orElseThrow(AdminOrderService::notFound);
            if (order.getPaymentStatus() != PaymentStatus.CASH_DUE) {
                throw new ApiException(HttpStatus.CONFLICT, order.isCashOnDelivery()
                        ? "The cash for this order was already recorded."
                        : "This order was paid by card.");
            }
            if (order.getFulfillmentStatus() == FulfillmentStatus.CANCELLED) {
                throw new ApiException(HttpStatus.CONFLICT, "This order was cancelled.");
            }
            Instant now = Instant.now();
            order.setPaymentStatus(PaymentStatus.PAID);
            order.setPaidAt(now);
            order.setFulfillmentStatus(FulfillmentStatus.DELIVERED);
            if (order.getShippedAt() == null) order.setShippedAt(now);
            if (order.getDeliveredAt() == null) order.setDeliveredAt(now);
        });
        log.info("Cash for order {} recorded by {}", id, admin);
        return get(id);
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "Order not found.");
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
