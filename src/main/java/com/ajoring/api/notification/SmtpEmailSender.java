package com.ajoring.api.notification;

import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;

import java.nio.charset.StandardCharsets;

/**
 * Sends HTML emails over SMTP (Mailpit in dev, ZeptoMail in prod), rendering the
 * body from a Thymeleaf template. When email is disabled by config it no-ops, so
 * tests and offline environments do not attempt a connection.
 */
@Component
public class SmtpEmailSender implements EmailSender {

    private static final Logger log = LoggerFactory.getLogger(SmtpEmailSender.class);

    private final JavaMailSender mailSender;
    private final SpringTemplateEngine templateEngine;
    private final NotificationProperties properties;

    public SmtpEmailSender(JavaMailSender mailSender, SpringTemplateEngine templateEngine,
                           NotificationProperties properties) {
        this.mailSender = mailSender;
        this.templateEngine = templateEngine;
        this.properties = properties;
    }

    @Override
    public void send(EmailMessage message) {
        if (!properties.emailEnabled()) {
            log.info("Email disabled; skipping send of '{}' to {}", message.subject(), message.to());
            return;
        }
        try {
            Context context = new Context();
            context.setVariables(message.variables());
            String html = templateEngine.process(message.templateName(), context);

            MimeMessage mime = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mime, false, StandardCharsets.UTF_8.name());
            helper.setFrom(properties.mailFrom(), properties.mailFromName());
            helper.setTo(message.to());
            helper.setSubject(message.subject());
            helper.setText(html, true);
            mailSender.send(mime);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to send email: " + e.getMessage(), e);
        }
    }
}
