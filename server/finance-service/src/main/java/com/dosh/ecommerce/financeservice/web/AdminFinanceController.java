package com.dosh.ecommerce.financeservice.web;

import com.dosh.ecommerce.financeservice.client.SellerClient;
import com.dosh.ecommerce.financeservice.client.SellerClient.Found;
import com.dosh.ecommerce.financeservice.client.SellerClient.Lookup;
import com.dosh.ecommerce.financeservice.dto.FinanceDtos.*;
import com.dosh.ecommerce.financeservice.entity.CommissionScope;
import com.dosh.ecommerce.financeservice.entity.PayoutStatus;
import com.dosh.ecommerce.financeservice.exception.ApiException;
import com.dosh.ecommerce.financeservice.service.CommissionService;
import com.dosh.ecommerce.financeservice.service.PayoutService;
import com.dosh.ecommerce.financeservice.service.WalletService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Locale;

/** The store's side: commission rates, every shop's balance and ledger, adjustments and payouts to pay. */
@RestController
@RequestMapping("/admin/finance")
public class AdminFinanceController {

    private final WalletService wallets;
    private final PayoutService payouts;
    private final CommissionService commission;
    private final SellerClient sellers;

    public AdminFinanceController(WalletService wallets, PayoutService payouts, CommissionService commission,
                                  SellerClient sellers) {
        this.wallets = wallets;
        this.payouts = payouts;
        this.commission = commission;
        this.sellers = sellers;
    }

    @GetMapping("/summary")
    public FinanceSummary summary(@RequestParam(defaultValue = "30") int days) {
        if (days < 1 || days > 366) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Choose 1 to 366 days.");
        }
        return wallets.summary(days);
    }

    // ---- shops ----

    @GetMapping("/sellers")
    public List<SellerBalanceRow> sellers(@RequestParam(defaultValue = "") String q) {
        return wallets.balances(q);
    }

    @GetMapping("/sellers/{id}")
    public SellerFinance seller(@PathVariable Long id) {
        Lookup shop = sellers.byId(id);
        if (shop.found() == Found.GONE) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Shop not found.");
        }
        WalletView wallet = wallets.view(id, shop.shop() == null ? null : shop.shop().name(), null);
        // the shop's status, for the admins (no payout advice: that is the shop's)
        WalletView withStatus = new WalletView(wallet.sellerId(), wallet.shopName(),
                shop.shop() == null ? null : shop.shop().status(), wallet.currency(), wallet.available(), wallet.pending(),
                wallet.balance(), wallet.nextRelease(), wallet.heldByReturns(), wallet.paidOut(), wallet.openPayout(),
                wallet.minimumPayout(), wallet.bankAccount(), null, wallet.bankDetailsAvailable());
        return new SellerFinance(withStatus, commission.forSeller(id));
    }

    @GetMapping("/sellers/{id}/entries")
    public PageResponse<EntryView> entries(@PathVariable Long id, @RequestParam(required = false) String type,
                                           @RequestParam(defaultValue = "0") int page,
                                           @RequestParam(defaultValue = "25") int size) {
        return wallets.entries(id, Months.types(type), page, size, true);
    }

    @GetMapping("/sellers/{id}/statement")
    public StatementView statement(@PathVariable Long id, @RequestParam(required = false) String month) {
        return wallets.statement(id, null, Months.parse(month, wallets.zone()));
    }

    @GetMapping("/sellers/{id}/statement.csv")
    public ResponseEntity<String> statementCsv(@PathVariable Long id, @RequestParam(required = false) String month) {
        StatementView statement = wallets.statement(id, null, Months.parse(month, wallets.zone()));
        return Months.csv(statement.shopName() == null ? "shop-" + id : statement.shopName(), statement,
                wallets.statementCsv(statement));
    }

    @PostMapping("/sellers/{id}/adjustments")
    public ResponseEntity<EntryView> adjust(@PathVariable Long id, @Valid @RequestBody AdjustmentRequest body,
                                            Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(wallets.adjust(id, body.direction(), body.amount(), body.reason(), auth.getName()));
    }

    // ---- payouts ----

    @GetMapping("/payouts")
    public PageResponse<PayoutView> payouts(@RequestParam(required = false) String status,
                                            @RequestParam(defaultValue = "0") int page,
                                            @RequestParam(defaultValue = "25") int size) {
        PayoutStatus wanted;
        try {
            wanted = status == null || status.isBlank() || "ALL".equalsIgnoreCase(status) ? null
                    : PayoutStatus.valueOf(status.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Unknown payout status.");
        }
        return payouts.list(wanted, page, size);
    }

    @GetMapping("/payouts/counts")
    public PayoutCounts counts() {
        return payouts.counts();
    }

    @GetMapping("/payouts/{id}")
    public PayoutView payout(@PathVariable Long id) {
        return payouts.detail(id);
    }

    @PostMapping("/payouts/{id}/paid")
    public PayoutView paid(@PathVariable Long id, @Valid @RequestBody PaidRequest body, Authentication auth) {
        return payouts.markPaid(id, body.reference(), body.note(), auth.getName());
    }

    @PostMapping("/payouts/{id}/reject")
    public PayoutView reject(@PathVariable Long id, @Valid @RequestBody RejectRequest body, Authentication auth) {
        return payouts.reject(id, body.reason(), auth.getName());
    }

    // ---- commission ----

    @GetMapping("/commission")
    public CommissionView commission() {
        return commission.current();
    }

    @PutMapping("/commission/standard")
    public CommissionView setStandard(@Valid @RequestBody RateRequest body, Authentication auth) {
        return commission.set(CommissionScope.DEFAULT, null, null, body.rate(), auth.getName());
    }

    @PutMapping("/commission/categories/{id}")
    public CommissionView setCategory(@PathVariable Long id, @Valid @RequestBody RateRequest body, Authentication auth) {
        return commission.set(CommissionScope.CATEGORY, id, body.name(), body.rate(), auth.getName());
    }

    @DeleteMapping("/commission/categories/{id}")
    public CommissionView removeCategory(@PathVariable Long id, Authentication auth) {
        return commission.remove(CommissionScope.CATEGORY, id, auth.getName());
    }

    @PutMapping("/commission/sellers/{id}")
    public CommissionView setSeller(@PathVariable Long id, @Valid @RequestBody RateRequest body, Authentication auth) {
        Lookup shop = sellers.byId(id);
        if (shop.found() == Found.GONE) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Shop not found.");
        }
        String name = shop.shop() != null ? shop.shop().name() : body.name();
        return commission.set(CommissionScope.SELLER, id, name, body.rate(), auth.getName());
    }

    @DeleteMapping("/commission/sellers/{id}")
    public CommissionView removeSeller(@PathVariable Long id, Authentication auth) {
        return commission.remove(CommissionScope.SELLER, id, auth.getName());
    }
}
