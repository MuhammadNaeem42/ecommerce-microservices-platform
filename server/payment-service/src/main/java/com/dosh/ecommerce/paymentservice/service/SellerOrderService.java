package com.dosh.ecommerce.paymentservice.service;

import com.dosh.ecommerce.paymentservice.client.SellerClient;
import com.dosh.ecommerce.paymentservice.dto.OrderDtos.*;
import com.dosh.ecommerce.paymentservice.entity.*;
import com.dosh.ecommerce.paymentservice.exception.ApiException;
import com.dosh.ecommerce.paymentservice.repository.SubOrderRepository;
import jakarta.persistence.criteria.JoinType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.*;

import static com.dosh.ecommerce.paymentservice.service.Money.fromCents;

/**
 * The seller panel's orders and customers: only the signed-in seller's own packages, in orders that were placed
 * (paid by card, or cash on delivery). The customer's address and phone are shown because the seller sends the
 * package; nothing about other shops' packages in the same order is.
 */
@Service
public class SellerOrderService {

    /** Orders really placed: paid by card (even if refunded since), or cash on delivery. */
    static final Set<PaymentStatus> PLACED = OrderEmails.PLACED_STATUSES;
    static final Set<SubOrderStatus> CLOSED = EnumSet.of(SubOrderStatus.REJECTED, SubOrderStatus.CANCELLED);

    /** The list's tabs. */
    public enum Show { ALL, NEW, ACCEPTED, PACKED, SHIPPED, DELIVERED, CLOSED, OPEN }

    private final SellerClient sellers;
    private final SubOrderRepository subOrders;
    private final SubOrderService actions;
    private final TransactionTemplate tx;
    private final String currency;

    public SellerOrderService(SellerClient sellers, SubOrderRepository subOrders, SubOrderService actions,
                              TransactionTemplate tx, @Value("${stripe.currency:usd}") String currency) {
        this.sellers = sellers;
        this.tx = tx;
        this.subOrders = subOrders;
        this.actions = actions;
        this.currency = currency.toLowerCase(Locale.ROOT);
    }

    /** The shop the signed-in user runs; 403 if they have none that can send orders. */
    public SellerClient.Shop shopOf(String username) {
        SellerClient.Shop shop = sellers.byOwner(username)
                .orElseThrow(() -> new ApiException(HttpStatus.FORBIDDEN, "You don't have a shop yet."));
        if (!shop.mayFulfil()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Your shop isn't open yet.");
        }
        return shop;
    }

    @Transactional(readOnly = true)
    public PageResponse<SellerOrderRow> list(String username, Show show, String q, int page, int size) {
        Long seller = shopOf(username).id();
        Specification<SubOrder> spec = (root, cq, cb) -> {
            if (cq.getResultType() != Long.class && cq.getResultType() != long.class) {
                root.fetch("order", JoinType.INNER); // the rows need the order; not for the count
            }
            return cb.and(cb.equal(root.get("sellerId"), seller), root.get("order").get("paymentStatus").in(PLACED));
        };
        if (show != null && show != Show.ALL) {
            Collection<SubOrderStatus> statuses = switch (show) {
                case CLOSED -> CLOSED;
                case OPEN -> List.of(SubOrderStatus.NEW, SubOrderStatus.ACCEPTED, SubOrderStatus.PACKED);
                default -> List.of(SubOrderStatus.valueOf(show.name()));
            };
            spec = spec.and((root, cq, cb) -> root.get("status").in(statuses));
        }
        if (q != null && !q.isBlank()) {
            String term = q.trim().toLowerCase(Locale.ROOT).replaceFirst("^#", "");
            if (term.matches("\\d{1,18}(-\\d{1,4})?")) {
                String[] parts = term.split("-");
                Long orderId = Long.valueOf(parts[0]);
                Integer number = parts.length > 1 ? Integer.valueOf(parts[1]) : null;
                spec = spec.and((root, cq, cb) -> number == null ? cb.equal(root.get("order").get("id"), orderId)
                        : cb.and(cb.equal(root.get("order").get("id"), orderId), cb.equal(root.get("number"), number)));
            } else {
                String like = "%" + term.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
                spec = spec.and((root, cq, cb) -> cb.or(
                        cb.like(cb.lower(root.get("order").get("customerEmail")), like, '\\'),
                        cb.like(cb.lower(cb.concat(cb.concat(root.get("order").get("firstName"), " "),
                                root.get("order").get("lastName"))), like, '\\')));
            }
        }
        // waiting orders oldest first (first in, first out); everything else newest first
        Sort sort = show == Show.NEW || show == Show.ACCEPTED || show == Show.PACKED || show == Show.OPEN
                ? Sort.by(Sort.Order.asc("id")) : Sort.by(Sort.Order.desc("id"));
        Page<SubOrder> result = subOrders.findAll(spec, PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100), sort));
        return new PageResponse<>(result.getContent().stream().map(SellerOrderService::row).toList(),
                result.getTotalElements(), result.getNumber(), result.getSize());
    }

    /** Also called after an action, from inside this class: so it opens its own transaction rather than rely on the proxy. */
    public SellerOrderView get(String username, Long id) {
        Long seller = shopOf(username).id();
        return tx.execute(status -> {
            SubOrder sub = subOrders.findById(id)
                    .filter(s -> seller.equals(s.getSellerId()) && PLACED.contains(s.getOrder().getPaymentStatus()))
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Order not found."));
            return view(sub, username);
        });
    }

    public SellerOrderView advance(String username, Long id, SubOrderService.Action action, ShipRequest ship) {
        SellerClient.Shop shop = shopOf(username);
        actions.advance(id, action, ship == null ? null : ship.carrier(), ship == null ? null : ship.trackingNumber(),
                SubOrderService.Actor.seller(username, shop.id()));
        return get(username, id);
    }

    public SellerOrderView reject(String username, Long id, RejectRequest request) {
        SellerClient.Shop shop = shopOf(username);
        actions.reject(id, request.reason(), SubOrderService.Actor.seller(username, shop.id()));
        return get(username, id);
    }

    @Transactional(readOnly = true)
    public SellerOrderCounts counts(String username) {
        return counts(shopOf(username).id());
    }

    private SellerOrderCounts counts(Long seller) {
        Map<SubOrderStatus, Long> by = new EnumMap<>(SubOrderStatus.class);
        subOrders.countByStatus(seller, PLACED).forEach(r -> by.put((SubOrderStatus) r[0], (Long) r[1]));
        return new SellerOrderCounts(by.getOrDefault(SubOrderStatus.NEW, 0L), by.getOrDefault(SubOrderStatus.ACCEPTED, 0L),
                by.getOrDefault(SubOrderStatus.PACKED, 0L), by.getOrDefault(SubOrderStatus.SHIPPED, 0L),
                by.getOrDefault(SubOrderStatus.DELIVERED, 0L),
                by.getOrDefault(SubOrderStatus.REJECTED, 0L) + by.getOrDefault(SubOrderStatus.CANCELLED, 0L));
    }

    @Transactional(readOnly = true)
    public SellerSales sales(String username, int days) {
        Long seller = shopOf(username).id();
        int window = Math.min(Math.max(days, 1), 365);
        Instant since = Instant.now().minus(Duration.ofDays(window));
        Object[] totals = subOrders.salesSince(seller, PLACED, CLOSED, since).getFirst();
        return new SellerSales(window, (Long) totals[0], fromCents(((Number) totals[1]).longValue()),
                subOrders.unitsSince(seller, PLACED, CLOSED, since), subOrders.countCustomers(seller, PLACED, CLOSED),
                currency, counts(seller));
    }

    /** The seller's customers: everyone with an order from them that wasn't rejected or cancelled. */
    @Transactional(readOnly = true)
    public PageResponse<SellerCustomerRow> customers(String username, String q, int page, int size) {
        Long seller = shopOf(username).id();
        String like = q == null || q.isBlank() ? null
                : "%" + q.trim().toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        Page<Object[]> result = subOrders.customers(seller, PLACED, CLOSED, like,
                PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100)));
        List<String> emails = result.getContent().stream().map(r -> (String) r[0]).toList();
        Map<String, CustomerOrder> latest = new HashMap<>();
        Map<String, Long> units = new HashMap<>();
        if (!emails.isEmpty()) {
            subOrders.ordersOf(seller, emails, PLACED).forEach(o -> latest.putIfAbsent(o.getCustomerEmail(), o));
            subOrders.unitsOf(seller, emails, PLACED, CLOSED).forEach(r -> units.put((String) r[0], ((Number) r[1]).longValue()));
        }
        List<SellerCustomerRow> rows = result.getContent().stream().map(r -> {
            String email = (String) r[0];
            CustomerOrder o = latest.get(email);
            return new SellerCustomerRow(o == null ? null : (o.getFirstName() + " " + o.getLastName()).trim(), email,
                    o == null ? null : o.getCity(), o == null ? null : o.getStateCode(), ((Number) r[1]).longValue(),
                    units.getOrDefault(email, 0L), fromCents(((Number) r[2]).longValue()), (Instant) r[3], (Instant) r[4]);
        }).toList();
        return new PageResponse<>(rows, result.getTotalElements(), result.getNumber(), result.getSize());
    }

    private static SellerOrderRow row(SubOrder s) {
        CustomerOrder o = s.getOrder();
        return new SellerOrderRow(s.getId(), s.reference(), o.getId(), s.getNumber(), o.getSubOrders().size(),
                s.getStatus().name(), (o.getFirstName() + " " + o.getLastName()).trim(), o.getCity(), o.getStateCode(),
                s.getItems().stream().mapToInt(OrderItem::getQuantity).sum(), fromCents(s.netCents()),
                o.getPaymentMethod().name(), o.getPaidAt() != null ? o.getPaidAt() : o.getCreatedAt());
    }

    /** owner: the shop owner's username, to tell their own rejections from the store's. */
    private static SellerOrderView view(SubOrder s, String owner) {
        CustomerOrder o = s.getOrder();
        // a cancelled or rejected package no longer needs the address: only the town is kept on screen
        boolean open = s.isLive();
        ShippingAddress shipTo = new ShippingAddress(o.getFirstName(), o.getLastName(), open ? o.getCustomerEmail() : null,
                open ? o.getAddressLine1() : null, open ? o.getAddressLine2() : null, o.getCity(), o.getStateCode(),
                open ? o.getZipCode() : null, open ? o.getPhoneNumber() : null);
        boolean rejectedByStore = s.getStatus() == SubOrderStatus.REJECTED && s.getClosedBy() != null
                && !s.getClosedBy().equals(owner);
        return new SellerOrderView(s.getId(), s.reference(), o.getId(), s.getNumber(), o.getSubOrders().size(),
                s.getStatus().name(), o.getPaymentMethod().name(), o.getPaymentStatus().name(),
                o.getPaymentStatus() == PaymentStatus.CASH_DUE ? fromCents(OrderViews.cashDueCents(o, s)) : null,
                s.getItems().stream().map(OrderViews::item).toList(), fromCents(s.getSubtotalCents()),
                fromCents(s.getDiscountCents()), fromCents(s.netCents()),
                s.getRefundCents() == null ? null : fromCents(s.getRefundCents()), shipTo, o.getDeliveryType(),
                s.getCarrier(), s.getTrackingNumber(), s.getRejectReason(), rejectedByStore,
                s.getStatus() == SubOrderStatus.CANCELLED ? o.getCancelReason() : null, o.getCurrency(),
                o.getPaidAt() != null ? o.getPaidAt() : o.getCreatedAt(), s.getAcceptedAt(), s.getPackedAt(),
                s.getShippedAt(), s.getDeliveredAt(), s.getClosedAt());
    }
}
