package com.dosh.ecommerce.financeservice.service;

import com.dosh.ecommerce.financeservice.client.SellerClient;
import com.dosh.ecommerce.financeservice.client.SellerClient.Found;
import com.dosh.ecommerce.financeservice.client.SellerClient.Lookup;
import com.dosh.ecommerce.financeservice.dto.FinanceDtos.*;
import com.dosh.ecommerce.financeservice.entity.EntryType;
import com.dosh.ecommerce.financeservice.entity.LedgerEntry;
import com.dosh.ecommerce.financeservice.entity.Payout;
import com.dosh.ecommerce.financeservice.entity.PayoutStatus;
import com.dosh.ecommerce.financeservice.entity.SellerPackage;
import com.dosh.ecommerce.financeservice.entity.SellerWallet;
import com.dosh.ecommerce.financeservice.exception.ApiException;
import com.dosh.ecommerce.financeservice.repository.LedgerEntryRepository;
import com.dosh.ecommerce.financeservice.repository.PayoutAccountRepository;
import com.dosh.ecommerce.financeservice.repository.PayoutRepository;
import com.dosh.ecommerce.financeservice.repository.SellerPackageRepository;
import com.dosh.ecommerce.financeservice.repository.SellerWalletRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/** A shop's balance, its ledger and its monthly statements; adjustments by the store's admins. */
@Service
public class WalletService {

    private static final Logger log = LoggerFactory.getLogger(WalletService.class);
    private static final DateTimeFormatter CSV_DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final SellerWalletRepository wallets;
    private final LedgerEntryRepository entries;
    private final SellerPackageRepository packages;
    private final PayoutRepository payouts;
    private final PayoutAccountRepository accounts;
    private final SellerClient sellers;
    private final FieldCipher cipher;
    private final long minimumPayoutCents;
    private final String defaultCurrency;
    private final ZoneId zone;

    public WalletService(SellerWalletRepository wallets, LedgerEntryRepository entries, SellerPackageRepository packages,
                         PayoutRepository payouts, PayoutAccountRepository accounts, SellerClient sellers,
                         FieldCipher cipher, @Value("${finance.payout-minimum:10}") BigDecimal minimumPayout,
                         @Value("${finance.currency:usd}") String defaultCurrency,
                         @Value("${finance.time-zone:UTC}") String timeZone) {
        this.wallets = wallets;
        this.entries = entries;
        this.packages = packages;
        this.payouts = payouts;
        this.accounts = accounts;
        this.sellers = sellers;
        this.cipher = cipher;
        this.minimumPayoutCents = Money.toCents(minimumPayout);
        this.defaultCurrency = defaultCurrency;
        this.zone = ZoneId.of(timeZone);
    }

    public long minimumPayoutCents() {
        return minimumPayoutCents;
    }

    public ZoneId zone() {
        return zone;
    }

    /** shopStatus: null for an admin's view (no payout advice then). */
    @Transactional(readOnly = true)
    public WalletView view(Long sellerId, String shopName, String shopStatus) {
        return view(sellerId, shopName, shopStatus, true);
    }

    /** verified: whether the store has checked the shop's identity documents (payouts need it). */
    @Transactional(readOnly = true)
    public WalletView view(Long sellerId, String shopName, String shopStatus, boolean verified) {
        Instant now = Instant.now();
        Optional<SellerWallet> wallet = wallets.findById(sellerId);
        String currency = wallet.map(SellerWallet::getCurrency).orElse(defaultCurrency);
        long total = entries.total(sellerId);
        long available = entries.available(sellerId, now);
        Optional<Payout> open = payouts.findFirstBySellerIdAndStatus(sellerId, PayoutStatus.REQUESTED);
        Optional<AccountView> account = accounts.findById(sellerId)
                .map(a -> new AccountView(a.getAccountTitle(), a.getBankName(), masked(a.getAccountLast4()), a.getUpdatedAt()));
        String name = shopName != null ? shopName : wallet.map(SellerWallet::getSellerName).orElse(null);
        String blocked = null;
        if (shopStatus != null) {
            if (!"APPROVED".equals(shopStatus)) {
                blocked = "Payouts are paused while your shop is suspended.";
            } else if (!verified) {
                blocked = "Verify your shop to be paid out: send your identity documents from Shop settings.";
            } else if (!cipher.isConfigured()) {
                blocked = "Payouts are switched off on this store for now.";
            } else if (account.isEmpty()) {
                blocked = "Add your bank account first.";
            } else if (open.isPresent()) {
                blocked = "Your payout request of " + Money.format(open.get().getAmountCents(), currency) + " is waiting for the store.";
            } else if (available < minimumPayoutCents) {
                blocked = "You can ask for a payout once " + Money.format(minimumPayoutCents, currency) + " is available.";
            }
        }
        return new WalletView(sellerId, name, shopStatus, currency, Money.fromCents(available),
                Money.fromCents(total - available), Money.fromCents(total), packages.nextSettlement(sellerId, now),
                packages.countBySellerIdAndHeldTrue(sellerId),
                Money.fromCents(payouts.sumBySellerAndStatus(sellerId, PayoutStatus.PAID)),
                open.map(p -> PayoutService.view(p, masked(p.getAccountLast4()))).orElse(null),
                Money.fromCents(minimumPayoutCents), account.orElse(null), blocked, cipher.isConfigured());
    }

    @Transactional(readOnly = true)
    public PageResponse<EntryView> entries(Long sellerId, Set<EntryType> types, int page, int size, boolean forAdmin) {
        PageRequest request = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100));
        Page<LedgerEntry> found = types == null || types.isEmpty()
                ? entries.findBySellerIdOrderByCreatedAtDescIdDesc(sellerId, request)
                : entries.findBySellerIdAndTypeInOrderByCreatedAtDescIdDesc(sellerId, types, request);
        Map<Long, SellerPackage> byId = packagesOf(found.getContent());
        Instant now = Instant.now();
        return new PageResponse<>(found.getContent().stream().map(e -> entry(e, byId.get(e.getPackageId()), now, forAdmin)).toList(),
                found.getTotalElements(), request.getPageNumber(), request.getPageSize());
    }

    @Transactional(readOnly = true)
    public StatementView statement(Long sellerId, String shopName, YearMonth month) {
        Instant from = month.atDay(1).atStartOfDay(zone).toInstant();
        Instant to = month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant();
        String currency = wallets.findById(sellerId).map(SellerWallet::getCurrency).orElse(defaultCurrency);
        String name = shopName != null ? shopName : wallets.findById(sellerId).map(SellerWallet::getSellerName).orElse(null);
        long opening = entries.balanceBefore(sellerId, from);
        long running = opening;
        Map<EntryType, Long> totals = new EnumMap<>(EntryType.class);
        List<StatementLine> lines = new ArrayList<>();
        for (LedgerEntry e : entries.findBySellerIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtAscIdAsc(sellerId, from, to)) {
            running += e.getAmountCents();
            totals.merge(e.getType(), e.getAmountCents(), Long::sum);
            lines.add(new StatementLine(e.getId(), e.getCreatedAt(), e.getType().name(), e.getType().label(),
                    e.getOrderReference(), e.getDescription(), Money.fromCents(e.getAmountCents()), Money.fromCents(running)));
        }
        List<StatementTotal> totalViews = totals.entrySet().stream().filter(t -> t.getValue() != 0)
                .map(t -> new StatementTotal(t.getKey().name(), t.getKey().label(), Money.fromCents(t.getValue()))).toList();
        return new StatementView(sellerId, name, month.toString(), zone.getId(), from, to, currency,
                Money.fromCents(opening), Money.fromCents(running), totalViews, lines);
    }

    /** The statement as a spreadsheet: one row per entry, with the running balance. */
    public String statementCsv(StatementView s) {
        StringBuilder csv = new StringBuilder();
        csv.append("Date,Type,Order,Description,Amount,Balance\r\n");
        csv.append(',').append(cell("Opening balance")).append(",,,,").append(s.opening().toPlainString()).append("\r\n");
        for (StatementLine l : s.lines()) {
            csv.append(cell(CSV_DATE.format(l.date().atZone(zone)))).append(',')
                    .append(cell(l.label())).append(',')
                    .append(cell(l.orderReference() == null ? "" : l.orderReference())).append(',')
                    .append(cell(l.description())).append(',')
                    .append(l.amount().toPlainString()).append(',')
                    .append(l.balance().toPlainString()).append("\r\n");
        }
        csv.append(',').append(cell("Closing balance")).append(",,,,").append(s.closing().toPlainString()).append("\r\n");
        return csv.toString();
    }

    /** An admin credits the shop (the store owes it) or charges it (it owes the store), with the reason. */
    @Transactional
    public EntryView adjust(Long sellerId, Direction direction, BigDecimal amount, String reason, String actor) {
        SellerWallet wallet = wallets.lockById(sellerId).orElseGet(() -> {
            Lookup shop = sellers.byId(sellerId);
            if (shop.found() == Found.GONE) {
                throw new ApiException(HttpStatus.NOT_FOUND, "Shop not found.");
            }
            if (shop.found() == Found.UNAVAILABLE) {
                throw new ApiException(HttpStatus.BAD_GATEWAY, "The shop's details can't be loaded right now. Try again shortly.");
            }
            wallets.saveAndFlush(new SellerWallet(sellerId, shop.shop().name(), defaultCurrency));
            return wallets.lockById(sellerId).orElseThrow();
        });
        long cents = Money.toCents(amount) * (direction == Direction.CREDIT ? 1 : -1);
        LedgerEntry saved = entries.save(new LedgerEntry(sellerId, EntryType.ADJUSTMENT, cents, wallet.getCurrency(), null,
                null, null, null, reason.strip(), actor));
        wallet.touch(null);
        log.info("Adjustment of {} on shop {} by {}", Money.fromCents(cents), sellerId, actor);
        return entry(saved, null, Instant.now(), true);
    }

    // ---- the store's view of every shop ----

    @Transactional(readOnly = true)
    public List<SellerBalanceRow> balances(String q) {
        Instant now = Instant.now();
        Map<Long, long[]> sums = sums(now);
        String query = q == null ? "" : q.strip().toLowerCase(Locale.ROOT);
        return wallets.findAll().stream()
                .filter(w -> query.isEmpty() || String.valueOf(w.getSellerId()).equals(query)
                        || (w.getSellerName() != null && w.getSellerName().toLowerCase(Locale.ROOT).contains(query)))
                .map(w -> {
                    long[] s = sums.getOrDefault(w.getSellerId(), new long[2]);
                    PayoutView open = payouts.findFirstBySellerIdAndStatus(w.getSellerId(), PayoutStatus.REQUESTED)
                            .map(p -> PayoutService.view(p, masked(p.getAccountLast4()))).orElse(null);
                    return new SellerBalanceRow(w.getSellerId(), w.getSellerName(), w.getCurrency(), Money.fromCents(s[1]),
                            Money.fromCents(s[0] - s[1]), open, w.getUpdatedAt());
                })
                .sorted(Comparator.comparing((SellerBalanceRow r) -> r.shopName() == null ? "" : r.shopName(), String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    @Transactional(readOnly = true)
    public FinanceSummary summary(int days) {
        Instant now = Instant.now();
        Instant since = now.minusSeconds(86_400L * days);
        List<EntryType> commission = List.of(EntryType.COMMISSION, EntryType.COMMISSION_REFUND);
        long owedTo = 0;
        long owedBy = 0;
        long pending = 0;
        for (long[] s : sums(now).values()) {
            owedTo += Math.max(s[1], 0);
            owedBy += Math.max(-s[1], 0);
            pending += s[0] - s[1];
        }
        return new FinanceSummary(days, defaultCurrency, Money.fromCents(-entries.sumSince(commission, since)),
                Money.fromCents(-entries.sumSince(commission, Instant.EPOCH)), payouts.countByStatus(PayoutStatus.REQUESTED),
                Money.fromCents(payouts.sumByStatus(PayoutStatus.REQUESTED)), Money.fromCents(payouts.paidSince(since)),
                Money.fromCents(owedTo), Money.fromCents(owedBy), Money.fromCents(pending), wallets.count());
    }

    /** sellerId -> [total, available]. */
    private Map<Long, long[]> sums(Instant now) {
        Map<Long, long[]> sums = new HashMap<>();
        for (Object[] row : entries.balances(now)) {
            sums.put((Long) row[0], new long[]{((Number) row[1]).longValue(), ((Number) row[2]).longValue()});
        }
        return sums;
    }

    private Map<Long, SellerPackage> packagesOf(List<LedgerEntry> list) {
        Set<Long> ids = list.stream().map(LedgerEntry::getPackageId).filter(Objects::nonNull).collect(Collectors.toSet());
        return ids.isEmpty() ? Map.of()
                : packages.findBySubOrderIdIn(ids).stream().collect(Collectors.toMap(SellerPackage::getSubOrderId, Function.identity()));
    }

    private static EntryView entry(LedgerEntry e, SellerPackage pkg, Instant now, boolean forAdmin) {
        boolean available = e.getPackageId() == null || (pkg != null && pkg.isSettled(now));
        Instant on = e.getPackageId() == null ? e.getCreatedAt() : pkg == null || pkg.isHeld() ? null : pkg.getSettlesAt();
        return new EntryView(e.getId(), e.getCreatedAt(), e.getType().name(), e.getType().label(),
                Money.fromCents(e.getAmountCents()), e.getCurrency(), e.getOrderReference(), e.getDescription(), available,
                on, pkg != null && pkg.isHeld(), e.getPayoutId(), forAdmin ? e.getCreatedBy() : null);
    }

    static String masked(String last4) {
        return "•••• " + last4;
    }

    /** A CSV text cell: quoted, and never read as a formula by a spreadsheet. */
    private static String cell(String text) {
        String safe = text == null ? "" : text;
        if (!safe.isEmpty() && "=+-@\t\r".indexOf(safe.charAt(0)) >= 0) {
            safe = "'" + safe;
        }
        return "\"" + safe.replace("\"", "\"\"") + "\"";
    }
}
