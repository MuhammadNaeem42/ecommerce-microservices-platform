package com.dosh.ecommerce.notificationservice.mail;

import com.dosh.ecommerce.notificationservice.entity.EmailMessage;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;

/** Sends through the SMTP server in SMTP_HOST (Spring's JavaMailSender exists only when a host is set). */
@Component
public class SmtpMailTransport implements MailTransport {

    private static final Logger log = LoggerFactory.getLogger(SmtpMailTransport.class);

    private final JavaMailSender sender;
    private final String from;
    private final String storeName;
    private final boolean testMailbox;

    public SmtpMailTransport(ObjectProvider<JavaMailSender> sender, @Value("${notifications.from}") String from,
                             @Value("${notifications.store-name:Storefront}") String storeName,
                             @Value("${spring.mail.host:}") String host) {
        this.sender = sender.getIfAvailable();
        this.from = from.trim();
        this.storeName = storeName.trim();
        // the compose file's default: docker-compose.yml runs Mailpit under this name
        this.testMailbox = "mailpit".equalsIgnoreCase(host.trim());
        if (this.sender == null) {
            log.warn("SMTP_HOST is not set: emails are kept and sent once a mail server is configured.");
        }
    }

    @Override
    public boolean isConfigured() {
        return sender != null;
    }

    @Override
    public boolean isTestMailbox() {
        return sender != null && testMailbox;
    }

    @Override
    public String from() {
        return from;
    }

    @Override
    public void send(EmailMessage m) throws Exception {
        MimeMessage mime = sender.createMimeMessage();
        MimeMessageHelper helper = new MimeMessageHelper(mime, true, StandardCharsets.UTF_8.name());
        InternetAddress sender = new InternetAddress(from, true);
        if (sender.getPersonal() == null && !storeName.isEmpty()) {
            sender.setPersonal(storeName, StandardCharsets.UTF_8.name());
        }
        helper.setFrom(sender);
        helper.setTo(m.getRecipient());
        helper.setSubject(m.getSubject());
        helper.setText(m.getTextBody(), m.getHtmlBody());
        this.sender.send(mime);
    }
}
