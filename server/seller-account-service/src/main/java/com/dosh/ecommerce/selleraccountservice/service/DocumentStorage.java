package com.dosh.ecommerce.selleraccountservice.service;

import com.dosh.ecommerce.selleraccountservice.exception.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;

/**
 * Keeps sellers' verification documents in a private folder (its own Docker volume), out of reach of the web: they
 * are only ever read back through the owner's or an admin's authenticated request. Files are named by a random id,
 * never by what the seller sent, and only PDFs, JPEGs and PNGs are taken, recognised by their content.
 */
@Component
public class DocumentStorage {

    private static final Logger log = LoggerFactory.getLogger(DocumentStorage.class);
    public static final long MAX_BYTES = 10L * 1024 * 1024;

    public record Stored(String name, String contentType, long size, String sha256) {
    }

    private final Path root;

    public DocumentStorage(@Value("${sellers.documents-dir:/data/documents}") String dir) {
        this.root = Path.of(dir).toAbsolutePath().normalize();
    }

    public Stored store(Long shopId, byte[] bytes) {
        if (bytes.length == 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "The file is empty.");
        }
        if (bytes.length > MAX_BYTES) {
            throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "The file is too big: at most 10 MB.");
        }
        String type = sniff(bytes);
        if (type == null) {
            throw new ApiException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Send a PDF, JPEG or PNG file.");
        }
        String name = shopId + "/" + UUID.randomUUID();
        Path target = resolve(name);
        try {
            Files.createDirectories(target.getParent());
            Files.write(target, bytes, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
        } catch (IOException e) {
            log.error("Could not store a document for shop {}: {}", shopId, e.getMessage());
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "The file couldn't be saved. Try again.");
        }
        return new Stored(name, type, bytes.length, sha256(bytes));
    }

    public byte[] read(String name) {
        try {
            return Files.readAllBytes(resolve(name));
        } catch (IOException e) {
            log.error("Document {} can't be read: {}", name, e.getMessage());
            throw new ApiException(HttpStatus.NOT_FOUND, "This file is missing.");
        }
    }

    public void delete(String name) {
        try {
            Files.deleteIfExists(resolve(name));
        } catch (IOException e) {
            log.warn("Document {} couldn't be deleted: {}", name, e.getMessage());
        }
    }

    /** A stored name, made by this class, always stays inside the folder. */
    private Path resolve(String name) {
        Path path = root.resolve(name).normalize();
        if (!path.startsWith(root)) {
            throw new IllegalArgumentException("Bad document name");
        }
        return path;
    }

    /** The file's real type, from its first bytes; null for anything else. */
    static String sniff(byte[] b) {
        if (b.length >= 5 && b[0] == '%' && b[1] == 'P' && b[2] == 'D' && b[3] == 'F' && b[4] == '-') {
            return "application/pdf";
        }
        if (b.length >= 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') {
            return "image/png";
        }
        if (b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }
        return null;
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
