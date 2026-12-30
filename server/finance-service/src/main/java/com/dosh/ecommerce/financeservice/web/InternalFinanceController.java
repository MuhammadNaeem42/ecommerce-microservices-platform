package com.dosh.ecommerce.financeservice.web;

import com.dosh.ecommerce.financeservice.dto.FinanceDtos.PackageEarnings;
import com.dosh.ecommerce.financeservice.service.EarningsService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** Called by payment-service with what a shop earned from a package (sent again whenever it changes). */
@RestController
@RequestMapping("/internal/finance")
public class InternalFinanceController {

    private final EarningsService earnings;

    public InternalFinanceController(EarningsService earnings) {
        this.earnings = earnings;
    }

    @PutMapping("/packages/{id}")
    public ResponseEntity<Void> packageEarnings(@PathVariable Long id, @Valid @RequestBody PackageEarnings body) {
        earnings.record(id, body);
        return ResponseEntity.noContent().build();
    }
}
