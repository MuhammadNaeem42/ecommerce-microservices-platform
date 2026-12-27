package com.ujjaval.ecommerce.paymentservice.web;

import com.ujjaval.ecommerce.paymentservice.dto.OrderDtos.DiscountRequest;
import com.ujjaval.ecommerce.paymentservice.dto.OrderDtos.DiscountView;
import com.ujjaval.ecommerce.paymentservice.service.DiscountService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/admin/discounts")
public class AdminDiscountController {

    private final DiscountService discounts;

    public AdminDiscountController(DiscountService discounts) {
        this.discounts = discounts;
    }

    @GetMapping
    public List<DiscountView> list() {
        return discounts.list();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public DiscountView create(@Valid @RequestBody DiscountRequest request) {
        return discounts.create(request);
    }

    @PutMapping("/{id}")
    public DiscountView update(@PathVariable Long id, @Valid @RequestBody DiscountRequest request) {
        return discounts.update(id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        discounts.delete(id);
    }
}
