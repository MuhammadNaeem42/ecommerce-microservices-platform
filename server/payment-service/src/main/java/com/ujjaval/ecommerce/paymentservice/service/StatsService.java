package com.ujjaval.ecommerce.paymentservice.service;

import com.ujjaval.ecommerce.paymentservice.dto.OrderDtos.*;
import com.ujjaval.ecommerce.paymentservice.entity.FulfillmentStatus;
import com.ujjaval.ecommerce.paymentservice.entity.PaymentStatus;
import com.ujjaval.ecommerce.paymentservice.repository.CustomerOrderRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.*;
import java.util.*;

import static com.ujjaval.ecommerce.paymentservice.service.Money.fromCents;

/** Sales figures for the admin dashboard, computed from stored orders. */
@Service
public class StatsService {

    private static final List<PaymentStatus> PAID =
            List.of(PaymentStatus.PAID, PaymentStatus.PARTIALLY_REFUNDED, PaymentStatus.REFUNDED);

    private final CustomerOrderRepository orders;

    public StatsService(CustomerOrderRepository orders) {
        this.orders = orders;
    }

    public SalesStats stats(int days, String timeZone) {
        int window = Math.max(1, Math.min(days, 365));
        ZoneId zone;
        try {
            zone = timeZone == null || timeZone.isBlank() ? ZoneOffset.UTC : ZoneId.of(timeZone);
        } catch (DateTimeException e) {
            zone = ZoneOffset.UTC;
        }
        LocalDate today = LocalDate.now(zone);
        LocalDate first = today.minusDays(window - 1L);
        Instant since = first.atStartOfDay(zone).toInstant();

        Map<LocalDate, long[]> byDay = new TreeMap<>();
        for (LocalDate d = first; !d.isAfter(today); d = d.plusDays(1)) {
            byDay.put(d, new long[2]);
        }
        long gross = 0;
        long refunded = 0;
        long count = 0;
        for (Object[] row : orders.paidOrderTotalsSince(since, PAID)) {
            Instant paidAt = (Instant) row[0];
            long total = ((Number) row[1]).longValue();
            long refund = ((Number) row[2]).longValue();
            gross += total;
            refunded += refund;
            count++;
            long[] day = byDay.get(LocalDate.ofInstant(paidAt, zone));
            if (day != null) {
                day[0]++;
                day[1] += total - refund;
            }
        }

        List<DailySales> daily = byDay.entrySet().stream()
                .map(e -> new DailySales(e.getKey(), e.getValue()[0], fromCents(e.getValue()[1]))).toList();
        List<TopProduct> top = orders.topProductsSince(since, PAID, FulfillmentStatus.CANCELLED, PageRequest.of(0, 5))
                .stream()
                .map(r -> new TopProduct((Long) r[0], (String) r[1], (String) r[2], ((Number) r[3]).longValue(),
                        fromCents(((Number) r[4]).longValue())))
                .toList();
        BigDecimal average = count == 0 ? BigDecimal.ZERO.setScale(2)
                : fromCents(gross).divide(BigDecimal.valueOf(count), 2, RoundingMode.HALF_UP);
        long awaiting = orders.countByPaymentStatusInAndFulfillmentStatusIn(
                List.of(PaymentStatus.PAID, PaymentStatus.PARTIALLY_REFUNDED, PaymentStatus.CASH_DUE),
                List.of(FulfillmentStatus.UNFULFILLED, FulfillmentStatus.PROCESSING));
        Object[] cash = orders.cashDueTotals(PaymentStatus.CASH_DUE, FulfillmentStatus.CANCELLED).getFirst();

        return new SalesStats(window, zone.getId(), count, fromCents(gross), fromCents(refunded),
                fromCents(gross - refunded), average, awaiting, orders.countByPaymentStatus(PaymentStatus.PAYMENT_FAILED),
                ((Number) cash[0]).longValue(), fromCents(((Number) cash[1]).longValue()), daily, top);
    }
}
