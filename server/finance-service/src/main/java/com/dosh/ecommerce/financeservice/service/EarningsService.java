package com.dosh.ecommerce.financeservice.service;

import com.dosh.ecommerce.financeservice.dto.FinanceDtos.Line;
import com.dosh.ecommerce.financeservice.dto.FinanceDtos.PackageEarnings;
import com.dosh.ecommerce.financeservice.dto.FinanceDtos.Refund;
import com.dosh.ecommerce.financeservice.entity.EntryType;
import com.dosh.ecommerce.financeservice.entity.LedgerEntry;
import com.dosh.ecommerce.financeservice.entity.SellerPackage;
import com.dosh.ecommerce.financeservice.entity.SellerPackageLine;
import com.dosh.ecommerce.financeservice.entity.SellerWallet;
import com.dosh.ecommerce.financeservice.exception.ApiException;
import com.dosh.ecommerce.financeservice.repository.LedgerEntryRepository;
import com.dosh.ecommerce.financeservice.repository.SellerPackageRepository;
import com.dosh.ecommerce.financeservice.repository.SellerWalletRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Books what a shop earned from a package. payment-service sends the package's figures whenever they change; this
 * works out what the shop's ledger should hold for it and posts only the difference, so a resend changes nothing
 * and a package that stops being delivered (or gets a refund) is corrected by new entries, never by editing old ones.
 *
 * <p>For a delivered package the shop is credited its items at its own prices (the store pays for its discount
 * codes) and its share of the delivery charge, and charged the store's commission on the items. On a cash order the
 * shop's courier kept the cash, so that is charged too. A refunded return charges the shop the refund and gives back
 * the commission on it.
 */
@Service
public class EarningsService {

    private static final Logger log = LoggerFactory.getLogger(EarningsService.class);

    private final SellerWalletRepository wallets;
    private final SellerPackageRepository packages;
    private final LedgerEntryRepository entries;
    private final CommissionService commission;
    private final String defaultCurrency;

    public EarningsService(SellerWalletRepository wallets, SellerPackageRepository packages, LedgerEntryRepository entries,
                           CommissionService commission, @Value("${finance.currency:usd}") String defaultCurrency) {
        this.wallets = wallets;
        this.packages = packages;
        this.entries = entries;
        this.commission = commission;
        this.defaultCurrency = defaultCurrency;
    }

    private record Wanted(EntryType type, long amountCents, String description) {
    }

    @Transactional
    public void record(Long subOrderId, PackageEarnings e) {
        if (!subOrderId.equals(e.subOrderId())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "The package id doesn't match.");
        }
        String currency = e.currency() == null || e.currency().isBlank() ? defaultCurrency : e.currency().toLowerCase(Locale.ROOT);
        SellerWallet wallet = wallets.lockById(e.sellerId()).orElseGet(() -> {
            wallets.saveAndFlush(new SellerWallet(e.sellerId(), e.sellerName(), currency));
            return wallets.lockById(e.sellerId()).orElseThrow();
        });
        wallet.touch(e.sellerName());

        SellerPackage pkg = packages.findById(subOrderId).orElseGet(() -> new SellerPackage(subOrderId));
        if (pkg.getSellerId() != null && !pkg.getSellerId().equals(e.sellerId())) {
            throw new ApiException(HttpStatus.CONFLICT, "This package belongs to another shop.");
        }
        // the rate of each line is fixed the first time it is seen
        Map<Long, Integer> knownRates = pkg.getLines().stream().filter(l -> l.getOrderItemId() != null)
                .collect(Collectors.toMap(SellerPackageLine::getOrderItemId, SellerPackageLine::getRateBp, (a, b) -> a));
        List<SellerPackageLine> lines = new ArrayList<>();
        long commissionCents = 0;
        for (Line l : e.lines()) {
            int rate = l.orderItemId() != null && knownRates.containsKey(l.orderItemId()) ? knownRates.get(l.orderItemId())
                    : commission.rateFor(e.sellerId(), l.categoryId(), e.placedAt());
            long lineCommission = Money.percentOf(l.lineTotalCents(), rate);
            commissionCents += lineCommission;
            lines.add(new SellerPackageLine(l.orderItemId(), l.productId(), l.productName(), l.option(), l.categoryId(),
                    l.categoryName(), l.quantity(), l.unitPriceCents(), l.lineTotalCents(), rate, lineCommission));
        }
        boolean delivered = "DELIVERED".equals(e.status()) && e.deliveredAt() != null;
        pkg.describe(e.orderId(), e.reference(), e.sellerId(), e.sellerName(), currency, e.paymentMethod(), e.status(),
                e.placedAt(), delivered ? e.deliveredAt() : null, delivered ? e.settlesAt() : null, e.held(),
                e.itemsCents(), e.discountCents(), e.deliveryCents(), e.cashCollectedCents());
        pkg.replaceLines(lines);

        // what the ledger should hold for this package, by figure
        String ref = e.reference();
        Map<String, Wanted> wanted = new LinkedHashMap<>();
        long refunded = 0;
        if (delivered) {
            wanted.put("SALE", new Wanted(EntryType.SALE, e.itemsCents(), "Order #" + ref + ": " + itemsSummary(e.lines())));
            wanted.put("DELIVERY", new Wanted(EntryType.DELIVERY, e.deliveryCents(), "Delivery charge for order #" + ref));
            wanted.put("COMMISSION", new Wanted(EntryType.COMMISSION, -commissionCents,
                    "Commission on order #" + ref + rateNote(lines)));
            wanted.put("CASH", new Wanted(EntryType.CASH_COLLECTED, -e.cashCollectedCents(),
                    "Cash your courier collected for order #" + ref));
            long commissionBack = 0;
            for (Refund r : e.refunds()) {
                refunded += r.amountCents();
                wanted.put("REFUND:" + r.returnId(), new Wanted(EntryType.REFUND, -r.amountCents(),
                        "Refund for return #" + r.returnId() + " of order #" + ref));
                long back = e.itemsCents() == 0 ? 0
                        : Math.floorDiv(Math.multiplyExact(r.amountCents(), commissionCents) + e.itemsCents() / 2, e.itemsCents());
                back = Math.max(0, Math.min(back, commissionCents - commissionBack));
                commissionBack += back;
                wanted.put("COMMISSION_REFUND:" + r.returnId(), new Wanted(EntryType.COMMISSION_REFUND, back,
                        "Commission given back on return #" + r.returnId() + " of order #" + ref));
            }
        }
        pkg.setTotals(delivered ? commissionCents : 0, refunded);
        packages.save(pkg);

        Map<String, Long> posted = new HashMap<>();
        Map<String, EntryType> postedTypes = new HashMap<>();
        for (Object[] row : entries.sumsBySourceKey(subOrderId)) {
            posted.merge((String) row[0], ((Number) row[2]).longValue(), Long::sum);
            postedTypes.putIfAbsent((String) row[0], (EntryType) row[1]);
        }
        int changes = 0;
        for (Map.Entry<String, Wanted> w : wanted.entrySet()) {
            long delta = w.getValue().amountCents() - posted.getOrDefault(w.getKey(), 0L);
            if (delta != 0) {
                String text = posted.containsKey(w.getKey()) ? "Correction: " + w.getValue().description() : w.getValue().description();
                entries.save(new LedgerEntry(e.sellerId(), w.getValue().type(), delta, currency, subOrderId, w.getKey(),
                        null, ref, text, null));
                changes++;
            }
        }
        for (Map.Entry<String, Long> p : posted.entrySet()) {
            if (!wanted.containsKey(p.getKey()) && p.getValue() != 0) {
                EntryType type = postedTypes.getOrDefault(p.getKey(), EntryType.ADJUSTMENT);
                entries.save(new LedgerEntry(e.sellerId(), type, -p.getValue(), currency, subOrderId, p.getKey(), null, ref,
                        "Reversed: order #" + ref + " is no longer marked delivered", null));
                changes++;
            }
        }
        if (changes > 0) {
            log.info("Package {} of shop {}: {} ledger entries", ref, e.sellerId(), changes);
        }
    }

    private static String itemsSummary(List<Line> lines) {
        String text = lines.stream().map(l -> l.quantity() + " × " + l.productName()).collect(Collectors.joining(", "));
        return text.isEmpty() ? "items" : text;
    }

    private static String rateNote(List<SellerPackageLine> lines) {
        List<Integer> rates = lines.stream().map(SellerPackageLine::getRateBp).distinct().toList();
        return rates.size() == 1 ? " (" + Money.percent(rates.getFirst()).toPlainString() + "%)" : "";
    }
}
