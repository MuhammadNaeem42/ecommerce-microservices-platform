package com.dosh.ecommerce.paymentservice.service;

import com.dosh.ecommerce.paymentservice.client.FinanceClient.Line;
import com.dosh.ecommerce.paymentservice.client.FinanceClient.PackageEarnings;
import com.dosh.ecommerce.paymentservice.client.FinanceClient.Refund;
import com.dosh.ecommerce.paymentservice.client.FinanceClient.RefundLine;
import com.dosh.ecommerce.paymentservice.entity.CustomerOrder;
import com.dosh.ecommerce.paymentservice.entity.OrderItem;
import com.dosh.ecommerce.paymentservice.entity.OrderReturn;
import com.dosh.ecommerce.paymentservice.entity.PaymentMethod;
import com.dosh.ecommerce.paymentservice.entity.PaymentStatus;
import com.dosh.ecommerce.paymentservice.entity.ReturnStatus;
import com.dosh.ecommerce.paymentservice.entity.SubOrder;
import com.dosh.ecommerce.paymentservice.entity.SubOrderStatus;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * What a marketplace shop earned from one of its packages, as finance-service is told it.
 *
 * <p>The shop is owed its items at its own prices (the store pays for its discount codes) and its share of the
 * delivery charge, since it sends the package itself. On a cash order its courier keeps the cash, so that is taken
 * back off its balance. Refunded returns of its items come off too. Nothing counts until the package is delivered,
 * and finance-service keeps it on hold until the return window is over.
 */
final class SellerEarnings {

    /** Orders that were placed: anything else (an unpaid card order) earns nobody anything. */
    private static final Set<PaymentStatus> PLACED = EnumSet.of(PaymentStatus.CASH_DUE, PaymentStatus.PAID,
            PaymentStatus.PARTIALLY_REFUNDED, PaymentStatus.REFUNDED);

    private SellerEarnings() {
    }

    /** Whether finance-service should hear about this package: a shop's, delivered, or heard of before. */
    static boolean wanted(CustomerOrder o, SubOrder s) {
        return s.getSellerId() != null && PLACED.contains(o.getPaymentStatus())
                && (s.getStatus() == SubOrderStatus.DELIVERED || s.getFinanceState() != null);
    }

    static PackageEarnings of(CustomerOrder o, SubOrder s, List<OrderReturn> returns, int returnWindowDays) {
        boolean delivered = s.getStatus() == SubOrderStatus.DELIVERED;
        List<OrderItem> items = s.getItems();
        Map<Long, OrderItem> byId = o.getItems().stream().collect(Collectors.toMap(OrderItem::getId, Function.identity()));
        List<Line> lines = items.stream()
                .map(i -> new Line(i.getId(), i.getProductId(), i.getProductName(), option(i), i.getCategoryId(),
                        i.getCategoryName(), i.getQuantity(), i.getUnitPriceCents(), i.getLineTotalCents()))
                .toList();

        long delivery = deliveryShareCents(o, s);
        long cash = delivered && o.getPaymentMethod() == PaymentMethod.CASH_ON_DELIVERY ? s.netCents() + delivery : 0;

        boolean held = false;
        List<Refund> refunds = new ArrayList<>();
        for (OrderReturn r : returns) {
            boolean touches = r.getLines().stream().anyMatch(l -> mine(byId.get(l.getOrderItemId()), s));
            if (!touches) {
                continue;
            }
            if (r.getStatus().isOpen()) {
                held = true;
            } else if (r.getStatus() == ReturnStatus.REFUNDED && r.getRefundCents() != null && r.getRefundCents() > 0) {
                refunds.add(refund(r, s, byId));
            }
        }
        refunds.sort((a, b) -> Long.compare(a.returnId(), b.returnId()));

        Instant deliveredAt = delivered ? s.getDeliveredAt() : null;
        Instant settlesAt = deliveredAt == null ? null : deliveredAt.plus(Duration.ofDays(returnWindowDays));
        return new PackageEarnings(s.getId(), o.getId(), s.reference(), s.getSellerId(), s.getSellerName(),
                o.getCurrency(), o.getPaymentMethod().name(), s.getStatus().name(), o.getCreatedAt(), deliveredAt,
                settlesAt, held, s.getSubtotalCents(), s.getDiscountCents(), delivered ? delivery : 0, cash, lines,
                List.copyOf(refunds));
    }

    /** A short, stable fingerprint of what finance-service was told, to send only what changed. */
    static String fingerprint(PackageEarnings e) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(e.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    /** The package's share of the delivery charge and cash on delivery fee, shared between the live packages by value. */
    static long deliveryShareCents(CustomerOrder o, SubOrder s) {
        if (!s.isLive()) {
            return 0;
        }
        List<SubOrder> live = o.liveSubOrders();
        long[] nets = live.stream().mapToLong(SubOrder::netCents).toArray();
        long extras = o.getDeliveryChargeCents() + o.getPaymentFeeCents();
        return Money.split(extras, nets)[live.indexOf(s)];
    }

    /** This package's part of a refunded return, shared between the packages by the value of the returned lines. */
    private static Refund refund(OrderReturn r, SubOrder s, Map<Long, OrderItem> byId) {
        long mineValue = 0;
        long allValue = 0;
        List<RefundLine> lines = new ArrayList<>();
        for (OrderReturn.Line l : r.getLines()) {
            OrderItem item = byId.get(l.getOrderItemId());
            if (item == null) {
                continue;
            }
            long value = item.getUnitPriceCents() * l.getQuantity();
            allValue += value;
            if (mine(item, s)) {
                mineValue += value;
                lines.add(new RefundLine(item.getId(), l.getQuantity()));
            }
        }
        long share = Money.split(r.getRefundCents(), new long[]{mineValue, allValue - mineValue})[0];
        return new Refund(r.getId(), r.getRefundedAt(), share, lines);
    }

    private static boolean mine(OrderItem item, SubOrder s) {
        return item != null && item.belongsTo(s);
    }

    private static String option(OrderItem i) {
        return i.getColor() == null ? i.getSize() : i.getSize() == null ? i.getColor() : i.getColor() + ", " + i.getSize();
    }
}
