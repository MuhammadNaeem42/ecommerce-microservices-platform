package com.dosh.ecommerce.financeservice.web;

import com.dosh.ecommerce.financeservice.client.SellerClient.Shop;
import com.dosh.ecommerce.financeservice.dto.FinanceDtos.*;
import com.dosh.ecommerce.financeservice.service.CommissionService;
import com.dosh.ecommerce.financeservice.service.PayoutService;
import com.dosh.ecommerce.financeservice.service.SellerAccess;
import com.dosh.ecommerce.financeservice.service.WalletService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

/** A shop's own money: balance, ledger, statements, bank details and payouts. */
@RestController
@RequestMapping("/seller/finance")
public class SellerFinanceController {

    private final SellerAccess access;
    private final WalletService wallets;
    private final PayoutService payouts;
    private final CommissionService commission;

    public SellerFinanceController(SellerAccess access, WalletService wallets, PayoutService payouts,
                                   CommissionService commission) {
        this.access = access;
        this.wallets = wallets;
        this.payouts = payouts;
        this.commission = commission;
    }

    @GetMapping
    public SellerFinance overview(Authentication auth) {
        Shop shop = access.current(auth);
        return new SellerFinance(wallets.view(shop.id(), shop.name(), shop.status(), shop.verified()), commission.forSeller(shop.id()));
    }

    @GetMapping("/entries")
    public PageResponse<EntryView> entries(@RequestParam(required = false) String type,
                                           @RequestParam(defaultValue = "0") int page,
                                           @RequestParam(defaultValue = "25") int size, Authentication auth) {
        return wallets.entries(access.current(auth).id(), Months.types(type), page, size, false);
    }

    @GetMapping("/statement")
    public StatementView statement(@RequestParam(required = false) String month, Authentication auth) {
        Shop shop = access.current(auth);
        return wallets.statement(shop.id(), shop.name(), Months.parse(month, wallets.zone()));
    }

    @GetMapping("/statement.csv")
    public ResponseEntity<String> statementCsv(@RequestParam(required = false) String month, Authentication auth) {
        Shop shop = access.current(auth);
        StatementView statement = wallets.statement(shop.id(), shop.name(), Months.parse(month, wallets.zone()));
        return Months.csv(shop.slug() == null ? shop.name() : shop.slug(), statement, wallets.statementCsv(statement));
    }

    @PutMapping("/bank-account")
    public AccountView saveBankAccount(@Valid @RequestBody BankAccountRequest body, Authentication auth) {
        return payouts.saveAccount(access.current(auth), body, auth.getName());
    }

    @GetMapping("/payouts")
    public PageResponse<PayoutView> payouts(@RequestParam(defaultValue = "0") int page,
                                            @RequestParam(defaultValue = "20") int size, Authentication auth) {
        return payouts.forSeller(access.current(auth).id(), page, size);
    }

    @PostMapping("/payouts")
    public ResponseEntity<PayoutView> requestPayout(@Valid @RequestBody PayoutRequest body, Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED).body(payouts.request(access.current(auth), body.amount(), auth.getName()));
    }

    @PostMapping("/payouts/{id}/cancel")
    public PayoutView cancel(@PathVariable Long id, Authentication auth) {
        return payouts.cancel(access.current(auth).id(), id, auth.getName());
    }
}
