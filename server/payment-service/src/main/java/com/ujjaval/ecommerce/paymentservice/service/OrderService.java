package com.ujjaval.ecommerce.paymentservice.service;

import com.ujjaval.ecommerce.paymentservice.client.CatalogClient;
import com.ujjaval.ecommerce.paymentservice.client.CatalogClient.CatalogProduct;
import com.ujjaval.ecommerce.paymentservice.dto.OrderDtos.*;
import com.ujjaval.ecommerce.paymentservice.entity.CustomerOrder;
import com.ujjaval.ecommerce.paymentservice.entity.OrderItem;
import com.ujjaval.ecommerce.paymentservice.entity.PaymentStatus;
import com.ujjaval.ecommerce.paymentservice.exception.ApiException;
import com.ujjaval.ecommerce.paymentservice.gateway.PaymentGateway;
import com.ujjaval.ecommerce.paymentservice.gateway.PaymentGateway.PaymentIntentCommand;
import com.ujjaval.ecommerce.paymentservice.gateway.PaymentGateway.PaymentIntentDetails;
import com.ujjaval.ecommerce.paymentservice.gateway.PaymentGateway.WebhookEvent;
import com.ujjaval.ecommerce.paymentservice.repository.CustomerOrderRepository;
import com.ujjaval.ecommerce.paymentservice.repository.OrderRefundRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.*;

import static com.ujjaval.ecommerce.paymentservice.service.Money.fromCents;
import static com.ujjaval.ecommerce.paymentservice.service.Money.toCents;

/** Checkout and the customer's own orders. */
@Service
public class OrderService {

    private static final Logger log = LoggerFactory.getLogger(OrderService.class);

    private final CustomerOrderRepository orders;
    private final OrderRefundRepository refunds;
    private final CatalogClient catalog;
    private final PaymentGateway gateway;
    private final PaymentSync paymentSync;
    private final StockSyncService stockSync;
    private final TransactionTemplate tx;
    private final String currency;

    public OrderService(CustomerOrderRepository orders, OrderRefundRepository refunds, CatalogClient catalog,
                        PaymentGateway gateway, PaymentSync paymentSync, StockSyncService stockSync,
                        TransactionTemplate tx, @Value("${stripe.currency:usd}") String currency) {
        this.orders = orders;
        this.refunds = refunds;
        this.catalog = catalog;
        this.gateway = gateway;
        this.paymentSync = paymentSync;
        this.stockSync = stockSync;
        this.tx = tx;
        this.currency = currency.toLowerCase(Locale.ROOT);
    }

    public PaymentConfig config() {
        return new PaymentConfig(gateway.isConfigured(), gateway.publishableKey(), currency,
                Arrays.stream(ShippingOption.values())
                        .map(o -> new ShippingOptionView(o.name(), o.label(), fromCents(o.chargeCents()))).toList());
    }

    /**
     * Prices the bag from the catalog (never from the browser), checks stock, stores a pending order and
     * opens a Stripe PaymentIntent for the server-computed total.
     */
    public CreatePaymentIntentResponse createPaymentIntent(CreatePaymentIntentRequest request, String username) {
        if (!gateway.isConfigured()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "Card payments are not set up on this store yet.");
        }
        ShippingOption shipping = ShippingOption.fromId(request.shippingOption())
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "Unknown delivery option."));

        Map<Long, Integer> quantities = new LinkedHashMap<>();
        request.items().forEach(i -> quantities.merge(i.productId(), i.quantity(), Integer::sum));
        quantities.forEach((id, qty) -> {
            if (qty > 10) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "At most 10 of each product can be ordered.");
            }
        });

        Map<Long, CatalogProduct> products = catalog.lookup(quantities.keySet());
        Map<String, String> problems = new LinkedHashMap<>();
        quantities.forEach((id, qty) -> {
            CatalogProduct p = products.get(id);
            if (p == null || !p.active()) {
                problems.put(String.valueOf(id), (p == null ? "This product" : p.name()) + " is no longer available.");
            } else if (p.stock() < qty) {
                problems.put(String.valueOf(id), p.stock() == 0 ? p.name() + " is sold out."
                        : "Only " + p.stock() + " of " + p.name() + " left.");
            } else if (p.price() == null || p.price().signum() <= 0) {
                problems.put(String.valueOf(id), p.name() + " cannot be sold right now.");
            }
        });
        if (!problems.isEmpty()) {
            throw new ApiException(HttpStatus.CONFLICT, problems.values().iterator().next(), problems);
        }

        ShippingAddress a = request.shippingAddress();
        CustomerOrder order = new CustomerOrder();
        order.setPaymentStatus(PaymentStatus.PENDING_PAYMENT);
        order.setUsername(username);
        order.setCustomerEmail(a.email().trim().toLowerCase(Locale.ROOT));
        order.setFirstName(a.firstName().trim());
        order.setLastName(a.lastName().trim());
        order.setAddressLine1(a.addressLine1().trim());
        order.setAddressLine2(a.addressLine2() == null || a.addressLine2().isBlank() ? null : a.addressLine2().trim());
        order.setCity(a.city().trim());
        order.setStateCode(a.stateCode());
        order.setZipCode(a.zipCode());
        order.setPhoneNumber(a.phoneNumber().replaceAll("[^0-9]", ""));
        order.setShippingOption(shipping.name());
        order.setDeliveryType(shipping.label());
        order.setCurrency(currency);

        long subtotal = 0;
        for (Map.Entry<Long, Integer> line : quantities.entrySet()) {
            CatalogProduct p = products.get(line.getKey());
            OrderItem item = new OrderItem();
            item.setProductId(p.id());
            item.setProductName(p.name());
            item.setBrand(p.brand());
            item.setImageUrl(p.imageUrl());
            item.setUnitPriceCents(toCents(p.price()));
            item.setQuantity(line.getValue());
            order.addItem(item);
            subtotal = Math.addExact(subtotal, item.getLineTotalCents());
        }
        order.setSubtotalCents(subtotal);
        order.setDeliveryChargeCents(shipping.chargeCents());
        order.setTotalCents(Math.addExact(subtotal, shipping.chargeCents()));
        CustomerOrder saved = orders.save(order);

        PaymentIntentDetails intent;
        try {
            intent = gateway.createPaymentIntent(new PaymentIntentCommand(saved.getId(), saved.getTotalCents(), currency,
                    saved.getCustomerEmail(), saved.getFirstName() + " " + saved.getLastName(), saved.getPhoneNumber(),
                    saved.getAddressLine1(), saved.getAddressLine2(), saved.getCity(), saved.getStateCode(),
                    saved.getZipCode()));
        } catch (ApiException e) {
            saved.setPaymentStatus(PaymentStatus.PAYMENT_FAILED);
            saved.setFailureReason(PaymentSync.truncate(e.getMessage()));
            orders.save(saved);
            throw e;
        }
        saved.setPaymentIntentId(intent.id());
        saved = orders.save(saved);
        log.info("Order {} created for {} cents, PaymentIntent {}", saved.getId(), saved.getTotalCents(), intent.id());
        return new CreatePaymentIntentResponse(saved.getId(), intent.id(), intent.clientSecret(), currency,
                fromCents(saved.getSubtotalCents()), fromCents(saved.getDeliveryChargeCents()),
                fromCents(saved.getTotalCents()));
    }

    /** Called by the browser after Stripe.js confirmed the card; the order is updated from Stripe's own data. */
    public OrderView confirmPayment(ConfirmPaymentRequest request) {
        CustomerOrder order = orders.findById(request.orderId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Order not found."));
        if (order.getPaymentIntentId() == null || !order.getPaymentIntentId().equals(request.paymentIntentId())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Payment does not belong to this order.");
        }
        syncFromStripe(order.getId());
        stockSync.ensureReserved(order.getId());
        return view(order.getId());
    }

    /** Handles a verified Stripe webhook. Events for unknown payments are ignored. */
    public void handleWebhook(WebhookEvent event) {
        String type = event.type() == null ? "" : event.type();
        if (event.paymentIntentId() == null
                || !(type.startsWith("payment_intent.") || type.startsWith("charge.") || type.startsWith("refund."))) {
            return;
        }
        orders.findByPaymentIntentId(event.paymentIntentId()).ifPresent(order -> {
            syncFromStripe(order.getId());
            stockSync.ensureReserved(order.getId());
        });
    }

    public List<OrderView> ordersFor(String username) {
        return orders.findByUsernameOrderByCreatedAtDesc(username).stream()
                .filter(o -> o.getPaymentStatus() != PaymentStatus.PENDING_PAYMENT || o.getPaymentIntentId() != null)
                .map(o -> OrderViews.view(o, refunds.findByOrderIdOrderByIdAsc(o.getId())))
                .toList();
    }

    public OrderView orderFor(Long id, String username) {
        return orders.findById(id)
                .filter(o -> username.equals(o.getUsername()))
                .map(o -> OrderViews.view(o, refunds.findByOrderIdOrderByIdAsc(o.getId())))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Order not found."));
    }

    private void syncFromStripe(Long orderId) {
        String intentId = orders.findById(orderId).orElseThrow().getPaymentIntentId();
        // Read Stripe first, outside the transaction, and re-read the intent rather than trusting the event body.
        PaymentIntentDetails intent = gateway.retrievePaymentIntent(intentId);
        for (int attempt = 0; ; attempt++) {
            try {
                tx.executeWithoutResult(status -> paymentSync.apply(orders.findById(orderId).orElseThrow(), intent));
                return;
            } catch (ObjectOptimisticLockingFailureException e) {
                // The webhook and the browser confirmed at the same moment; apply again on fresh data.
                if (attempt == 2) {
                    throw e;
                }
            }
        }
    }

    private OrderView view(Long orderId) {
        CustomerOrder order = orders.findById(orderId).orElseThrow();
        return OrderViews.view(order, refunds.findByOrderIdOrderByIdAsc(orderId));
    }
}
