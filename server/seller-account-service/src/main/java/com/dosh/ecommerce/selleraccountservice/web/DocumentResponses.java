package com.dosh.ecommerce.selleraccountservice.web;

import com.dosh.ecommerce.selleraccountservice.service.ShopService.DocumentFile;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.nio.charset.StandardCharsets;

/** A verification document sent back as a download that browsers neither cache nor try to run. */
final class DocumentResponses {

    private DocumentResponses() {
    }

    static ResponseEntity<byte[]> download(DocumentFile file) {
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(file.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(file.name(), StandardCharsets.UTF_8).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .cacheControl(CacheControl.noStore().cachePrivate())
                .body(file.bytes());
    }
}
