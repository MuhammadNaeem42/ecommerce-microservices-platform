package com.ujjaval.ecommerce.authenticationservice.controller;

import com.ujjaval.ecommerce.authenticationservice.dto.AuthDtos.*;
import com.ujjaval.ecommerce.authenticationservice.entity.Role;
import com.ujjaval.ecommerce.authenticationservice.service.AccountService;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

/** User administration; every route requires the ADMIN role (see SecurityConfig). */
@RestController
@RequestMapping("/admin/users")
public class AdminUserController {

    private final AccountService accounts;

    public AdminUserController(AccountService accounts) {
        this.accounts = accounts;
    }

    @GetMapping
    public PageResponse<UserView> list(@RequestParam(defaultValue = "") String q,
                                       @RequestParam(required = false) Role role,
                                       @RequestParam(required = false) Boolean disabled,
                                       @RequestParam(defaultValue = "0") int page,
                                       @RequestParam(defaultValue = "20") int size) {
        return accounts.search(q, role, disabled, page, size);
    }

    @GetMapping("/stats")
    public UserStats stats() {
        return accounts.stats();
    }

    @PatchMapping("/{id}")
    public UserView update(@PathVariable int id, @RequestBody UpdateUserRequest request,
                           Authentication authentication) {
        return accounts.update(id, request, authentication.getName());
    }
}
