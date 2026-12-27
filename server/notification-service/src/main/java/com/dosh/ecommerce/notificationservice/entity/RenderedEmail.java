package com.dosh.ecommerce.notificationservice.entity;

/** An email ready to send: the same content as plain text and as HTML. */
public record RenderedEmail(String subject, String text, String html) {
}
