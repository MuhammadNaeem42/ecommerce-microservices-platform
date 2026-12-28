package com.dosh.ecommerce.notificationservice.mail;

import com.dosh.ecommerce.notificationservice.entity.EmailMessage;

/** Hands an email to the mail server. */
public interface MailTransport {

    /** False when no mail server is set up: emails then wait. */
    boolean isConfigured();

    /** Throws if the mail server refused the email or could not be reached. */
    void send(EmailMessage message) throws Exception;

    String from();

    /** True when the mail server is the Mailpit test mailbox, which keeps emails instead of delivering them. */
    default boolean isTestMailbox() {
        return false;
    }
}
