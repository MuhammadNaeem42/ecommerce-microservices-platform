package com.dosh.ecommerce.paymentservice.service;

import com.dosh.ecommerce.paymentservice.entity.CustomerOrder;
import com.dosh.ecommerce.paymentservice.entity.FulfillmentStatus;
import com.dosh.ecommerce.paymentservice.entity.OrderItem;
import com.dosh.ecommerce.paymentservice.entity.PaymentStatus;
import com.dosh.ecommerce.paymentservice.exception.ApiException;
import com.dosh.ecommerce.paymentservice.repository.CustomerOrderRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static com.dosh.ecommerce.paymentservice.service.Money.fromCents;

/**
 * Orders as a CSV file for a spreadsheet: one row per order, or one row per item sold. UTF-8 with a byte order mark
 * and CRLF line ends, so Excel opens it with the right characters; amounts are plain numbers, times are in the
 * admin's time zone. Text that a spreadsheet would run as a formula (=, +, -, @) is prefixed with an apostrophe.
 */
@Service
public class OrderExport {

    public enum Kind { ORDERS, ITEMS }

    /** A file, its name and how many orders it holds. */
    public record Export(String filename, byte[] content, int orders) {
    }

    static final int MAX_ORDERS = 50_000;
    private static final int PAGE = 500;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ROOT);

    private static final List<String> ORDER_COLUMNS = List.of("Order", "Placed", "Payment status", "Fulfilment",
            "Payment method", "Customer", "Email", "Account", "Items", "Subtotal", "Discount code", "Discount",
            "Delivery", "Delivery charge", "Cash on delivery fee", "Total", "Refunded", "Net", "Currency",
            "Address line 1", "Address line 2", "City", "State", "ZIP code", "Phone", "Carrier", "Tracking number",
            "Paid", "Shipped", "Delivered", "Cancelled", "Cancel reason");
    private static final List<String> ITEM_COLUMNS = List.of("Order", "Placed", "Payment status", "Fulfilment",
            "Product ID", "Product", "Brand", "Colour and size", "Quantity", "Unit price", "Line total", "Currency");

    private final CustomerOrderRepository orders;
    private final TransactionTemplate readOnly;

    public OrderExport(CustomerOrderRepository orders, PlatformTransactionManager transactions) {
        this.orders = orders;
        this.readOnly = new TransactionTemplate(transactions);
        this.readOnly.setReadOnly(true);
    }

    /** from/to: days in the admin's time zone, both included; either may be left out. */
    public Export export(Kind kind, String q, PaymentStatus payment, FulfillmentStatus fulfillment, boolean includeUnpaid,
                         LocalDate from, LocalDate to, String timeZone) {
        ZoneId zone = zone(timeZone);
        if (from != null && to != null && from.isAfter(to)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "The start date is after the end date.");
        }
        Specification<CustomerOrder> spec = AdminOrderService.filter(q, payment, fulfillment, includeUnpaid);
        if (from != null) {
            Instant start = from.atStartOfDay(zone).toInstant();
            spec = spec.and((root, cq, cb) -> cb.greaterThanOrEqualTo(root.get("createdAt"), start));
        }
        if (to != null) {
            Instant end = to.plusDays(1).atStartOfDay(zone).toInstant();
            spec = spec.and((root, cq, cb) -> cb.lessThan(root.get("createdAt"), end));
        }

        StringBuilder csv = new StringBuilder("\uFEFF");
        row(csv, kind == Kind.ORDERS ? ORDER_COLUMNS : ITEM_COLUMNS);
        int count = 0;
        for (int page = 0; count < MAX_ORDERS; page++) {
            PageRequest request = PageRequest.of(page, PAGE, Sort.by(Sort.Order.asc("createdAt"), Sort.Order.asc("id")));
            Specification<CustomerOrder> finalSpec = spec;
            Page<CustomerOrder> batch = readOnly.execute(status -> {
                Page<CustomerOrder> result = orders.findAll(finalSpec, request);
                result.forEach(o -> o.getItems().size()); // loaded while the transaction is open
                return result;
            });
            for (CustomerOrder o : batch) {
                if (count++ >= MAX_ORDERS) {
                    break;
                }
                if (kind == Kind.ORDERS) {
                    row(csv, orderRow(o, zone));
                } else {
                    for (OrderItem item : o.getItems()) {
                        row(csv, itemRow(o, item, zone));
                    }
                }
            }
            if (batch.isLast()) {
                break;
            }
        }
        String name = (kind == Kind.ORDERS ? "orders" : "items-sold")
                + (from == null ? "" : "-from-" + from) + (to == null ? "" : "-to-" + to) + ".csv";
        return new Export(name, csv.toString().getBytes(StandardCharsets.UTF_8), Math.min(count, MAX_ORDERS));
    }

    private static ZoneId zone(String timeZone) {
        if (timeZone == null || timeZone.isBlank()) {
            return ZoneOffset.UTC;
        }
        try {
            return ZoneId.of(timeZone.trim());
        } catch (DateTimeException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Unknown time zone.");
        }
    }

    private static List<String> orderRow(CustomerOrder o, ZoneId zone) {
        int itemCount = o.getItems().stream().mapToInt(OrderItem::getQuantity).sum();
        List<String> r = new ArrayList<>();
        r.add(String.valueOf(o.getId()));
        r.add(time(o.getCreatedAt(), zone));
        r.add(words(o.getPaymentStatus().name()));
        r.add(words(o.getFulfillmentStatus().name()));
        r.add(words(o.getPaymentMethod().name()));
        r.add(text(join(o.getFirstName(), o.getLastName())));
        r.add(text(o.getCustomerEmail()));
        r.add(o.getUsername() == null ? "Guest" : text(o.getUsername()));
        r.add(String.valueOf(itemCount));
        r.add(amount(o.getSubtotalCents()));
        r.add(text(o.getDiscountCode()));
        r.add(amount(o.getDiscountCents()));
        r.add(text(o.getDeliveryType()));
        r.add(amount(o.getDeliveryChargeCents()));
        r.add(amount(o.getPaymentFeeCents()));
        r.add(amount(o.getTotalCents()));
        r.add(amount(o.getRefundedCents()));
        r.add(amount(o.getTotalCents() - o.getRefundedCents()));
        r.add(o.getCurrency() == null ? "" : o.getCurrency().toUpperCase(Locale.ROOT));
        r.add(text(o.getAddressLine1()));
        r.add(text(o.getAddressLine2()));
        r.add(text(o.getCity()));
        r.add(text(o.getStateCode()));
        r.add(text(o.getZipCode()));
        r.add(text(o.getPhoneNumber()));
        r.add(text(o.getCarrier()));
        r.add(text(o.getTrackingNumber()));
        r.add(time(o.getPaidAt(), zone));
        r.add(time(o.getShippedAt(), zone));
        r.add(time(o.getDeliveredAt(), zone));
        r.add(time(o.getCancelledAt(), zone));
        r.add(text(o.getCancelReason()));
        return r;
    }

    private static List<String> itemRow(CustomerOrder o, OrderItem i, ZoneId zone) {
        return List.of(String.valueOf(o.getId()), time(o.getCreatedAt(), zone), words(o.getPaymentStatus().name()),
                words(o.getFulfillmentStatus().name()), String.valueOf(i.getProductId()), text(i.getProductName()),
                text(i.getBrand()), text(i.getVariantLabel()), String.valueOf(i.getQuantity()),
                amount(i.getUnitPriceCents()), amount(i.getLineTotalCents()),
                o.getCurrency() == null ? "" : o.getCurrency().toUpperCase(Locale.ROOT));
    }

    private static void row(StringBuilder csv, List<String> cells) {
        for (int c = 0; c < cells.size(); c++) {
            if (c > 0) {
                csv.append(',');
            }
            csv.append(quote(cells.get(c)));
        }
        csv.append("\r\n");
    }

    static String quote(String cell) {
        if (cell == null || cell.isEmpty()) {
            return "";
        }
        boolean needs = cell.indexOf(',') >= 0 || cell.indexOf('"') >= 0 || cell.indexOf('\n') >= 0 || cell.indexOf('\r') >= 0;
        return needs ? "\"" + cell.replace("\"", "\"\"") + "\"" : cell;
    }

    /** Text from customers or admins: never a formula when the file is opened. */
    static String text(String value) {
        if (value == null) {
            return "";
        }
        String v = value.strip();
        return !v.isEmpty() && "=+-@\t\r".indexOf(v.charAt(0)) >= 0 ? "'" + v : v;
    }

    /** CASH_ON_DELIVERY → "Cash on delivery". */
    static String words(String constant) {
        String lower = constant.toLowerCase(Locale.ROOT).replace('_', ' ');
        return Character.toUpperCase(lower.charAt(0)) + lower.substring(1);
    }

    private static String amount(long cents) {
        return fromCents(cents).toPlainString();
    }

    private static String time(Instant at, ZoneId zone) {
        return at == null ? "" : TIME.format(at.atZone(zone));
    }

    private static String join(String first, String last) {
        return ((first == null ? "" : first.strip()) + " " + (last == null ? "" : last.strip())).strip();
    }
}
