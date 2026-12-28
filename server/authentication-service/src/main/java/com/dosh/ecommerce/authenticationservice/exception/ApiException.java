package com.dosh.ecommerce.authenticationservice.exception;

import java.util.Map;

import org.springframework.http.HttpStatus;

/** An error whose message is safe to show to the caller. */
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final Map<String, String> details;

    public ApiException(HttpStatus status, String message) {
        this(status, message, Map.of());
    }

    /** details: field name → message, shown next to that field in the form. */
    public ApiException(HttpStatus status, String message, Map<String, String> details) {
        super(message);
        this.status = status;
        this.details = Map.copyOf(details);
    }

    public HttpStatus getStatus() {
        return status;
    }

    public Map<String, String> getDetails() {
        return details;
    }
}
