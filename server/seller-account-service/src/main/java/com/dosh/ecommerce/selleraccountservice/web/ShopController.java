package com.dosh.ecommerce.selleraccountservice.web;

import com.dosh.ecommerce.selleraccountservice.dto.ShopDtos.*;
import com.dosh.ecommerce.selleraccountservice.security.JwtAuthFilter.TokenDetails;
import com.dosh.ecommerce.selleraccountservice.service.ShopService;
import jakarta.validation.Valid;
import com.dosh.ecommerce.selleraccountservice.entity.DocumentKind;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

/** Shop pages for everyone, and the signed-in seller's own shop. */
@RestController
public class ShopController {

    private final ShopService shops;

    public ShopController(ShopService shops) {
        this.shops = shops;
    }

    @GetMapping("/shops/{slug}")
    public ShopProfile profile(@PathVariable String slug) {
        return shops.profile(slug);
    }

    @GetMapping("/sellers/me")
    public MyShop mine(Authentication auth) {
        return shops.mine(auth.getName());
    }

    /** Apply to sell, or send a rejected application again. */
    @PostMapping("/sellers/me")
    @ResponseStatus(HttpStatus.CREATED)
    public MyShop apply(@Valid @RequestBody ShopRequest request, Authentication auth) {
        Long userId = auth.getDetails() instanceof TokenDetails d ? d.userId() : null;
        return shops.apply(auth.getName(), userId, request);
    }

    @PutMapping("/sellers/me")
    public MyShop edit(@Valid @RequestBody ShopRequest request, Authentication auth) {
        return shops.edit(auth.getName(), request);
    }

    /** The shop page's logo, banner and policies. */
    @PutMapping("/sellers/me/profile")
    public MyShop saveProfile(@Valid @RequestBody ProfileRequest request, Authentication auth) {
        return shops.saveProfile(auth.getName(), request);
    }

    /** Going on holiday (or changing its date or message): the shop's products are hidden until it is back. */
    @PutMapping("/sellers/me/holiday")
    public MyShop startHoliday(@Valid @RequestBody HolidayRequest request, Authentication auth) {
        return shops.startHoliday(auth.getName(), request);
    }

    @DeleteMapping("/sellers/me/holiday")
    public MyShop endHoliday(Authentication auth) {
        return shops.endHoliday(auth.getName());
    }

    /** A verification document: a PDF, JPEG or PNG of at most 10 MB. */
    @PostMapping(path = "/sellers/me/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public DocumentView addDocument(@RequestParam("file") MultipartFile file, @RequestParam DocumentKind kind,
                                    Authentication auth) throws IOException {
        return shops.addDocument(auth.getName(), kind, file.getOriginalFilename(), file.getBytes());
    }

    @DeleteMapping("/sellers/me/documents/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteDocument(@PathVariable Long id, Authentication auth) {
        shops.deleteDocument(auth.getName(), id);
    }

    @GetMapping("/sellers/me/documents/{id}/file")
    public ResponseEntity<byte[]> documentFile(@PathVariable Long id, Authentication auth) {
        return DocumentResponses.download(shops.myDocumentFile(auth.getName(), id));
    }

    /** Sends the documents to the store for checking. */
    @PostMapping("/sellers/me/verification")
    public MyShop submitVerification(Authentication auth) {
        return shops.submitVerification(auth.getName());
    }
}
