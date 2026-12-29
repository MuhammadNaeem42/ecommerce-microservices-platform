package com.dosh.ecommerce.paymentservice.web;

import com.dosh.ecommerce.paymentservice.dto.OrderDtos.*;
import com.dosh.ecommerce.paymentservice.service.SellerOrderService;
import com.dosh.ecommerce.paymentservice.service.SellerOrderService.Show;
import com.dosh.ecommerce.paymentservice.service.SubOrderService.Action;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

/** The seller panel: a signed-in seller's own orders and customers (see SellerOrderService). */
@RestController
@RequestMapping("/seller")
public class SellerOrderController {

    private final SellerOrderService orders;

    public SellerOrderController(SellerOrderService orders) {
        this.orders = orders;
    }

    @GetMapping("/orders")
    public PageResponse<SellerOrderRow> list(@RequestParam(defaultValue = "ALL") Show show,
                                             @RequestParam(defaultValue = "") String q,
                                             @RequestParam(defaultValue = "0") int page,
                                             @RequestParam(defaultValue = "20") int size, Authentication auth) {
        return orders.list(auth.getName(), show, q, page, size);
    }

    @GetMapping("/orders/counts")
    public SellerOrderCounts counts(Authentication auth) {
        return orders.counts(auth.getName());
    }

    @GetMapping("/orders/{id}")
    public SellerOrderView get(@PathVariable Long id, Authentication auth) {
        return orders.get(auth.getName(), id);
    }

    @PostMapping("/orders/{id}/accept")
    public SellerOrderView accept(@PathVariable Long id, Authentication auth) {
        return orders.advance(auth.getName(), id, Action.ACCEPT, null);
    }

    @PostMapping("/orders/{id}/pack")
    public SellerOrderView pack(@PathVariable Long id, Authentication auth) {
        return orders.advance(auth.getName(), id, Action.PACK, null);
    }

    /** Ships it, or corrects the courier and tracking number of one already shipped. */
    @PostMapping("/orders/{id}/ship")
    public SellerOrderView ship(@PathVariable Long id, @Valid @RequestBody ShipRequest request, Authentication auth) {
        return orders.advance(auth.getName(), id, Action.SHIP, request);
    }

    @PostMapping("/orders/{id}/deliver")
    public SellerOrderView deliver(@PathVariable Long id, Authentication auth) {
        return orders.advance(auth.getName(), id, Action.DELIVER, null);
    }

    @PostMapping("/orders/{id}/reject")
    public SellerOrderView reject(@PathVariable Long id, @Valid @RequestBody RejectRequest request, Authentication auth) {
        return orders.reject(auth.getName(), id, request);
    }

    @GetMapping("/customers")
    public PageResponse<SellerCustomerRow> customers(@RequestParam(defaultValue = "") String q,
                                                     @RequestParam(defaultValue = "0") int page,
                                                     @RequestParam(defaultValue = "20") int size, Authentication auth) {
        return orders.customers(auth.getName(), q, page, size);
    }

    @GetMapping("/sales")
    public SellerSales sales(@RequestParam(defaultValue = "30") int days, Authentication auth) {
        return orders.sales(auth.getName(), days);
    }
}
