package com.dosh.ecommerce.notificationservice;

import com.dosh.ecommerce.notificationservice.entity.EmailKind;
import com.dosh.ecommerce.notificationservice.entity.EmailMessage;
import com.dosh.ecommerce.notificationservice.entity.EmailStatus;
import com.dosh.ecommerce.notificationservice.mail.MailTransport;
import com.dosh.ecommerce.notificationservice.repository.EmailMessageRepository;
import com.dosh.ecommerce.notificationservice.service.EmailOutbox;
import com.jayway.jsonpath.JsonPath;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class NotificationApiTest {

    private static final String SECRET = "unit-test-secret-unit-test-secret";

    @Autowired private MockMvc mvc;
    @Autowired private EmailMessageRepository emails;
    @Autowired private EmailOutbox outbox;
    @MockitoBean private MailTransport transport;

    @BeforeEach
    void setUp() {
        emails.deleteAll();
        reset(transport);
        when(transport.isConfigured()).thenReturn(true);
        when(transport.from()).thenReturn("shop@example.test");
    }

    private static String token(String role) {
        return Jwts.builder().subject("boss").claim("roles", List.of(role))
                .expiration(new Date(System.currentTimeMillis() + 3_600_000))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8))).compact();
    }

    private ResultActions internal(String path, String json) throws Exception {
        return mvc.perform(post(path).header("X-Internal-Api-Key", "internal-test-key")
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private static String orderEmail(String key, String event, String extra) {
        return """
                {"key":"%s","to":"Jane@Example.com","event":"%s","order":{"orderId":12,"firstName":"Jane <b>","lastName":"Doe",
                 "signedIn":true,"paymentMethod":"CASH_ON_DELIVERY",
                 "items":[{"name":"Linen dress","brand":"Acme","option":"Black, M","quantity":2,"unitPrice":20.00,"lineTotal":40.00}],
                 "subtotal":40.00,"discountCode":"SAVE5","discount":5.00,"deliveryType":"Standard delivery","deliveryCharge":5.00,
                 "paymentFee":2.50,"total":42.50,"refunded":0,"currency":"usd",
                 "address":{"line1":"1 Main St","city":"Austin","state":"TX","zip":"73301"}%s}}
                """.formatted(key, event, extra);
    }

    @Test
    void orderEmailsAreQueuedOnceRenderedAndSent() throws Exception {
        mvc.perform(post("/internal/emails/order").contentType(MediaType.APPLICATION_JSON).content(orderEmail("order-12:PLACED", "PLACED", "")))
                .andExpect(status().isUnauthorized());

        String first = internal("/internal/emails/order", orderEmail("order-12:PLACED", "PLACED", ""))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.duplicate").value(false))
                .andReturn().getResponse().getContentAsString();
        // the caller retried: same email, not a second one
        internal("/internal/emails/order", orderEmail("order-12:PLACED", "PLACED", ""))
                .andExpect(jsonPath("$.duplicate").value(true))
                .andExpect(jsonPath("$.id").value((Integer) JsonPath.read(first, "$.id")));
        assertThat(emails.count()).isEqualTo(1);

        EmailMessage m = emails.findAll().getFirst();
        assertThat(m.getRecipient()).isEqualTo("jane@example.com");
        assertThat(m.getSubject()).isEqualTo("Your order #12 is confirmed");
        assertThat(m.getTextBody())
                .contains("Hi Jane <b>,", "You pay $42.50 in cash when it arrives.", "2 × Linen dress (Black, M)  $40.00",
                        "Discount (SAVE5): −$5.00", "Standard delivery: $5.00", "Cash on delivery fee: $2.50", "Total: $42.50",
                        "Austin, TX 73301", "See your order: https://shop.example.test/orders/12");
        assertThat(m.getHtmlBody()).contains("Hi Jane &lt;b&gt;,").doesNotContain("Jane <b>");

        outbox.sendDue();
        ArgumentCaptor<EmailMessage> sent = ArgumentCaptor.forClass(EmailMessage.class);
        verify(transport).send(sent.capture());
        assertThat(sent.getValue().getSubject()).isEqualTo("Your order #12 is confirmed");
        assertThat(emails.findById(m.getId()).orElseThrow().getStatus()).isEqualTo(EmailStatus.SENT);
        outbox.sendDue();
        verify(transport, times(1)).send(any());

        internal("/internal/emails/order", orderEmail("order-12:SHIPPED", "SHIPPED", ",\"carrier\":\"UPS\",\"trackingNumber\":\"1Z999\""))
                .andExpect(status().isAccepted());
        internal("/internal/emails/order", orderEmail("order-12:CANCELLED", "CANCELLED", ",\"cancelReason\":\"Out of stock\""))
                .andExpect(status().isAccepted());
        assertThat(emails.findByDedupeKey("order-12:SHIPPED").orElseThrow().getTextBody())
                .contains("Tracking number: UPS 1Z999", "Please have $42.50 ready in cash for the courier.");
        assertThat(emails.findByDedupeKey("order-12:CANCELLED").orElseThrow().getTextBody())
                .contains("Reason: Out of stock", "You don't need to pay anything.");

        internal("/internal/emails/order", "{\"key\":\"x\",\"to\":\"not-an-email\",\"event\":\"PLACED\",\"order\":{}}")
                .andExpect(status().isBadRequest());
    }

    private static String returnEmail(String event, String payment, String extra) {
        return """
                {"key":"return-3:%s","to":"jane@example.com","event":"%s","details":{"returnId":3,"orderId":12,
                 "firstName":"Jane","paymentMethod":"%s","currency":"usd",
                 "items":[{"name":"Linen <dress>","brand":"Acme","option":"Black, M","quantity":1}]%s}}
                """.formatted(event, event, payment, extra);
    }

    @Test
    void returnDecisionsAreEmailedOnceEach() throws Exception {
        internal("/internal/emails/return", returnEmail("APPROVED", "CARD", ",\"storeNote\":\"Post it to 1 Store St.\""))
                .andExpect(status().isAccepted());
        internal("/internal/emails/return", returnEmail("APPROVED", "CARD", ",\"storeNote\":\"Post it to 1 Store St.\""))
                .andExpect(jsonPath("$.duplicate").value(true));
        EmailMessage approved = emails.findByDedupeKey("return-3:APPROVED").orElseThrow();
        assertThat(approved.getKind()).isEqualTo(EmailKind.RETURN_APPROVED);
        assertThat(approved.getReference()).isEqualTo("order-12");
        assertThat(approved.getSubject()).isEqualTo("Your return for order #12 is approved");
        assertThat(approved.getTextBody()).contains("How to send them back: Post it to 1 Store St.",
                "Return #3 for order #12", "1 × Linen <dress> (Black, M)", "See your order: https://shop.example.test/orders/12");
        assertThat(approved.getHtmlBody()).contains("Linen &lt;dress&gt;").doesNotContain("<dress>");

        internal("/internal/emails/return", returnEmail("REJECTED", "CARD", ",\"storeNote\":\"Worn items can't come back.\""))
                .andExpect(status().isAccepted());
        assertThat(emails.findByDedupeKey("return-3:REJECTED").orElseThrow().getTextBody())
                .contains("can't accept it", "Reason: Worn items can't come back.");

        internal("/internal/emails/return", returnEmail("REFUNDED", "CARD", ",\"refund\":40.00")).andExpect(status().isAccepted());
        assertThat(emails.findByDedupeKey("return-3:REFUNDED").orElseThrow().getTextBody())
                .contains("We've refunded $40.00 to your card.");
        emails.delete(emails.findByDedupeKey("return-3:REFUNDED").orElseThrow());
        internal("/internal/emails/return", returnEmail("REFUNDED", "CASH_ON_DELIVERY", ",\"refund\":40.00"))
                .andExpect(status().isAccepted());
        assertThat(emails.findByDedupeKey("return-3:REFUNDED").orElseThrow().getTextBody())
                .contains("we'll pay back $40.00 in cash or by bank transfer");

        internal("/internal/emails/return", returnEmail("REFUNDED", "CARD", "").replace("\"items\":[{", "\"items\":[],\"x\":[{"))
                .andExpect(status().isBadRequest());
        outbox.sendDue();
        verify(transport, times(3)).send(any());
    }

    @Test
    void guestsGetATrackingLinkAndShoppersAreToldWhenItemsAreBack() throws Exception {
        internal("/internal/emails/order", orderEmail("order-12:PLACED", "PLACED", "").replace("\"signedIn\":true", "\"signedIn\":false"))
                .andExpect(status().isAccepted());
        assertThat(emails.findByDedupeKey("order-12:PLACED").orElseThrow().getTextBody())
                .contains("Track your order: https://shop.example.test/track-order?order=12")
                .doesNotContain("/orders/12");

        internal("/internal/emails/back-in-stock", """
                {"key":"stock-alert-4","to":"Ann@Example.com","product":{"productId":7,"name":"Linen <dress>",
                 "brand":"Acme","option":"Black, M","price":40.00,"currency":"usd"}}""").andExpect(status().isAccepted());
        EmailMessage m = emails.findByDedupeKey("stock-alert-4").orElseThrow();
        assertThat(m.getKind()).isEqualTo(EmailKind.BACK_IN_STOCK);
        assertThat(m.getRecipient()).isEqualTo("ann@example.com");
        assertThat(m.getReference()).isEqualTo("product-7");
        assertThat(m.getSubject()).isEqualTo("Linen <dress> is back in stock");
        assertThat(m.getTextBody()).contains("Good news: Linen <dress> (Black, M) by Acme is back in stock, at $40.00.",
                "Shop it now: https://shop.example.test/products/7", "the only email you'll get about it");
        assertThat(m.getHtmlBody()).contains("Linen &lt;dress&gt;").doesNotContain("<dress>");
        internal("/internal/emails/back-in-stock", """
                {"key":"stock-alert-5","to":"ann@example.com","product":{"productId":7,"name":" ","price":40.00}}""")
                .andExpect(status().isBadRequest());
    }

    @Test
    void customersHearWhenOrdersArriveAndStaffWhenStockRunsLow() throws Exception {
        internal("/internal/emails/order", orderEmail("order-12:DELIVERED", "DELIVERED", ",\"returnBy\":\"2027-01-28T05:00:00Z\""))
                .andExpect(status().isAccepted());
        EmailMessage delivered = emails.findByDedupeKey("order-12:DELIVERED").orElseThrow();
        assertThat(delivered.getKind()).isEqualTo(EmailKind.ORDER_DELIVERED);
        assertThat(delivered.getSubject()).isEqualTo("Your order #12 has arrived");
        // the date is the store's (UTC in tests)
        assertThat(delivered.getTextBody()).contains("Your order has been delivered.",
                "You can ask to return items from your order page until January 28, 2027.", "a review on the product's page",
                "Delivered to:", "See your order: https://shop.example.test/orders/12");
        // a guest: no returns or reviews (both need an account)
        internal("/internal/emails/order", orderEmail("order-13:DELIVERED", "DELIVERED", "").replace("\"signedIn\":true", "\"signedIn\":false"))
                .andExpect(status().isAccepted());
        assertThat(emails.findByDedupeKey("order-13:DELIVERED").orElseThrow().getTextBody())
                .doesNotContain("return items", "review").contains("Track your order");

        internal("/internal/emails/low-stock", """
                {"key":"low-stock-ab12","to":"Owner@Example.com","threshold":5,"alreadyLow":2,
                 "items":[{"productId":7,"name":"Linen <dress>","option":"Black, M","stock":0},
                          {"productId":9,"name":"Canvas tote","option":null,"stock":3}]}""").andExpect(status().isAccepted());
        EmailMessage low = emails.findByDedupeKey("low-stock-ab12").orElseThrow();
        assertThat(low.getKind()).isEqualTo(EmailKind.LOW_STOCK);
        assertThat(low.getRecipient()).isEqualTo("owner@example.com");
        assertThat(low.getReference()).isNull(); // two products
        assertThat(low.getSubject()).isEqualTo("2 items are running low");
        assertThat(low.getTextBody()).contains("These items are down to 5 or fewer:",
                "Linen <dress> (Black, M): Sold out", "https://shop.example.test/admin/products/7",
                "Canvas tote: 3 left", "2 other items were already low", "LOW_STOCK_EMAILS");
        assertThat(low.getHtmlBody()).contains("Linen &lt;dress&gt;").doesNotContain("<dress>");

        internal("/internal/emails/low-stock", """
                {"key":"low-stock-cd34","to":"owner@example.com","threshold":5,"alreadyLow":0,
                 "items":[{"productId":9,"name":"Canvas tote","stock":1}]}""").andExpect(status().isAccepted());
        EmailMessage one = emails.findByDedupeKey("low-stock-cd34").orElseThrow();
        assertThat(one.getSubject()).isEqualTo("Running low: Canvas tote");
        assertThat(one.getReference()).isEqualTo("product-9");
        internal("/internal/emails/low-stock", """
                {"key":"low-stock-ef56","to":"owner@example.com","threshold":5,"alreadyLow":0,"items":[]}""")
                .andExpect(status().isBadRequest());
    }

    private static String sellerEmail(String key, String to, String event, String note) {
        return """
                {"key":"%s","to":"%s","event":"%s","shopId":4,"shopName":"Noir <Coffee>","shopSlug":"noir-coffee",
                 "ownerUsername":"jane","note":%s}""".formatted(key, to, event, note == null ? "null" : "\"" + note + "\"");
    }

    @Test
    void storeAdminsHearOfApplicationsAndSellersOfTheDecisions() throws Exception {
        internal("/internal/emails/seller", sellerEmail("shop-4-applied-1-ab", "Boss@Example.com", "APPLIED", null))
                .andExpect(status().isAccepted());
        EmailMessage applied = emails.findByDedupeKey("shop-4-applied-1-ab").orElseThrow();
        assertThat(applied.getKind()).isEqualTo(EmailKind.SELLER_APPLIED);
        assertThat(applied.getRecipient()).isEqualTo("boss@example.com");
        assertThat(applied.getReference()).isEqualTo("shop-4");
        assertThat(applied.getSubject()).isEqualTo("New seller application: Noir <Coffee>");
        assertThat(applied.getTextBody()).contains("jane applied to sell on", "as \"Noir <Coffee>\"",
                "Review the application: https://shop.example.test/admin/sellers/4", "ADMIN_EMAILS");
        assertThat(applied.getHtmlBody()).contains("Noir &lt;Coffee&gt;").doesNotContain("<Coffee>");

        internal("/internal/emails/seller", sellerEmail("shop-4-1-REJECTED", "jane@example.com", "REJECTED", "Add photos"))
                .andExpect(status().isAccepted());
        EmailMessage rejected = emails.findByDedupeKey("shop-4-1-REJECTED").orElseThrow();
        assertThat(rejected.getKind()).isEqualTo(EmailKind.SELLER_REJECTED);
        assertThat(rejected.getTextBody()).contains("Reason: Add photos", "send it again",
                "Update your application: https://shop.example.test/sell");

        internal("/internal/emails/seller", sellerEmail("shop-4-2-APPROVED", "jane@example.com", "APPROVED", null))
                .andExpect(status().isAccepted());
        assertThat(emails.findByDedupeKey("shop-4-2-APPROVED").orElseThrow().getTextBody())
                .contains("approved your shop", "https://shop.example.test/shops/noir-coffee",
                        "Add your products: https://shop.example.test/seller").doesNotContain("Reason");
        internal("/internal/emails/seller", sellerEmail("shop-4-3-SUSPENDED", "jane@example.com", "SUSPENDED", "Late orders"))
                .andExpect(status().isAccepted());
        EmailMessage suspended = emails.findByDedupeKey("shop-4-3-SUSPENDED").orElseThrow();
        assertThat(suspended.getSubject()).isEqualTo("Your shop Noir <Coffee> is paused");
        assertThat(suspended.getTextBody()).contains("Reason: Late orders", "come back as they were");
        internal("/internal/emails/seller", sellerEmail("shop-4-4-REINSTATED", "jane@example.com", "REINSTATED", null))
                .andExpect(status().isAccepted());
        assertThat(emails.findByDedupeKey("shop-4-4-REINSTATED").orElseThrow().getKind()).isEqualTo(EmailKind.SELLER_REINSTATED);

        // the same key again is not a second email; unknown events are refused
        internal("/internal/emails/seller", sellerEmail("shop-4-4-REINSTATED", "jane@example.com", "REINSTATED", null))
                .andExpect(status().isAccepted()).andExpect(jsonPath("$.duplicate").value(true));
        internal("/internal/emails/seller", sellerEmail("shop-4-5-CLOSED", "jane@example.com", "CLOSED", null))
                .andExpect(status().isBadRequest());
        assertThat(emails.count()).isEqualTo(5);

        // identity documents: the admins are asked to check them; the seller hears the outcome
        internal("/internal/emails/seller", sellerEmail("shop-4-docs-1-ab", "boss@example.com", "VERIFICATION_SUBMITTED", null))
                .andExpect(status().isAccepted());
        EmailMessage check = emails.findByDedupeKey("shop-4-docs-1-ab").orElseThrow();
        assertThat(check.getKind()).isEqualTo(EmailKind.SELLER_VERIFICATION_SUBMITTED);
        assertThat(check.getSubject()).isEqualTo("Documents to check: Noir <Coffee>");
        assertThat(check.getTextBody()).contains("https://shop.example.test/admin/sellers/4");
        internal("/internal/emails/seller", sellerEmail("shop-4-v1-VERIFICATION_REJECTED", "jane@example.com",
                "VERIFICATION_REJECTED", "The ID card is blurred")).andExpect(status().isAccepted());
        assertThat(emails.findByDedupeKey("shop-4-v1-VERIFICATION_REJECTED").orElseThrow().getTextBody())
                .contains("Reason: The ID card is blurred", "https://shop.example.test/seller/shop");
        internal("/internal/emails/seller", sellerEmail("shop-4-v2-VERIFIED", "jane@example.com", "VERIFIED", null))
                .andExpect(status().isAccepted());
        assertThat(emails.findByDedupeKey("shop-4-v2-VERIFIED").orElseThrow().getSubject())
                .isEqualTo("Your shop Noir <Coffee> is verified");
    }

    private static final String KETTLE = "{\"name\":\"Pour-over <kettle>\",\"brand\":\"Noir\",\"quantity\":1,"
            + "\"unitPrice\":30.00,\"lineTotal\":30.00,\"soldBy\":\"Noir Coffee\"}";

    private static String packageEmail(String event, String pkg) {
        return orderEmail("order-12:" + event + ":2", event, ",\"pkg\":" + pkg)
                .replace("\"quantity\":2,\"unitPrice\":20.00,\"lineTotal\":40.00}]",
                        "\"quantity\":2,\"unitPrice\":20.00,\"lineTotal\":40.00}," + KETTLE + "]");
    }

    private static String sellerOrderEmail(String event, String note) {
        return """
                {"key":"suborder-55:%s","to":"Shop@Example.com","event":"%s","shopName":"Noir Coffee","orderId":12,
                 "subOrderId":55,"reference":"12-2","items":[%s],"itemsTotal":30.00,"currency":"usd",
                 "paymentMethod":"CASH_ON_DELIVERY","cashToCollect":27.40,"deliveryType":"Standard delivery",
                 "city":"Austin","note":%s}
                """.formatted(event, event, KETTLE, note == null ? "null" : "\"" + note + "\"");
    }

    @Test
    void customersHearOfEachShopsPackageAndShopsOfTheirOrders() throws Exception {
        // the confirmation says which shop sends what
        internal("/internal/emails/order", packageEmail("PLACED", "null").replace("order-12:PLACED:2", "order-12:PLACED"))
                .andExpect(status().isAccepted());
        assertThat(emails.findByDedupeKey("order-12:PLACED").orElseThrow().getTextBody())
                .contains("1 × Pour-over <kettle>  $30.00  sold by Noir Coffee")
                .doesNotContain("Linen dress (Black, M)  $40.00  sold by");

        internal("/internal/emails/order", packageEmail("PACKAGE_SHIPPED", "null")).andExpect(status().isBadRequest());
        internal("/internal/emails/order", packageEmail("PACKAGE_SHIPPED", """
                {"number":2,"count":2,"seller":"Noir Coffee","items":[%s],"carrier":"TCS","trackingNumber":"TCS-1","cashDue":27.40}
                """.formatted(KETTLE))).andExpect(status().isAccepted());
        EmailMessage shipped = emails.findByDedupeKey("order-12:PACKAGE_SHIPPED:2").orElseThrow();
        assertThat(shipped.getKind()).isEqualTo(EmailKind.ORDER_PACKAGE_SHIPPED);
        assertThat(shipped.getSubject()).isEqualTo("Part of your order #12 is on its way");
        assertThat(shipped.getTextBody())
                .contains("Package 2 of 2, from Noir Coffee, has been sent.", "Tracking number: TCS TCS-1",
                        "Please have $27.40 ready in cash for this package's courier.", "Order #12, package 2 of 2",
                        "1 × Pour-over <kettle>  $30.00")
                .doesNotContain("Linen dress", "Total:");
        assertThat(shipped.getHtmlBody()).contains("Pour-over &lt;kettle&gt;").doesNotContain("Pour-over <kettle>");

        internal("/internal/emails/order", packageEmail("PACKAGE_REJECTED", """
                {"number":2,"count":2,"seller":"Noir Coffee","items":[%s],"rejectReason":"Sold out","refunded":27.40}
                """.formatted(KETTLE)).replace("\"total\":42.50", "\"total\":15.10")).andExpect(status().isAccepted());
        assertThat(emails.findByDedupeKey("order-12:PACKAGE_REJECTED:2").orElseThrow().getTextBody())
                .contains("Noir Coffee can't send package 2 of 2 of your order.", "Reason: Sold out",
                        "You won't pay for these items. Your order's total is now $15.10.",
                        "The rest of your order is still on its way.");

        // the shop hears of its own part, with a link to its panel; its email is not shown its customer's address
        internal("/internal/emails/seller-order", sellerOrderEmail("NEW_ORDER", null)).andExpect(status().isAccepted());
        internal("/internal/emails/seller-order", sellerOrderEmail("NEW_ORDER", null))
                .andExpect(jsonPath("$.duplicate").value(true));
        EmailMessage order = emails.findByDedupeKey("suborder-55:NEW_ORDER").orElseThrow();
        assertThat(order.getRecipient()).isEqualTo("shop@example.com");
        assertThat(order.getKind()).isEqualTo(EmailKind.SELLER_NEW_ORDER);
        assertThat(order.getReference()).isEqualTo("order-12");
        assertThat(order.getSubject()).isEqualTo("New order #12-2 for Noir Coffee");
        assertThat(order.getTextBody())
                .contains("Hi Noir Coffee,", "1 item for $30.00", "It goes to Austin, Standard delivery.",
                        "your courier collects $27.40 from the customer", "so the customer knows straight away.",
                        "1 × Pour-over <kettle>",
                        "Open the order: https://shop.example.test/seller/orders/55")
                .doesNotContain("1 Main St", "Jane");

        internal("/internal/emails/seller-order", sellerOrderEmail("CANCELLED", "Customer changed their mind"))
                .andExpect(status().isAccepted());
        EmailMessage cancelled = emails.findByDedupeKey("suborder-55:CANCELLED").orElseThrow();
        assertThat(cancelled.getSubject()).isEqualTo("Order #12-2 was cancelled");
        assertThat(cancelled.getTextBody())
                .contains("Please don't send order #12-2: it was cancelled.", "Reason: Customer changed their mind",
                        "Its items are back in your shop's stock.");

        internal("/internal/emails/seller-order", sellerOrderEmail("NEW_ORDER", null).replace("\"items\":[" + KETTLE + "]", "\"items\":[]"))
                .andExpect(status().isBadRequest());
    }

    private static String payoutEmail(String event, String to, String extra) {
        return """
                {"key":"payout-9:%s","to":"%s","event":"%s","payoutId":9,"shopName":"Noir <Coffee>","amount":30.00,
                 "currency":"usd","bankName":"City Bank","accountLast4":"6702"%s}
                """.formatted(event, to, event, extra);
    }

    @Test
    void adminsHearOfPayoutRequestsAndShopsOfTheOutcome() throws Exception {
        internal("/internal/emails/payout", payoutEmail("REQUESTED", "Boss@Example.com", "")).andExpect(status().isAccepted());
        EmailMessage asked = emails.findByDedupeKey("payout-9:REQUESTED").orElseThrow();
        assertThat(asked.getKind()).isEqualTo(EmailKind.PAYOUT_REQUESTED);
        assertThat(asked.getRecipient()).isEqualTo("boss@example.com");
        assertThat(asked.getReference()).isEqualTo("payout-9");
        assertThat(asked.getSubject()).isEqualTo("Payout request from Noir <Coffee>: $30.00");
        assertThat(asked.getTextBody()).contains("Noir <Coffee> asked to be paid $30.00 to City Bank •••• 6702.",
                "https://shop.example.test/admin/finance/payouts/9");
        assertThat(asked.getHtmlBody()).contains("Noir &lt;Coffee&gt;").doesNotContain("Noir <Coffee>");

        internal("/internal/emails/payout", payoutEmail("PAID", "noir@example.test",
                ",\"transferReference\":\"TRX-1\",\"note\":\"Sent today\"")).andExpect(status().isAccepted());
        assertThat(emails.findByDedupeKey("payout-9:PAID").orElseThrow().getTextBody())
                .contains("Hi Noir <Coffee>,", "Test Store has sent $30.00 to City Bank •••• 6702.", "Transfer reference: TRX-1",
                        "Note from the store: Sent today", "https://shop.example.test/seller/finance");

        internal("/internal/emails/payout", payoutEmail("REJECTED", "noir@example.test", ",\"note\":\"Name doesn't match\""))
                .andExpect(status().isAccepted());
        EmailMessage rejected = emails.findByDedupeKey("payout-9:REJECTED").orElseThrow();
        assertThat(rejected.getSubject()).isEqualTo("Your payout request of $30.00 wasn't paid");
        assertThat(rejected.getTextBody()).contains("Reason: Name doesn't match", "The money is back on your balance.");

        internal("/internal/emails/payout", payoutEmail("PAID", "not-an-email", "")).andExpect(status().isBadRequest());
    }

    @Test
    void failedSendsAreRetriedLaterAndCanBeResentByAnAdmin() throws Exception {
        internal("/internal/emails/order", orderEmail("order-12:PLACED", "PLACED", "")).andExpect(status().isAccepted());
        doThrow(new IllegalStateException("Connection refused")).when(transport).send(any());

        outbox.sendDue();
        EmailMessage m = emails.findAll().getFirst();
        assertThat(m.getStatus()).isEqualTo(EmailStatus.PENDING);
        assertThat(m.getAttempts()).isEqualTo(1);
        assertThat(m.getLastError()).isEqualTo("Connection refused");
        assertThat(m.getNextAttemptAt()).isAfter(Instant.now().plusSeconds(30));
        outbox.sendDue(); // not due yet
        verify(transport, times(1)).send(any());

        // after the last retry it gives up; an admin can send it again
        m.markAttemptFailed("Connection refused", null);
        emails.save(m);
        String admin = token("ADMIN");
        mvc.perform(get("/admin/emails")).andExpect(status().isUnauthorized());
        mvc.perform(get("/admin/emails").header("Authorization", "Bearer " + token("USER"))).andExpect(status().isForbidden());
        mvc.perform(get("/admin/emails").param("status", "FAILED").header("Authorization", "Bearer " + admin))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].lastError").value("Connection refused"))
                .andExpect(jsonPath("$.items[0].reference").value("order-12"));
        mvc.perform(get("/admin/emails/summary").header("Authorization", "Bearer " + admin))
                .andExpect(jsonPath("$.mailServerConfigured").value(true))
                .andExpect(jsonPath("$.failed").value(1));

        doNothing().when(transport).send(any());
        mvc.perform(post("/admin/emails/" + m.getId() + "/retry").header("Authorization", "Bearer " + admin))
                .andExpect(jsonPath("$.status").value("PENDING"));
        outbox.sendDue();
        assertThat(emails.findById(m.getId()).orElseThrow().getStatus()).isEqualTo(EmailStatus.SENT);
        mvc.perform(post("/admin/emails/" + m.getId() + "/retry").header("Authorization", "Bearer " + admin))
                .andExpect(status().isConflict());
    }

    @Test
    void resetLinksAreNeverShownToAdminsAndAreRemovedOnceSent() throws Exception {
        String request = """
                {"key":"password-reset-1","to":"jane@example.com","firstName":"Jane","token":"tok-SECRET_123",
                 "expiresAt":"%s"}""".formatted(Instant.now().plusSeconds(1800));
        internal("/internal/emails/password-reset", request).andExpect(status().isAccepted());
        EmailMessage m = emails.findAll().getFirst();
        assertThat(m.getSubject()).isEqualTo("Reset your Test Store password");
        assertThat(m.getTextBody()).contains("https://shop.example.test/reset-password?token=tok-SECRET_123", "expires in 30 minutes");

        String admin = token("ADMIN");
        mvc.perform(get("/admin/emails/" + m.getId()).header("Authorization", "Bearer " + admin))
                .andExpect(jsonPath("$.text").value(not(containsString("SECRET"))));

        outbox.sendDue();
        verify(transport).send(any());
        EmailMessage sent = emails.findById(m.getId()).orElseThrow();
        assertThat(sent.getStatus()).isEqualTo(EmailStatus.SENT);
        assertThat(sent.getTextBody()).doesNotContain("SECRET");
        assertThat(sent.getHtmlBody()).doesNotContain("SECRET");
        mvc.perform(get("/admin/emails/" + m.getId()).header("Authorization", "Bearer " + admin))
                .andExpect(jsonPath("$.text").value(EmailMessage.REMOVED_BODY));

        // with no mail server, emails wait instead of failing
        when(transport.isConfigured()).thenReturn(false);
        internal("/internal/emails/password-reset", request.replace("password-reset-1", "password-reset-2"))
                .andExpect(status().isAccepted());
        outbox.sendDue();
        verify(transport, times(1)).send(any());
        assertThat(emails.findByDedupeKey("password-reset-2").orElseThrow().getStatus()).isEqualTo(EmailStatus.PENDING);
    }

    @Test
    void expiredEmailsAreNotSent() throws Exception {
        internal("/internal/emails/password-reset", """
                {"key":"password-reset-9","to":"jane@example.com","firstName":"Jane","token":"tok-SECRET_9",
                 "expiresAt":"%s"}""".formatted(Instant.now().plusSeconds(2))).andExpect(status().isAccepted());
        Thread.sleep(2500);
        outbox.sendDue();
        verify(transport, never()).send(any());
        EmailMessage m = emails.findByDedupeKey("password-reset-9").orElseThrow();
        assertThat(m.getStatus()).isEqualTo(EmailStatus.EXPIRED);
        assertThat(m.getTextBody()).doesNotContain("SECRET");
    }
}
