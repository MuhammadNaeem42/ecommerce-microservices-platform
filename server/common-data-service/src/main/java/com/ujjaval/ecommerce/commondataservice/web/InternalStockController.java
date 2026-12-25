package com.ujjaval.ecommerce.commondataservice.web;

import com.ujjaval.ecommerce.commondataservice.dto.CatalogDtos.*;
import com.ujjaval.ecommerce.commondataservice.service.StockService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

/** Called by payment-service with the shared X-Internal-Api-Key header. */
@RestController
@RequestMapping("/internal/stock")
public class InternalStockController {

    private final StockService stock;

    public InternalStockController(StockService stock) {
        this.stock = stock;
    }

    @PostMapping("/reserve")
    public StockResult reserve(@Valid @RequestBody ReserveRequest request) {
        return stock.reserve(request);
    }

    @PostMapping("/release")
    public StockResult release(@Valid @RequestBody ReleaseRequest request) {
        return stock.release(request);
    }
}
