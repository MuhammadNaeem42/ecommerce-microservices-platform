package com.dosh.ecommerce.financeservice;

import com.dosh.ecommerce.financeservice.client.NotificationClient;
import com.dosh.ecommerce.financeservice.client.NotificationClient.PayoutEmail;
import com.dosh.ecommerce.financeservice.client.SellerClient;
import com.dosh.ecommerce.financeservice.client.SellerClient.Found;
import com.dosh.ecommerce.financeservice.client.SellerClient.Lookup;
import com.dosh.ecommerce.financeservice.client.SellerClient.Shop;
import com.dosh.ecommerce.financeservice.repository.*;
import com.dosh.ecommerce.financeservice.service.CommissionService;
import com.dosh.ecommerce.financeservice.service.PayoutEmails;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class FinanceApiTest {

    private static final String SECRET = "unit-test-secret-unit-test-secret";
    private static final Shop NOIR = new Shop(7L, "Noir Coffee", "noir-coffee", "APPROVED", "noir", "noir@example.test", true);
    private static final Shop BEE = new Shop(8L, "Atelier Bee", "atelier-bee", "SUSPENDED", "bee", "bee@example.test", true);
    private static final Shop NEW_SHOP = new Shop(9L, "New Shop", "new-shop", "APPROVED", "newbie", "new@example.test", false);
    private static final String KETTLE = """
            {"orderItemId":%d,"productId":2,"productName":"Pour-over Kettle","categoryId":31,"categoryName":"Kitchen",
             "quantity":1,"unitPriceCents":3000,"lineTotalCents":3000}""";
    private static final String BEANS = """
            {"orderItemId":%d,"productId":4,"productName":"Coffee Beans","option":"1 kg","categoryId":32,"categoryName":"Pantry",
             "quantity":2,"unitPriceCents":1000,"lineTotalCents":2000}""";

    @Autowired private MockMvc mvc;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private LedgerEntryRepository entries;
    @Autowired private PayoutRepository payouts;
    @Autowired private PayoutAccountRepository accounts;
    @Autowired private SellerPackageRepository packages;
    @Autowired private SellerWalletRepository wallets;
    @Autowired private CommissionRuleRepository rules;
    @Autowired private CommissionService commission;
    @Autowired private PayoutEmails payoutEmails;

    @MockitoBean private SellerClient sellers;
    @MockitoBean private NotificationClient notifications;

    private final String noir = token("noir", "USER");
    private final String bee = token("bee", "USER");
    private final String jane = token("jane", "USER");
    private final String admin = token("boss", "ADMIN");
    private final Instant now = Instant.now();

    @BeforeEach
    void setUp() {
        entries.deleteAll();
        payouts.deleteAll();
        accounts.deleteAll();
        packages.deleteAll();
        wallets.deleteAll();
        rules.deleteAll();
        commission.ensureStandardRate(); // 10%, for every order
        when(sellers.byOwner("noir")).thenReturn(Optional.of(NOIR));
        when(sellers.byOwner("bee")).thenReturn(Optional.of(BEE));
        when(sellers.byOwner("jane")).thenReturn(Optional.empty());
        when(sellers.byOwner("newbie")).thenReturn(Optional.of(NEW_SHOP));
        when(sellers.byId(7L)).thenReturn(new Lookup(Found.FOUND, NOIR));
        when(sellers.byId(8L)).thenReturn(new Lookup(Found.FOUND, BEE));
        when(notifications.payoutEmail(any())).thenReturn(true);
    }

    @Test
    void shopsEarnTheirItemsAndDeliveryLessCommissionAtTheRateOfTheDay() throws Exception {
        // a card order placed 50 days ago, delivered 40 days ago: its return window is over
        record(pkg(101, 7, "DELIVERED", "CARD", now.minus(days(50)), now.minus(days(40)), false, 500, 0,
                List.of(KETTLE.formatted(1), BEANS.formatted(2)), "[]")).andExpect(status().isNoContent());
        // the store then charges more for kitchen goods: only for orders placed from now on
        json(admin, put("/admin/finance/commission/categories/31"), "{\"rate\":15,\"name\":\"Kitchen\"}")
                .andExpect(jsonPath("$.standard.rate").value(10))
                .andExpect(jsonPath("$.categories[0].name").value("Kitchen"))
                .andExpect(jsonPath("$.categories[0].rate").value(15));
        // a cash order placed today and just delivered: Noir's courier kept the cash
        record(pkg(102, 7, "DELIVERED", "CASH_ON_DELIVERY", Instant.now(), Instant.now(), false, 0, 3000,
                List.of(KETTLE.formatted(3)), "[]")).andExpect(status().isNoContent());
        long count = entries.count();
        // payment-service sends the same figures again: nothing changes
        record(pkg(101, 7, "DELIVERED", "CARD", now.minus(days(50)), now.minus(days(40)), false, 500, 0,
                List.of(KETTLE.formatted(1), BEANS.formatted(2)), "[]")).andExpect(status().isNoContent());
        assertThat(entries.count()).isEqualTo(count);

        // 101: 50.00 + 5.00 delivery - 5.00 (10%) = 50.00, available; 102: 30.00 - 4.50 (15%) - 30.00 cash = -4.50, pending
        as(noir, get("/seller/finance"))
                .andExpect(jsonPath("$.wallet.available").value(50.0))
                .andExpect(jsonPath("$.wallet.pending").value(-4.5))
                .andExpect(jsonPath("$.wallet.balance").value(45.5))
                .andExpect(jsonPath("$.wallet.nextRelease").value(notNullValue()))
                .andExpect(jsonPath("$.wallet.payoutBlocked").value("Add your bank account first."))
                .andExpect(jsonPath("$.rates.standard").value(10))
                .andExpect(jsonPath("$.rates.shop").value(nullValue()))
                .andExpect(jsonPath("$.rates.categories[0].rate").value(15));
        as(noir, get("/seller/finance/entries"))
                .andExpect(jsonPath("$.total").value(6))
                .andExpect(jsonPath("$.items[?(@.type=='CASH_COLLECTED')].amount").value(contains(-30.0)))
                .andExpect(jsonPath("$.items[?(@.type=='CASH_COLLECTED')].available").value(contains(false)))
                .andExpect(jsonPath("$.items[?(@.type=='COMMISSION' && @.orderReference=='102')].description")
                        .value(org.hamcrest.Matchers.contains("Commission on order #102 (15%)")))
                .andExpect(jsonPath("$.items[?(@.type=='SALE' && @.orderReference=='101')].description")
                        .value(org.hamcrest.Matchers.contains("Order #101: 1 × Pour-over Kettle, 2 × Coffee Beans")))
                .andExpect(jsonPath("$.items[?(@.type=='SALE' && @.orderReference=='101')].available").value(contains(true)));

        // a rate agreed with the shop wins over the category's
        json(admin, put("/admin/finance/commission/sellers/7"), "{\"rate\":8}")
                .andExpect(jsonPath("$.sellers[0].name").value("Noir Coffee"))
                .andExpect(jsonPath("$.sellers[0].rate").value(8));
        record(pkg(103, 7, "DELIVERED", "CARD", Instant.now(), Instant.now(), false, 0, 0, List.of(KETTLE.formatted(4)), "[]"));
        as(noir, get("/seller/finance/entries").param("type", "COMMISSION"))
                .andExpect(jsonPath("$.items[0].amount").value(-2.4))
                .andExpect(jsonPath("$.items[0].description").value("Commission on order #103 (8%)"));
        json(admin, delete("/admin/finance/commission/sellers/7"), "").andExpect(jsonPath("$.sellers.length()").value(0));
        json(admin, delete("/admin/finance/commission/sellers/7"), "").andExpect(status().isNotFound());
        as(admin, get("/admin/finance/commission"))
                .andExpect(jsonPath("$.history[0].rate").value(nullValue()))
                .andExpect(jsonPath("$.history[0].by").value("boss"));
        json(admin, put("/admin/finance/commission/standard"), "{\"rate\":101}").andExpect(status().isBadRequest());
        json(admin, put("/admin/finance/commission/standard"), "{\"rate\":12.345}").andExpect(status().isBadRequest());

        as(admin, get("/admin/finance/summary"))
                .andExpect(jsonPath("$.commission").value(5.0 + 4.5 + 2.4))
                .andExpect(jsonPath("$.owedToSellers").value(50.0))
                .andExpect(jsonPath("$.sellers").value(1));
        as(admin, get("/admin/finance/sellers"))
                .andExpect(jsonPath("$[0].shopName").value("Noir Coffee"))
                .andExpect(jsonPath("$[0].available").value(50.0));
    }

    @Test
    void returnsHoldEarningsRefundsComeOffAndUndeliveredPackagesAreReversed() throws Exception {
        String kettle = KETTLE.formatted(11);
        // delivered long ago, but a return is open: kept back
        record(pkg(201, 7, "DELIVERED", "CARD", now.minus(days(50)), now.minus(days(40)), true, 0, 0, List.of(kettle), "[]"));
        as(noir, get("/seller/finance"))
                .andExpect(jsonPath("$.wallet.available").value(0.0))
                .andExpect(jsonPath("$.wallet.pending").value(27.0))
                .andExpect(jsonPath("$.wallet.heldByReturns").value(1));
        // refunded in full: the refund comes off and the commission on it comes back
        record(pkg(201, 7, "DELIVERED", "CARD", now.minus(days(50)), now.minus(days(40)), false, 0, 0, List.of(kettle),
                "[{\"returnId\":5,\"refundedAt\":\"" + now + "\",\"amountCents\":3000,\"lines\":[{\"orderItemId\":11,\"quantity\":1}]}]"));
        as(noir, get("/seller/finance")).andExpect(jsonPath("$.wallet.balance").value(0.0));
        as(noir, get("/seller/finance/entries"))
                .andExpect(jsonPath("$.items[?(@.type=='REFUND')].amount").value(contains(-30.0)))
                .andExpect(jsonPath("$.items[?(@.type=='COMMISSION_REFUND')].amount").value(contains(3.0)));

        // marked delivered, then put back to shipped by the store: everything it earned is reversed
        record(pkg(202, 7, "DELIVERED", "CASH_ON_DELIVERY", now, now, false, 250, 3250, List.of(KETTLE.formatted(12)), "[]"));
        as(noir, get("/seller/finance")).andExpect(jsonPath("$.wallet.pending").value(-3.0));
        record(pkg(202, 7, "SHIPPED", "CASH_ON_DELIVERY", now, null, false, 0, 0, List.of(KETTLE.formatted(12)), "[]"));
        as(noir, get("/seller/finance")).andExpect(jsonPath("$.wallet.balance").value(0.0));
        as(noir, get("/seller/finance/entries"))
                .andExpect(jsonPath("$.items[0].description").value(org.hamcrest.Matchers.startsWith("Reversed: order #202")));
        // not every package is one the shop can see
        record(pkg(203, 8, "DELIVERED", "CARD", now, now, false, 0, 0, List.of(KETTLE.formatted(13)), "[]"));
        record(pkg(203, 7, "DELIVERED", "CARD", now, now, false, 0, 0, List.of(KETTLE.formatted(13)), "[]"))
                .andExpect(status().isConflict());
        as(noir, get("/seller/finance/entries")).andExpect(jsonPath("$.items[?(@.orderReference=='203')]").isEmpty());
    }

    @Test
    void shopsArePaidOutToTheirBankAccountByTheStore() throws Exception {
        record(pkg(301, 7, "DELIVERED", "CARD", now.minus(days(50)), now.minus(days(40)), false, 500, 0,
                List.of(KETTLE.formatted(21), BEANS.formatted(22)), "[]")); // 50.00 available
        json(noir, post("/seller/finance/payouts"), "{\"amount\":20}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error").value("Add your bank account first."));
        json(noir, put("/seller/finance/bank-account"), "{\"accountTitle\":\"Noir Coffee Ltd\",\"bankName\":\"City Bank\",\"accountNumber\":\"12\"}")
                .andExpect(status().isBadRequest());
        json(noir, put("/seller/finance/bank-account"),
                "{\"accountTitle\":\"Noir Coffee Ltd\",\"bankName\":\"City Bank\",\"accountNumber\":\"pk36 scbl 0000-0011 2345 6702\"}")
                .andExpect(jsonPath("$.accountNumber").value("•••• 6702"));
        // never kept in clear
        String stored = jdbc.queryForObject("select account_number_encrypted from finance_payout_account where seller_id = 7", String.class);
        assertThat(stored).startsWith("v1:").doesNotContain("6702");

        json(noir, post("/seller/finance/payouts"), "{\"amount\":60}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("You can ask for at most $50.00."));
        json(noir, post("/seller/finance/payouts"), "{\"amount\":5}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("The smallest payout is $10.00."));
        String first = json(noir, post("/seller/finance/payouts"), "{\"amount\":30}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("REQUESTED"))
                .andExpect(jsonPath("$.accountNumber").value("•••• 6702"))
                .andReturn().getResponse().getContentAsString();
        long firstId = ((Number) JsonPath.read(first, "$.id")).longValue();
        json(noir, post("/seller/finance/payouts"), "{\"amount\":10}").andExpect(status().isConflict());
        as(noir, get("/seller/finance"))
                .andExpect(jsonPath("$.wallet.available").value(20.0))
                .andExpect(jsonPath("$.wallet.openPayout.id").value(firstId))
                .andExpect(jsonPath("$.wallet.payoutBlocked").value("Your payout request of $30.00 is waiting for the store."));

        // the admins hear of it, and see the full account number to pay
        payoutEmails.send();
        ArgumentCaptor<PayoutEmail> emails = ArgumentCaptor.forClass(PayoutEmail.class);
        verify(notifications).payoutEmail(emails.capture());
        assertThat(emails.getValue().event()).isEqualTo("REQUESTED");
        assertThat(emails.getValue().to()).isEqualTo("boss@example.test");
        assertThat(emails.getValue().key()).startsWith("payout-" + firstId + ":REQUESTED:");
        as(admin, get("/admin/finance/payouts/counts")).andExpect(jsonPath("$.requested").value(1));
        as(admin, get("/admin/finance/payouts").param("status", "REQUESTED"))
                .andExpect(jsonPath("$.items[0].accountNumber").value("•••• 6702"));
        as(admin, get("/admin/finance/payouts/" + firstId)).andExpect(jsonPath("$.accountNumber").value("PK36SCBL0000001123456702"));

        // rejected: the money is back, and the shop is told why
        json(admin, post("/admin/finance/payouts/" + firstId + "/reject"), "{\"reason\":\"\"}").andExpect(status().isBadRequest());
        json(admin, post("/admin/finance/payouts/" + firstId + "/reject"), "{\"reason\":\"The account name doesn't match\"}")
                .andExpect(jsonPath("$.status").value("REJECTED"));
        json(admin, post("/admin/finance/payouts/" + firstId + "/paid"), "{\"reference\":\"TRX-1\"}").andExpect(status().isConflict());
        as(noir, get("/seller/finance")).andExpect(jsonPath("$.wallet.available").value(50.0));
        payoutEmails.send();
        verify(notifications).payoutEmail(argThat(e -> e.event().equals("REJECTED") && e.to().equals("noir@example.test")
                && e.note().equals("The account name doesn't match")));

        // paid: recorded with the transfer's reference
        String second = json(noir, post("/seller/finance/payouts"), "{\"amount\":50}").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long secondId = ((Number) JsonPath.read(second, "$.id")).longValue();
        json(admin, post("/admin/finance/payouts/" + secondId + "/paid"), "{\"reference\":\"TRX-20261230-1\",\"note\":\"Sent today\"}")
                .andExpect(jsonPath("$.status").value("PAID"))
                .andExpect(jsonPath("$.transferReference").value("TRX-20261230-1"));
        as(noir, get("/seller/finance"))
                .andExpect(jsonPath("$.wallet.available").value(0.0))
                .andExpect(jsonPath("$.wallet.paidOut").value(50.0));
        payoutEmails.send();
        verify(notifications).payoutEmail(argThat(e -> e.event().equals("PAID") && "TRX-20261230-1".equals(e.transferReference())));

        // a shop can take its request back while it waits
        json(admin, post("/admin/finance/sellers/7/adjustments"), "{\"direction\":\"CREDIT\",\"amount\":25,\"reason\":\"Late delivery bonus\"}")
                .andExpect(status().isCreated()).andExpect(jsonPath("$.createdBy").value("boss"));
        String third = json(noir, post("/seller/finance/payouts"), "{\"amount\":20}").andReturn().getResponse().getContentAsString();
        long thirdId = ((Number) JsonPath.read(third, "$.id")).longValue();
        json(noir, post("/seller/finance/payouts/" + thirdId + "/cancel"), "{}").andExpect(jsonPath("$.status").value("CANCELLED"));
        as(noir, get("/seller/finance")).andExpect(jsonPath("$.wallet.available").value(25.0));
        payoutEmails.send();
        verify(notifications, times(2)).payoutEmail(argThat(e -> e.event().equals("REQUESTED"))); // not for the cancelled one
        as(noir, get("/seller/finance/payouts")).andExpect(jsonPath("$.total").value(3));

        // a suspended shop sees its money but can't be paid out; someone without a shop sees nothing
        as(bee, get("/seller/finance")).andExpect(status().isOk())
                .andExpect(jsonPath("$.wallet.payoutBlocked").value("Payouts are paused while your shop is suspended."));
        json(bee, post("/seller/finance/payouts"), "{\"amount\":20}").andExpect(status().isForbidden());
        as(jane, get("/seller/finance")).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("You don't have a shop yet."));
        // a shop the store hasn't verified yet can't be paid out
        String newbie = token("newbie", "USER");
        as(newbie, get("/seller/finance"))
                .andExpect(jsonPath("$.wallet.payoutBlocked").value(org.hamcrest.Matchers.startsWith("Verify your shop to be paid out")));
        json(newbie, post("/seller/finance/payouts"), "{\"amount\":20}").andExpect(status().isForbidden());
    }

    @Test
    void monthlyStatementsAddUpAndExportSafely() throws Exception {
        record(pkg(401, 7, "DELIVERED", "CARD", now.minus(days(50)), now.minus(days(40)), false, 500, 0,
                List.of(KETTLE.formatted(31), BEANS.formatted(32)), "[]"));
        json(admin, post("/admin/finance/sellers/7/adjustments"),
                "{\"direction\":\"DEBIT\",\"amount\":2.5,\"reason\":\"=HYPERLINK(\\\"http://x\\\")\"}").andExpect(status().isCreated());
        String month = java.time.YearMonth.now(java.time.ZoneOffset.UTC).toString();
        as(noir, get("/seller/finance/statement").param("month", month))
                .andExpect(jsonPath("$.month").value(month))
                .andExpect(jsonPath("$.opening").value(0.0))
                .andExpect(jsonPath("$.closing").value(47.5))
                .andExpect(jsonPath("$.lines.length()").value(4))
                .andExpect(jsonPath("$.lines[3].balance").value(47.5))
                .andExpect(jsonPath("$.totals[?(@.type=='COMMISSION')].amount").value(contains(-5.0)));
        String csv = as(noir, get("/seller/finance/statement.csv").param("month", month))
                .andExpect(header().string("Content-Disposition", containsString("statement-noir-coffee-" + month + ".csv")))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(csv).contains("Date,Type,Order,Description,Amount,Balance", "\"Opening balance\",,,,0.00",
                "\"Closing balance\",,,,47.50", "\"'=HYPERLINK(\"\"http://x\"\")\"", "-2.50,47.50");
        as(admin, get("/admin/finance/sellers/7/statement").param("month", month)).andExpect(jsonPath("$.closing").value(47.5));
        as(noir, get("/seller/finance/statement").param("month", "2026-13")).andExpect(status().isBadRequest());
        // last month: nothing yet, and this month's opening is what it closed with
        as(noir, get("/seller/finance/statement").param("month", java.time.YearMonth.now(java.time.ZoneOffset.UTC).minusMonths(1).toString()))
                .andExpect(jsonPath("$.lines.length()").value(0)).andExpect(jsonPath("$.closing").value(0.0));
    }

    @Test
    void onlyTheRightCallersGetIn() throws Exception {
        mvc.perform(get("/seller/finance")).andExpect(status().isUnauthorized());
        as(noir, get("/admin/finance/summary")).andExpect(status().isForbidden());
        mvc.perform(put("/internal/finance/packages/1").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(put("/internal/finance/packages/1").header("X-Internal-Api-Key", "internal-test-key")
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isBadRequest());
        record(pkg(501, 7, "DELIVERED", "CARD", now, now, false, 0, 0, List.of(KETTLE.formatted(41)), "[]")
                .replace("\"subOrderId\":501", "\"subOrderId\":502")).andExpect(status().isBadRequest());
    }

    // ---- helpers ----

    private static Duration days(int n) {
        return Duration.ofDays(n);
    }

    /** A package as payment-service sends it; its items total is worked out from the lines. */
    private static String pkg(long subOrderId, long sellerId, String status, String payment, Instant placedAt,
                              Instant deliveredAt, boolean held, long deliveryCents, long cashCents, List<String> lines,
                              String refunds) {
        long items = lines.stream().mapToLong(l -> ((Number) JsonPath.read(l, "$.lineTotalCents")).longValue()).sum();
        return """
                {"subOrderId":%d,"orderId":%d,"reference":"%d","sellerId":%d,"sellerName":"%s","currency":"usd",
                 "paymentMethod":"%s","status":"%s","placedAt":"%s","deliveredAt":%s,"settlesAt":%s,"held":%s,
                 "itemsCents":%d,"discountCents":0,"deliveryCents":%d,"cashCollectedCents":%d,"lines":[%s],"refunds":%s}
                """.formatted(subOrderId, subOrderId, subOrderId, sellerId, sellerId == 7 ? "Noir Coffee" : "Atelier Bee",
                payment, status, placedAt, deliveredAt == null ? "null" : "\"" + deliveredAt + "\"",
                deliveredAt == null ? "null" : "\"" + deliveredAt.plus(days(30)) + "\"", held, items, deliveryCents,
                cashCents, String.join(",", lines), refunds);
    }

    private ResultActions record(String body) throws Exception {
        long id = ((Number) JsonPath.read(body, "$.subOrderId")).longValue();
        String path = body.contains("\"subOrderId\":502") ? "/internal/finance/packages/501" : "/internal/finance/packages/" + id;
        return mvc.perform(put(path).header("X-Internal-Api-Key", "internal-test-key")
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static String token(String user, String role) {
        return Jwts.builder().subject(user).claim("roles", List.of(role))
                .expiration(new Date(System.currentTimeMillis() + 600_000))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8))).compact();
    }

    private ResultActions as(String token, MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.header("Authorization", "Bearer " + token));
    }

    private ResultActions json(String token, MockHttpServletRequestBuilder request, String body) throws Exception {
        return as(token, request.contentType(MediaType.APPLICATION_JSON).content(body));
    }
}
