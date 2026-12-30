package com.dosh.ecommerce.paymentservice.service;

import com.dosh.ecommerce.paymentservice.client.CatalogClient;
import com.dosh.ecommerce.paymentservice.client.CatalogClient.CatalogProduct;
import com.dosh.ecommerce.paymentservice.client.CatalogClient.ReserveOutcome;
import com.dosh.ecommerce.paymentservice.client.CatalogClient.StockLine;
import com.dosh.ecommerce.paymentservice.client.DiscountClient;
import com.dosh.ecommerce.paymentservice.dto.OrderDtos.*;
import com.dosh.ecommerce.paymentservice.entity.*;
import com.dosh.ecommerce.paymentservice.exception.ApiException;
import com.dosh.ecommerce.paymentservice.gateway.PaymentGateway;
import com.dosh.ecommerce.paymentservice.gateway.PaymentGateway.PaymentIntentCommand;
import com.dosh.ecommerce.paymentservice.gateway.PaymentGateway.PaymentIntentDetails;
import com.dosh.ecommerce.paymentservice.gateway.PaymentGateway.WebhookEvent;
import com.dosh.ecommerce.paymentservice.repository.CustomerOrderRepository;
import com.dosh.ecommerce.paymentservice.repository.OrderRefundRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.*;
import java.util.stream.Collectors;

import static com.dosh.ecommerce.paymentservice.service.Money.fromCents;
import static com.dosh.ecommerce.paymentservice.service.Money.toCents;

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
    private final DiscountClient discounts;
    private final TransactionTemplate tx;
    private final String currency;

    public OrderService(CustomerOrderRepository orders, OrderRefundRepository refunds, CatalogClient catalog,
                        PaymentGateway gateway, PaymentSync paymentSync, StockSyncService stockSync,
                        OrderCancellation cancellation, CashOnDeliverySettings cod, DiscountClient discounts,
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
        CustomerOrder saved = takeDiscount(orders.save(order));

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
        CustomerOrder saved = takeDiscount(orders.save(order));

        ReserveOutcome outcome = catalog.reserve(saved.stockReference(), saved.getItems().stream()
                .map(i -> new StockLine(i.getProductId(), i.getVariantId(), i.getQuantity())).toList());
        switch (outcome) {
            case RESERVED -> {
                saved.setStockStatus(StockStatus.RESERVED);
                saved = orders.save(saved);
            }
            case SHORTAGE -> {
                orders.delete(saved);
                if (saved.getDiscountCode() != null) {
                    discounts.release(saved.stockReference()); // if this fails, the hold runs out by itself
                }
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

    /**
     * Takes one use of the order's discount code from discount-service, held until OrderEvents confirms it (placed
     * or paid) or gives it back (cancelled). If the code cannot be used after all, the order is dropped.
     */
    private CustomerOrder takeDiscount(CustomerOrder order) {
        if (order.getDiscountCode() == null) {
            return order;
        }
        DiscountClient.Quote taken;
        try {
            taken = discounts.redeem(order.stockReference(), order.getDiscountCode(), order.getSubtotalCents(),
                    order.getCustomerEmail(), order.getUsername());
        } catch (ApiException e) {
            orders.delete(order);
            throw e;
        }
        if (taken.discountCents() != order.getDiscountCents()) {
            // the code was changed by an admin between pricing and now
            discounts.release(order.stockReference());
            orders.delete(order);
            String reason = "This code changed while you were checking out. Apply it again to see the new total.";
            throw new ApiException(HttpStatus.CONFLICT, reason, Map.of("discountCode", reason));
        }
        order.setPublishedDiscountState(OrderEvents.HELD);
        return orders.save(order);
    }

    /** A line of the bag: a product, or one colour/size of it. */
    private record Line(Long productId, Long variantId) {
        String key() {
            return variantId == null ? String.valueOf(productId) : productId + ":" + variantId;
        }
    }

    private static Map<Line, Integer> quantities(List<CartItem> items) {
        Map<Line, Integer> quantities = new LinkedHashMap<>();
        items.forEach(i -> quantities.merge(new Line(i.productId(), i.variantId()), i.quantity(), Integer::sum));
        quantities.forEach((line, qty) -> {
            if (qty > 10) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "At most 10 of each product can be ordered.");
            }
        });
        return quantities;
    }

    /** Why a line cannot be sold as it is, or null if it can. */
    private static String problem(CatalogProduct p, Line line, int qty) {
        if (p == null || !p.active()) {
            return (p == null ? "This product" : p.name()) + " is no longer available.";
        }
        if (p.price() == null || p.price().signum() <= 0) {
            return p.name() + " cannot be sold right now.";
        }
        if (p.variants().isEmpty()) {
            if (line.variantId() != null) {
                return p.name() + " has changed. Remove it from your bag and add it again.";
            }
            return p.stock() >= qty ? null
                    : p.stock() == 0 ? p.name() + " is sold out." : "Only " + p.stock() + " of " + p.name() + " left.";
        }
        if (line.variantId() == null) {
            boolean sized = p.variants().stream().anyMatch(v -> v.size() != null);
            return "Choose a " + (sized ? "size" : "colour") + " for " + p.name() + ".";
        }
        CatalogClient.CatalogVariant v = p.variant(line.variantId()).orElse(null);
        if (v == null) {
            return p.name() + " is no longer sold in the option you chose. Choose another.";
        }
        String name = p.name() + " (" + v.label() + ")";
        return v.stock() >= qty ? null
                : v.stock() == 0 ? name + " is sold out." : "Only " + v.stock() + " of " + name + " left.";
    }

    /** Builds an unsaved order priced from the catalog, after checking every item can be sold. */
    private CustomerOrder priceOrder(CreatePaymentIntentRequest request, String username) {
        ShippingOption shipping = ShippingOption.fromId(request.shippingOption())
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "Unknown delivery option."));

        Map<Line, Integer> quantities = quantities(request.items());
        Map<Long, CatalogProduct> products = catalog.lookup(
                quantities.keySet().stream().map(Line::productId).collect(Collectors.toCollection(LinkedHashSet::new)));
        Map<String, String> problems = new LinkedHashMap<>();
        quantities.forEach((line, qty) -> {
            String problem = problem(products.get(line.productId()), line, qty);
            if (problem != null) {
                problems.put(line.key(), problem);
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

        // one package per seller: the store's own items first, then the shops by name
        Map<Long, CatalogClient.CatalogSeller> sellers = new HashMap<>();
        quantities.keySet().forEach(line -> {
            CatalogClient.CatalogSeller seller = products.get(line.productId()).seller();
            sellers.put(seller == null ? null : seller.id(), seller);
        });
        Map<Long, SubOrder> packages = new LinkedHashMap<>();
        sellers.values().stream()
                .sorted(Comparator.comparing((CatalogClient.CatalogSeller seller) -> seller != null)
                        .thenComparing(seller -> seller == null ? "" : seller.name(), String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(seller -> seller == null ? 0L : seller.id()))
                .forEach(seller -> {
                    SubOrder sub = seller == null ? new SubOrder(packages.size() + 1, null, null, null)
                            : new SubOrder(packages.size() + 1, seller.id(), seller.name(), seller.slug());
                    packages.put(seller == null ? null : seller.id(), sub);
                    order.addSubOrder(sub);
                });

        long subtotal = 0;
        for (Map.Entry<Line, Integer> line : quantities.entrySet()) {
            CatalogProduct p = products.get(line.getKey().productId());
            OrderItem item = new OrderItem();
            SubOrder sub = packages.get(p.seller() == null ? null : p.seller().id());
            item.setSubOrder(sub);
            item.setProductId(p.id());
            p.variant(line.getKey().variantId()).ifPresent(v -> {
                item.setVariantId(v.id());
                item.setColor(v.color());
                item.setSize(v.size());
            });
            item.setProductName(p.name());
            if (p.category() != null) {
                item.setCategory(p.category().id(), p.category().name());
            }
            item.setBrand(p.brand());
            item.setImageUrl(p.imageUrl());
            item.setUnitPriceCents(toCents(p.price()));
            item.setQuantity(line.getValue());
            order.addItem(item);
            subtotal = Math.addExact(subtotal, item.getLineTotalCents());
            sub.setSubtotalCents(Math.addExact(sub.getSubtotalCents(), item.getLineTotalCents()));
        }
        order.setSubtotalCents(subtotal);
        long discount = 0;
        String code = DiscountClient.normalize(request.discountCode());
        if (code != null) {
            DiscountClient.Quote quote = discounts.quote(code, subtotal, order.getCustomerEmail(), username);
            discount = Math.min(Math.max(quote.discountCents(), 0), subtotal);
            order.setDiscount(quote.code(), discount);
        }
        // the discount is shared between the packages by value, so a rejected package gives back its own share
        List<SubOrder> subs = order.getSubOrders();
        long[] shares = Money.split(discount, subs.stream().mapToLong(SubOrder::getSubtotalCents).toArray());
        for (int i = 0; i < subs.size(); i++) {
            subs.get(i).setDiscountCents(shares[i]);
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
