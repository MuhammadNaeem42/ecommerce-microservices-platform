package com.ujjaval.ecommerce.selleraccountservice.controller;

import com.ujjaval.ecommerce.selleraccountservice.dto.*;
import com.ujjaval.ecommerce.selleraccountservice.entity.nosql.SellerAccountNotification;
import com.ujjaval.ecommerce.selleraccountservice.entity.nosql.SellerMessageDetails;
import com.ujjaval.ecommerce.selleraccountservice.entity.nosql.SellerReview;
import com.ujjaval.ecommerce.selleraccountservice.entity.sql.SellerInfo;
import com.ujjaval.ecommerce.selleraccountservice.exception.ApiException;
import com.ujjaval.ecommerce.selleraccountservice.security.JwtUsernameResolver;
import com.ujjaval.ecommerce.selleraccountservice.service.SellerAccountDataService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/sellers")
public class SellerAccountController {

    private final SellerAccountDataService sellerAccountDataService;
    private final JwtUsernameResolver jwtUsernameResolver;
    private final byte[] internalApiKey;

    public SellerAccountController(SellerAccountDataService sellerAccountDataService,
                                   JwtUsernameResolver jwtUsernameResolver,
                                   @Value("${seller.internal-api-key:}") String internalApiKey) {
        this.sellerAccountDataService = sellerAccountDataService;
        this.jwtUsernameResolver = jwtUsernameResolver;
        this.internalApiKey = internalApiKey == null || internalApiKey.isBlank()
                ? null : internalApiKey.getBytes(StandardCharsets.UTF_8);
    }

    /** Opens a seller account for the signed-in user. */
    @PostMapping
    public ResponseEntity<SellerInfo> createSeller(@Valid @RequestBody CreateSellerRequest request,
                                                   @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth) {
        return ResponseEntity.status(HttpStatus.CREATED).body(sellerAccountDataService.createSeller(user(auth), request));
    }

    @GetMapping("/me")
    public SellerInfo mySellerAccount(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth) {
        return sellerAccountDataService.findSellerByUsername(user(auth));
    }

    @GetMapping("/{id}")
    public SellerInfo getSeller(@PathVariable int id) {
        return sellerAccountDataService.findSellerById(id);
    }

    @PutMapping("/{id}")
    public SellerInfo updateSeller(@PathVariable int id, @Valid @RequestBody CreateSellerRequest request,
                                   @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth) {
        return sellerAccountDataService.updateSeller(id, user(auth), request);
    }

    @GetMapping("/{id}/reviews")
    public List<SellerReview> getReviews(@PathVariable int id) {
        return sellerAccountDataService.getReviews(id);
    }

    @PostMapping("/{id}/reviews")
    public ResponseEntity<SellerReview> addReview(@PathVariable int id, @Valid @RequestBody ReviewRequest request,
                                                  @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth) {
        return ResponseEntity.status(HttpStatus.CREATED).body(sellerAccountDataService.addReview(id, user(auth), request));
    }

    @GetMapping("/{id}/notifications")
    public List<SellerAccountNotification> getNotifications(@PathVariable int id,
                                                            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth) {
        return sellerAccountDataService.getNotifications(id, user(auth));
    }

    /** For other services (e.g. order events), authenticated with the X-Internal-Api-Key header. */
    @PostMapping("/{id}/notifications")
    public ResponseEntity<SellerAccountNotification> addNotification(@PathVariable int id,
                                                                     @Valid @RequestBody NotificationRequest request,
                                                                     @RequestHeader(value = "X-Internal-Api-Key", required = false) String key) {
        if (internalApiKey == null) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "INTERNAL_API_KEY is not configured.");
        }
        if (key == null || !MessageDigest.isEqual(internalApiKey, key.getBytes(StandardCharsets.UTF_8))) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Invalid internal API key.");
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(sellerAccountDataService.addNotification(id, request));
    }

    @GetMapping("/{id}/messages")
    public Map<String, List<SellerMessageDetails>> getMessages(@PathVariable int id,
                                                               @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth) {
        return sellerAccountDataService.getMessageThreads(id, user(auth));
    }

    @PostMapping("/{id}/messages")
    public ResponseEntity<MessageResponse> sendMessage(@PathVariable int id, @Valid @RequestBody MessageRequest request,
                                                       @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth) {
        return ResponseEntity.status(HttpStatus.CREATED).body(sellerAccountDataService.sendMessage(id, user(auth), request));
    }

    private String user(String authorization) {
        return jwtUsernameResolver.resolve(authorization)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Sign in to continue."));
    }
}
