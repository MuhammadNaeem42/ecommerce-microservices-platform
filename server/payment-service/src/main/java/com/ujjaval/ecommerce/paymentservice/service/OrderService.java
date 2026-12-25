package com.ujjaval.ecommerce.paymentservice.service;

import com.ujjaval.ecommerce.paymentservice.client.ProductCatalogClient;
import com.ujjaval.ecommerce.paymentservice.dao.CustomerOrderRepository;
import com.ujjaval.ecommerce.paymentservice.dto.*;
import com.ujjaval.ecommerce.paymentservice.entity.CustomerOrder;
import com.ujjaval.ecommerce.paymentservice.entity.OrderItem;
import com.ujjaval.ecommerce.paymentservice.entity.OrderStatus;
import com.ujjaval.ecommerce.paymentservice.exception.ApiException;
import com.ujjaval.ecommerce.paymentservice.model.ShippingOption;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class OrderService {

    private static final Logger log = LoggerFactory.getLogger(OrderService.class);

    private static final int MAX_QUANTITY_PER_PRODUCT = 10;

    private final CustomerOrderRepository orderRepository;
    private final ProductCatalogClient catalogClient;
    private final PaymentGateway paymentGateway;
    private final String currency;

    public OrderService(CustomerOrderRepository orderRepository,
                        ProductCatalogClient catalogClient,
                        PaymentGateway paymentGateway,
                        @Value("${stripe.currency:usd}") String currency) {
        this.orderRepository = orderRepository;
        this.catalogClient = catalogClient;
        this.paymentGateway = paymentGateway;
        this.currency = currency.toLowerCase(Locale.ROOT);
    }

    /**
     * Prices the cart from the catalog, stores a pending order and opens a Stripe PaymentIntent for the
     * server-computed total. The browser then confirms the card payment against the returned client secret.
     */
    public CreatePaymentIntentResponse createPaymentIntent(CreatePaymentIntentRequest request, String username) {
        if (!paymentGateway.isConfigured()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Payments are not configured on the server (STRIPE_SECRET_KEY is missing).");
        }

        ShippingOption shippingOption = ShippingOption.fromKey(request.getShippingOption())
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST,
                        "Unknown shipping option: " + request.getShippingOption()));

        // Merge duplicate lines for the same product.
        Map<Integer, Integer> quantities = new LinkedHashMap<>();
        for (CartItem item : request.getItems()) {
            quantities.merge(item.getProductId(), item.getQuantity(), Integer::sum);
        }
        quantities.forEach((id, qty) -> {
            if (qty > MAX_QUANTITY_PER_PRODUCT) {
                throw new ApiException(HttpStatus.BAD_REQUEST,
                        "At most " + MAX_QUANTITY_PER_PRODUCT + " units of product " + id + " can be ordered.");
            }
        });

        Map<Integer, CatalogProduct> products = catalogClient.findByIds(quantities.keySet());
        List<Integer> missing = quantities.keySet().stream()
                .filter(id -> !products.containsKey(id))
                .collect(Collectors.toList());
        if (!missing.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "These products no longer exist: " + missing);
        }

        ShippingAddress address = request.getShippingAddress();
        CustomerOrder order = new CustomerOrder();
        order.setStatus(OrderStatus.PENDING_PAYMENT);
        order.setUsername(username);
        order.setCustomerEmail(address.getEmail().trim().toLowerCase(Locale.ROOT));
        order.setFirstName(address.getFirstName().trim());
        order.setLastName(address.getLastName().trim());
        order.setAddressLine1(address.getAddressLine1().trim());
        order.setAddressLine2(blankToNull(address.getAddressLine2()));
        order.setCity(address.getCity().trim());
        order.setStateCode(address.getStateCode());
        order.setZipCode(address.getZipCode());
        order.setPhoneNumber(address.getPhoneNumber().replaceAll("[^0-9]", ""));
        order.setShippingOption(shippingOption.name());
        order.setDeliveryType(shippingOption.getLabel());
        order.setCurrency(currency);

        long subtotal = 0;
        for (Map.Entry<Integer, Integer> entry : quantities.entrySet()) {
            CatalogProduct product = products.get(entry.getKey());
            long unitPrice = toCents(product.getPrice(), product.getId());

            OrderItem item = new OrderItem();
            item.setProductId(product.getId());
            item.setProductName(product.getName());
            item.setBrand(product.brandName());
            item.setImageURL(product.getImageURL());
            item.setUnitPriceCents(unitPrice);
            item.setQuantity(entry.getValue());
            order.addItem(item);

            subtotal = Math.addExact(subtotal, item.getLineTotalCents());
        }
        order.setSubtotalCents(subtotal);
        order.setDeliveryChargeCents(shippingOption.getChargeCents());
        order.setTotalCents(Math.addExact(subtotal, shippingOption.getChargeCents()));

        order = orderRepository.save(order);

        PaymentIntentDetails intent;
        try {
            intent = paymentGateway.createPaymentIntent(PaymentIntentCommand.builder()
                    .orderId(order.getId())
                    .amountCents(order.getTotalCents())
                    .currency(currency)
                    .receiptEmail(order.getCustomerEmail())
                    .shippingName(order.getFirstName() + " " + order.getLastName())
                    .shippingPhone(order.getPhoneNumber())
                    .line1(order.getAddressLine1())
                    .line2(order.getAddressLine2())
                    .city(order.getCity())
                    .state(order.getStateCode())
                    .postalCode(order.getZipCode())
                    .build());
        } catch (ApiException e) {
            order.setStatus(OrderStatus.PAYMENT_FAILED);
            order.setFailureReason(truncate(e.getMessage()));
            orderRepository.save(order);
            throw e;
        }

        order.setPaymentIntentId(intent.getId());
        order = orderRepository.save(order);
        log.info("Order {} created for {} cents, PaymentIntent {}", order.getId(), order.getTotalCents(), intent.getId());

        return new CreatePaymentIntentResponse(order.getId(), intent.getId(), intent.getClientSecret(), currency,
                fromCents(order.getSubtotalCents()), fromCents(order.getDeliveryChargeCents()),
                fromCents(order.getTotalCents()));
    }

    /**
     * Called by the browser after Stripe.js confirmed the card. The order is only marked paid once Stripe
     * itself reports the PaymentIntent as succeeded for the exact amount of the order.
     */
    @Transactional
    public OrderResponse confirmPayment(ConfirmPaymentRequest request) {
        CustomerOrder order = orderRepository.findById(request.getOrderId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Order not found."));

        if (order.getPaymentIntentId() == null || !order.getPaymentIntentId().equals(request.getPaymentIntentId())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Payment does not belong to this order.");
        }

        if (order.getStatus() != OrderStatus.PAID) {
            applyPaymentIntent(order, paymentGateway.retrievePaymentIntent(order.getPaymentIntentId()));
        }
        return toResponse(order);
    }

    /** Handles a verified Stripe webhook event. Unknown events and unknown intents are ignored. */
    @Transactional
    public void handleWebhook(WebhookEvent event) {
        if (event.getPaymentIntentId() == null || !event.getType().startsWith("payment_intent.")) {
            return;
        }
        orderRepository.findByPaymentIntentId(event.getPaymentIntentId()).ifPresent(order -> {
            if (order.getStatus() != OrderStatus.PAID) {
                // Re-read the intent instead of trusting the event body, so ordering of events does not matter.
                applyPaymentIntent(order, paymentGateway.retrievePaymentIntent(order.getPaymentIntentId()));
            }
        });
    }

    @Transactional(readOnly = true)
    public List<OrderResponse> findOrdersForUser(String username) {
        return orderRepository.findByUsernameOrderByCreatedAtDesc(username).stream()
                .map(this::toResponse)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public OrderResponse findOrderForUser(Long orderId, String username) {
        return orderRepository.findById(orderId)
                .filter(o -> username.equals(o.getUsername()))
                .map(this::toResponse)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Order not found."));
    }

    void applyPaymentIntent(CustomerOrder order, PaymentIntentDetails intent) {
        if (!intent.getId().equals(order.getPaymentIntentId())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Payment does not belong to this order.");
        }

        String status = intent.getStatus();
        if ("succeeded".equals(status)) {
            boolean amountMatches = intent.getAmount() != null && intent.getAmount() == order.getTotalCents()
                    && order.getCurrency().equalsIgnoreCase(intent.getCurrency());
            boolean orderMatches = intent.getOrderIdMetadata() == null
                    || intent.getOrderIdMetadata().equals(String.valueOf(order.getId()));
            if (!amountMatches || !orderMatches) {
                log.error("PaymentIntent {} does not match order {} (amount {} {} vs {} {})", intent.getId(),
                        order.getId(), intent.getAmount(), intent.getCurrency(), order.getTotalCents(), order.getCurrency());
                order.setStatus(OrderStatus.PAYMENT_FAILED);
                order.setFailureReason("Paid amount does not match the order total. Please contact support.");
                orderRepository.save(order);
                return;
            }

            order.setStatus(OrderStatus.PAID);
            order.setPaidAt(Instant.now());
            order.setFailureReason(null);
            order.setChargeId(intent.getChargeId());
            order.setBalanceTransactionId(intent.getBalanceTransactionId());
            order.setReceiptUrl(intent.getReceiptUrl());
            order.setCardBrand(intent.getCardBrand());
            order.setCardLast4(intent.getCardLast4());
            order.setCardExpMonth(intent.getCardExpMonth());
            order.setCardExpYear(intent.getCardExpYear());
            orderRepository.save(order);
            log.info("Order {} paid, charge {}", order.getId(), intent.getChargeId());
        } else if ("canceled".equals(status)
                || ("requires_payment_method".equals(status) && intent.getLastErrorMessage() != null)) {
            // A declined card leaves the intent in requires_payment_method with an error; the customer may
            // retry with another card, which can still move this order to PAID later.
            order.setStatus(OrderStatus.PAYMENT_FAILED);
            order.setFailureReason(truncate(intent.getLastErrorMessage() != null
                    ? intent.getLastErrorMessage() : "The payment was cancelled."));
            orderRepository.save(order);
        }
        // processing / requires_action / requires_confirmation: still in flight, keep PENDING_PAYMENT.
    }

    OrderResponse toResponse(CustomerOrder o) {
        List<OrderResponse.Item> items = o.getItems().stream()
                .map(i -> OrderResponse.Item.builder()
                        .productId(i.getProductId())
                        .productName(i.getProductName())
                        .brand(i.getBrand())
                        .imageURL(i.getImageURL())
                        .unitPrice(fromCents(i.getUnitPriceCents()))
                        .quantity(i.getQuantity())
                        .lineTotal(fromCents(i.getLineTotalCents()))
                        .build())
                .collect(Collectors.toList());

        OrderResponse.Card card = o.getCardLast4() == null ? null : OrderResponse.Card.builder()
                .brand(o.getCardBrand())
                .last4(o.getCardLast4())
                .expMonth(o.getCardExpMonth())
                .expYear(o.getCardExpYear())
                .build();

        return OrderResponse.builder()
                .orderId(o.getId())
                .status(o.getStatus().name())
                .paymentFailed(o.getStatus() == OrderStatus.PAYMENT_FAILED)
                .failureReason(o.getFailureReason())
                .email(o.getCustomerEmail())
                .shippingAddress(new ShippingAddress(o.getFirstName(), o.getLastName(), o.getCustomerEmail(),
                        o.getAddressLine1(), o.getAddressLine2(), o.getCity(), o.getStateCode(), o.getZipCode(),
                        o.getPhoneNumber()))
                .shippingOption(o.getShippingOption())
                .deliveryType(o.getDeliveryType())
                .items(items)
                .subtotal(fromCents(o.getSubtotalCents()))
                .deliveryCharge(fromCents(o.getDeliveryChargeCents()))
                .total(fromCents(o.getTotalCents()))
                .currency(o.getCurrency())
                .chargeId(o.getChargeId())
                .receiptUrl(o.getReceiptUrl())
                .card(card)
                .createdAt(o.getCreatedAt())
                .paidAt(o.getPaidAt())
                .build();
    }

    static long toCents(BigDecimal price, int productId) {
        if (price == null || price.signum() <= 0) {
            throw new ApiException(HttpStatus.CONFLICT, "Product " + productId + " has no valid price.");
        }
        return price.setScale(2, RoundingMode.HALF_UP).movePointRight(2).longValueExact();
    }

    static BigDecimal fromCents(long cents) {
        return BigDecimal.valueOf(cents, 2);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static String truncate(String s) {
        return s == null || s.length() <= 500 ? s : s.substring(0, 500);
    }
}
