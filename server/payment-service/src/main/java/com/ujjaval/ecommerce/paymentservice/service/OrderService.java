package com.ujjaval.ecommerce.paymentservice.service;

import com.ujjaval.ecommerce.paymentservice.client.CatalogClient;
import com.ujjaval.ecommerce.paymentservice.client.CatalogClient.CatalogProduct;
import com.ujjaval.ecommerce.paymentservice.client.CatalogClient.ReserveOutcome;
import com.ujjaval.ecommerce.paymentservice.client.CatalogClient.StockLine;
import com.ujjaval.ecommerce.paymentservice.dto.OrderDtos.*;
import com.ujjaval.ecommerce.paymentservice.entity.*;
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
    /** Stripe refuses smaller charges (0.50 in USD and most currencies). */
    static final long MIN_CARD_CHARGE_CENTS = 50;

    private final CustomerOrderRepository orders;
    private final OrderRefundRepository refunds;
    private final CatalogClient catalog;
    private final PaymentGateway gateway;
    private final PaymentSync paymentSync;
    private final StockSyncService stockSync;
    private final OrderCancellation cancellation;
    private final CashOnDeliverySettings cod;
    private final DiscountService discounts;
    private final TransactionTemplate tx;
    private final String currency;

    public OrderService(CustomerOrderRepository orders, OrderRefundRepository refunds, CatalogClient catalog,
                        PaymentGateway gateway, PaymentSync paymentSync, StockSyncService stockSync,
                        OrderCancellation cancellation, CashOnDeliverySettings cod, DiscountService discounts,
                        TransactionTemplate tx,
                        @Value("${stripe.currency:usd}") String currency) {
        this.orders = orders;
        this.refunds = refunds;
        this.catalog = catalog;
        this.gateway = gateway;
        this.paymentSync = paymentSync;
        this.stockSync = stockSync;
        this.cancellation = cancellation;
        this.cod = cod;
        this.discounts = discounts;
        this.tx = tx;
        this.currency = currency.toLowerCase(Locale.ROOT);
    }

    public PaymentConfig config() {
        return new PaymentConfig(gateway.isConfigured(), gateway.publishableKey(), currency,
                Arrays.stream(ShippingOption.values())
                        .map(o -> new ShippingOptionView(o.name(), o.label(), fromCents(o.chargeCents()))).toList(),
                new CashOnDeliveryView(cod.enabled(), fromCents(cod.feeCents()),
                        cod.maxOrderCents() > 0 ? fromCents(cod.maxOrderCents()) : null));
    }

    /**
     * Prices the bag from the catalog (never from the browser), checks stock, stores a pending order and
     * opens a Stripe PaymentIntent for the server-computed total.
     */
    public CreatePaymentIntentResponse createPaymentIntent(CreatePaymentIntentRequest request, String username) {
        if (!gateway.isConfigured()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "Card payments are not set up on this store yet.");
        }
        CustomerOrder order = priceOrder(request, username);
        if (order.getTotalCents() < MIN_CARD_CHARGE_CENTS) {
            throw new ApiException(HttpStatus.CONFLICT, "Card payments need a total of at least "
                    + fromCents(MIN_CARD_CHARGE_CENTS) + " " + currency.toUpperCase(Locale.ROOT)
                    + ". Choose cash on delivery instead.");
        }
        order.setPaymentMethod(PaymentMethod.CARD);
        order.setPaymentStatus(PaymentStatus.PENDING_PAYMENT);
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
                fromCents(saved.getSubtotalCents()), fromCents(saved.getDiscountCents()),
                fromCents(saved.getDeliveryChargeCents()), fromCents(saved.getTotalCents()));
    }

    /**
     * Places a cash on delivery order for a signed-in customer. It is confirmed straight away and its stock is
     * taken now, because nothing else will hold the items until the courier delivers them.
     */
    public OrderView placeCashOrder(CreatePaymentIntentRequest request, String username) {
        if (!cod.enabled()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Cash on delivery is not offered on this store.");
        }
        if (username == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Sign in to pay with cash on delivery.");
        }
        long open = orders.countByUsernameAndPaymentStatusAndFulfillmentStatusIn(username, PaymentStatus.CASH_DUE,
                List.of(FulfillmentStatus.UNFULFILLED, FulfillmentStatus.PROCESSING, FulfillmentStatus.SHIPPED));
        if (open >= cod.maxOpenOrdersPerCustomer()) {
            throw new ApiException(HttpStatus.CONFLICT, "You already have " + open + " cash on delivery "
                    + (open == 1 ? "order" : "orders") + " on the way. Pay by card, or wait until one is delivered.");
        }

        CustomerOrder order = priceOrder(request, username);
        order.setPaymentMethod(PaymentMethod.CASH_ON_DELIVERY);
        order.setPaymentStatus(PaymentStatus.CASH_DUE);
        order.setPaymentFeeCents(cod.feeCents());
        order.setTotalCents(Math.addExact(order.getTotalCents(), cod.feeCents()));
        if (request.expectedTotal() != null && toCents(request.expectedTotal()) != order.getTotalCents()) {
            throw new ApiException(HttpStatus.CONFLICT, "Prices changed since you added these items. The total is now "
                    + fromCents(order.getTotalCents()) + " " + currency.toUpperCase(Locale.ROOT)
                    + ". Check your bag, then place the order again.");
        }
        if (cod.maxOrderCents() > 0 && order.getTotalCents() > cod.maxOrderCents()) {
            throw new ApiException(HttpStatus.CONFLICT, "Cash on delivery is available for orders up to "
                    + fromCents(cod.maxOrderCents()) + " " + currency.toUpperCase(Locale.ROOT) + ". Pay by card instead.");
        }
        CustomerOrder saved = orders.save(order);

        ReserveOutcome outcome = catalog.reserve(saved.stockReference(), saved.getItems().stream()
                .map(i -> new StockLine(i.getProductId(), i.getQuantity())).toList());
        switch (outcome) {
            case RESERVED -> {
                saved.setStockStatus(StockStatus.RESERVED);
                saved = orders.save(saved);
            }
            case SHORTAGE -> {
                orders.delete(saved);
                throw new ApiException(HttpStatus.CONFLICT,
                        "An item in your bag sold out while you were checking out. Review your bag and try again.");
            }
            case UNAVAILABLE -> {
                // The order stands; StockSyncService retries the reservation every minute.
            }
        }
        log.info("Cash on delivery order {} placed for {} cents", saved.getId(), saved.getTotalCents());
        return view(saved.getId());
    }

    /** Lets a signed-in customer cancel their own order before the store starts on it. */
    public OrderView cancelMine(Long id, String username) {
        CustomerOrder order = orders.findById(id)
                .filter(o -> username.equals(o.getUsername()))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Order not found."));
        if (!OrderCancellation.customerMayCancel(order)) {
            throw new ApiException(HttpStatus.CONFLICT, order.getFulfillmentStatus() == FulfillmentStatus.CANCELLED
                    ? "This order is already cancelled."
                    : "This order is already being prepared, so it can no longer be cancelled here. Contact the store.");
        }
        cancellation.cancel(id, "Cancelled by the customer", username);
        return view(id);
    }

    /** What a discount code would take off this bag, priced from the catalog. Nothing is saved. */
    public DiscountCheckResponse checkDiscount(DiscountCheckRequest request, String username) {
        Map<Long, Integer> quantities = quantities(request.items());
        Map<Long, CatalogProduct> products = catalog.lookup(quantities.keySet());
        long subtotal = 0;
        for (Map.Entry<Long, Integer> line : quantities.entrySet()) {
            CatalogProduct p = products.get(line.getKey());
            if (p != null && p.active() && p.price() != null && p.price().signum() > 0) {
                subtotal = Math.addExact(subtotal, Math.multiplyExact(toCents(p.price()), line.getValue()));
            }
        }
        DiscountService.Applied applied = discounts.apply(request.code(), subtotal, request.email(), username);
        return new DiscountCheckResponse(applied.code(), applied.label(), fromCents(subtotal),
                fromCents(applied.discountCents()));
    }

    private static Map<Long, Integer> quantities(List<CartItem> items) {
        Map<Long, Integer> quantities = new LinkedHashMap<>();
        items.forEach(i -> quantities.merge(i.productId(), i.quantity(), Integer::sum));
        quantities.forEach((id, qty) -> {
            if (qty > 10) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "At most 10 of each product can be ordered.");
            }
        });
        return quantities;
    }

    /** Builds an unsaved order priced from the catalog, after checking every item can be sold. */
    private CustomerOrder priceOrder(CreatePaymentIntentRequest request, String username) {
        ShippingOption shipping = ShippingOption.fromId(request.shippingOption())
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "Unknown delivery option."));

        Map<Long, Integer> quantities = quantities(request.items());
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
        long discount = 0;
        if (DiscountService.normalize(request.discountCode()) != null) {
            DiscountService.Applied applied = discounts.apply(request.discountCode(), subtotal,
                    order.getCustomerEmail(), username);
            order.setDiscount(applied.code(), applied.discountCents());
            discount = applied.discountCents();
        }
        order.setDeliveryChargeCents(shipping.chargeCents());
        order.setTotalCents(Math.addExact(subtotal - discount, shipping.chargeCents()));
        return order;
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
