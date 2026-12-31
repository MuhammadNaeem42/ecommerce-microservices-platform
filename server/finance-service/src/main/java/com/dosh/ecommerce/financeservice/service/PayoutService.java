package com.dosh.ecommerce.financeservice.service;

import com.dosh.ecommerce.financeservice.client.SellerClient.Shop;
import com.dosh.ecommerce.financeservice.dto.FinanceDtos.AccountView;
import com.dosh.ecommerce.financeservice.dto.FinanceDtos.BankAccountRequest;
import com.dosh.ecommerce.financeservice.dto.FinanceDtos.PageResponse;
import com.dosh.ecommerce.financeservice.dto.FinanceDtos.PayoutCounts;
import com.dosh.ecommerce.financeservice.dto.FinanceDtos.PayoutView;
import com.dosh.ecommerce.financeservice.entity.EntryType;
import com.dosh.ecommerce.financeservice.entity.LedgerEntry;
import com.dosh.ecommerce.financeservice.entity.Payout;
import com.dosh.ecommerce.financeservice.entity.PayoutAccount;
import com.dosh.ecommerce.financeservice.entity.PayoutStatus;
import com.dosh.ecommerce.financeservice.entity.SellerWallet;
import com.dosh.ecommerce.financeservice.exception.ApiException;
import com.dosh.ecommerce.financeservice.repository.LedgerEntryRepository;
import com.dosh.ecommerce.financeservice.repository.PayoutAccountRepository;
import com.dosh.ecommerce.financeservice.repository.PayoutRepository;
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
import java.util.Locale;
import java.util.Map;

/**
 * Bank details and payouts. A shop asks for (part of) its available balance; the store's admins send the money by
 * bank transfer and record it with the transfer's reference, or reject the request with the reason.
 */
@Service
public class PayoutService {

    private static final Logger log = LoggerFactory.getLogger(PayoutService.class);

    private final SellerWalletRepository wallets;
    private final PayoutRepository payouts;
    private final PayoutAccountRepository accounts;
    private final LedgerEntryRepository entries;
    private final FieldCipher cipher;
    private final WalletService walletService;
    private final String defaultCurrency;

    public PayoutService(SellerWalletRepository wallets, PayoutRepository payouts, PayoutAccountRepository accounts,
                         LedgerEntryRepository entries, FieldCipher cipher, WalletService walletService,
                         @Value("${finance.currency:usd}") String defaultCurrency) {
        this.wallets = wallets;
        this.payouts = payouts;
        this.accounts = accounts;
        this.entries = entries;
        this.cipher = cipher;
        this.walletService = walletService;
        this.defaultCurrency = defaultCurrency;
    }

    // ---- the shop ----

    @Transactional
    public AccountView saveAccount(Shop shop, BankAccountRequest r, String actor) {
        String number = r.accountNumber().replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
        if (!number.matches("[A-Z0-9]{6,34}")) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Enter the account number or IBAN: 6 to 34 letters and digits.",
                    Map.of("accountNumber", "6 to 34 letters and digits"));
        }
        String encrypted = cipher.encrypt(number);
        if (wallets.findById(shop.id()).isEmpty()) {
            wallets.save(new SellerWallet(shop.id(), shop.name(), defaultCurrency));
        }
        PayoutAccount account = accounts.findById(shop.id()).orElseGet(() -> new PayoutAccount(shop.id()));
        account.update(r.accountTitle().strip(), r.bankName().strip(), encrypted, number.substring(number.length() - 4), actor);
        accounts.save(account);
        log.info("Bank details of shop {} changed by {}", shop.id(), actor);
        return new AccountView(account.getAccountTitle(), account.getBankName(),
                WalletService.masked(account.getAccountLast4()), account.getUpdatedAt());
    }

    @Transactional
    public PayoutView request(Shop shop, BigDecimal amount, String actor) {
        if (!"APPROVED".equals(shop.status())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Payouts are paused while your shop is suspended.");
        }
        if (!shop.verified()) {
            throw new ApiException(HttpStatus.FORBIDDEN,
                    "Verify your shop to be paid out: send your identity documents from Shop settings.");
        }
        SellerWallet wallet = wallets.lockById(shop.id())
                .orElseThrow(() -> new ApiException(HttpStatus.CONFLICT, "Nothing is available to pay out yet."));
        PayoutAccount account = accounts.findById(shop.id())
                .orElseThrow(() -> new ApiException(HttpStatus.CONFLICT, "Add your bank account first."));
        if (!cipher.isConfigured()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "Payouts are switched off on this store for now.");
        }
        payouts.findFirstBySellerIdAndStatus(shop.id(), PayoutStatus.REQUESTED).ifPresent(p -> {
            throw new ApiException(HttpStatus.CONFLICT, "You already have a payout request waiting.");
        });
        long cents = Money.toCents(amount);
        long available = entries.available(shop.id(), Instant.now());
        if (cents < walletService.minimumPayoutCents()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "The smallest payout is "
                    + Money.format(walletService.minimumPayoutCents(), wallet.getCurrency()) + ".",
                    Map.of("amount", "At least " + Money.format(walletService.minimumPayoutCents(), wallet.getCurrency())));
        }
        if (cents > available) {
            String message = available <= 0 ? "Nothing is available to pay out yet."
                    : "You can ask for at most " + Money.format(available, wallet.getCurrency()) + ".";
            throw new ApiException(HttpStatus.BAD_REQUEST, message, Map.of("amount", message));
        }
        Payout payout = payouts.save(new Payout(shop.id(), shop.name(), cents, wallet.getCurrency(), account, actor));
        entries.save(new LedgerEntry(shop.id(), EntryType.PAYOUT, -cents, wallet.getCurrency(), null, null, payout.getId(),
                null, "Payout #" + payout.getId() + " to " + account.getBankName() + " " + WalletService.masked(account.getAccountLast4()),
                actor));
        wallet.touch(shop.name());
        log.info("Shop {} asked for payout {} of {}", shop.id(), payout.getId(), Money.fromCents(cents));
        return view(payout, WalletService.masked(payout.getAccountLast4()));
    }

    @Transactional
    public PayoutView cancel(Long sellerId, Long payoutId, String actor) {
        SellerWallet wallet = wallets.lockById(sellerId).orElseThrow(PayoutService::notFound);
        Payout payout = payouts.findById(payoutId).filter(p -> p.getSellerId().equals(sellerId)).orElseThrow(PayoutService::notFound);
        requireRequested(payout);
        payout.decide(PayoutStatus.CANCELLED, actor, null, null);
        entries.save(new LedgerEntry(sellerId, EntryType.PAYOUT_RETURNED, payout.getAmountCents(), payout.getCurrency(), null,
                null, payout.getId(), null, "Payout #" + payout.getId() + " cancelled", actor));
        wallet.touch(null);
        return view(payout, WalletService.masked(payout.getAccountLast4()));
    }

    @Transactional(readOnly = true)
    public PageResponse<PayoutView> forSeller(Long sellerId, int page, int size) {
        PageRequest request = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100));
        return page(payouts.findBySellerIdOrderByRequestedAtDescIdDesc(sellerId, request), request);
    }

    // ---- the store ----

    @Transactional(readOnly = true)
    public PageResponse<PayoutView> list(PayoutStatus status, int page, int size) {
        PageRequest request = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100));
        return page(status == null ? payouts.findAllByOrderByRequestedAtDescIdDesc(request)
                : payouts.findByStatusOrderByRequestedAtAscIdAsc(status, request), request);
    }

    /** With the full account number: the admins need it to make the transfer. */
    @Transactional(readOnly = true)
    public PayoutView detail(Long id) {
        Payout payout = payouts.findById(id).orElseThrow(PayoutService::notFound);
        return view(payout, cipher.decrypt(payout.getAccountNumberEncrypted()));
    }

    @Transactional
    public PayoutView markPaid(Long id, String reference, String note, String actor) {
        Payout payout = payouts.findById(id).orElseThrow(PayoutService::notFound);
        wallets.lockById(payout.getSellerId());
        requireRequested(payout);
        payout.decide(PayoutStatus.PAID, actor, reference.strip(), note == null || note.isBlank() ? null : note.strip());
        log.info("Payout {} of shop {} paid by {}", id, payout.getSellerId(), actor);
        return view(payout, cipher.isConfigured() ? cipher.decrypt(payout.getAccountNumberEncrypted())
                : WalletService.masked(payout.getAccountLast4()));
    }

    @Transactional
    public PayoutView reject(Long id, String reason, String actor) {
        Payout payout = payouts.findById(id).orElseThrow(PayoutService::notFound);
        SellerWallet wallet = wallets.lockById(payout.getSellerId()).orElseThrow(PayoutService::notFound);
        requireRequested(payout);
        payout.decide(PayoutStatus.REJECTED, actor, null, reason.strip());
        entries.save(new LedgerEntry(payout.getSellerId(), EntryType.PAYOUT_RETURNED, payout.getAmountCents(),
                payout.getCurrency(), null, null, payout.getId(), null,
                "Payout #" + payout.getId() + " rejected: " + reason.strip(), actor));
        wallet.touch(null);
        log.info("Payout {} of shop {} rejected by {}", id, payout.getSellerId(), actor);
        return view(payout, WalletService.masked(payout.getAccountLast4()));
    }

    @Transactional(readOnly = true)
    public PayoutCounts counts() {
        return new PayoutCounts(payouts.countByStatus(PayoutStatus.REQUESTED));
    }

    static PayoutView view(Payout p, String accountNumber) {
        return new PayoutView(p.getId(), p.getSellerId(), p.getSellerName(), Money.fromCents(p.getAmountCents()),
                p.getCurrency(), p.getStatus().name(), p.getAccountTitle(), p.getBankName(), accountNumber,
                p.getRequestedAt(), p.getRequestedBy(), p.getDecidedAt(), p.getDecidedBy(), p.getTransferReference(),
                p.getNote());
    }

    private static PageResponse<PayoutView> page(Page<Payout> found, PageRequest request) {
        return new PageResponse<>(found.getContent().stream().map(p -> view(p, WalletService.masked(p.getAccountLast4()))).toList(),
                found.getTotalElements(), request.getPageNumber(), request.getPageSize());
    }

    private static void requireRequested(Payout payout) {
        if (payout.getStatus() != PayoutStatus.REQUESTED) {
            throw new ApiException(HttpStatus.CONFLICT, "This payout is already " + payout.getStatus().name().toLowerCase(Locale.ROOT) + ".");
        }
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "Payout not found.");
    }
}
