package com.daygenie.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

@Service
@Slf4j
public class EmailService {

    private final JavaMailSender mailSender;

    @Value("${spring.mail.username:}")
    private String fromAddress;

    public EmailService(JavaMailSender mailSender) {
        this.mailSender = mailSender;
    }

    /**
     * Sends a plain-text notification email.
     *
     * Security notes:
     *  - The caller must ALWAYS pass an address sourced from the database
     *    (User.getEmail()), never a value taken directly from client input.
     *  - Subject/body are stripped of CR/LF so nothing can inject extra
     *    email headers (defense in depth on top of JavaMail's own checks).
     *  - Failures are caught and logged rather than propagated, so a single
     *    bad send can't crash the scheduler or leak SMTP details to a user.
     */
    public boolean send(String to, String subject, String body) {
        if (to == null || to.isBlank()) {
            log.warn("Skipped sending email — recipient address was blank");
            return false;
        }
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            if (fromAddress != null && !fromAddress.isBlank()) {
                message.setFrom(fromAddress);
            }
            message.setTo(to);
            message.setSubject(sanitize(subject));
            message.setText(sanitize(body));
            mailSender.send(message);
            log.info("Notification email sent to {}", mask(to));
            return true;
        } catch (Exception e) {
            log.error("Failed to send notification email to {}: {}", mask(to), e.getMessage());
            return false;
        }
    }

    private String sanitize(String input) {
        if (input == null) return "";
        return input.replaceAll("[\\r\\n]", " ").trim();
    }

    /** Avoids writing full email addresses to logs. */
    private String mask(String email) {
        int at = email.indexOf('@');
        if (at <= 1) return "***";
        return email.charAt(0) + "***" + email.substring(at);
    }
}
