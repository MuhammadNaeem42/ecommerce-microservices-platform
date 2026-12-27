package com.dosh.ecommerce.recommendationservice.exception;

import org.springframework.http.HttpStatus;

import java.util.Map;

/** An error whose message (and optional per-field details) is safe to show to the caller. */
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final Map<String, String> details;

    public ApiException(HttpStatus status, String message) {
        this(status, message, null);
    }

    public ApiException(HttpStatus status, String message, Map<String, String> details) {
        super(message);
        this.status = status;
        this.details = details;
    }

    public HttpStatus getStatus() { return status; }
    public Map<String, String> getDetails() { return details; }
}
