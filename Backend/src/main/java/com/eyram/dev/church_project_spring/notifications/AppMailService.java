package com.eyram.dev.church_project_spring.notifications;

import com.eyram.dev.church_project_spring.notifications.internal.MailOutbox;

import com.eyram.dev.church_project_spring.shared.BusinessRuleException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * E-mails transactionnels : les OTP synchrones restent fail-closed en production.
 * Les notifications différées sont conservées dans l'outbox, sans SMTP dans la transaction métier.
 */
@Slf4j
@Service
public class AppMailService {

    private final ObjectProvider<JavaMailSender> mailSender;
    private final String from;
    private final boolean failClosed;
    private final MailOutbox outbox;

    public AppMailService(
            ObjectProvider<JavaMailSender> mailSender,
            @Value("${app.mail.from:noreply@missanye.com}") String from,
            @Value("${app.mail.fail-closed:false}") boolean failClosed,
            MailOutbox outbox
    ) {
        this.mailSender = mailSender;
        this.from = from;
        this.failClosed = failClosed;
        this.outbox = outbox;
    }

    public void sendText(String to, String subject, String body) {
        doSend(to, subject, body);
    }

    public void sendTextAsync(String to, String subject, String body) {
        outbox.enqueue(to,subject,body);
    }

    private void doSend(String to, String subject, String body) {
        if (!StringUtils.hasText(to)) {
            return;
        }
        JavaMailSender sender = mailSender.getIfAvailable();
        if (sender == null) {
            if (failClosed) {
                throw new BusinessRuleException(
                        "Service e-mail non configuré. Contactez l'administrateur de la plateforme."
                );
            }
            log.info(
                    "[MAIL-DEV] SMTP non configuré — message non expédié vers {} (sujet: {})",
                    maskRecipient(to),
                    subject
            );
            return;
        }
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(to.trim());
        message.setSubject(subject);
        message.setText(body);
        sender.send(message);
        log.info("E-mail envoyé à {}", maskRecipient(to));
    }

    static String maskRecipient(String value) {
        if (!StringUtils.hasText(value)) {
            return "[absent]";
        }
        String normalized = value.trim();
        int at = normalized.indexOf('@');
        if (at <= 0) {
            return normalized.substring(0, Math.min(2, normalized.length())) + "***";
        }
        return normalized.substring(0, 1) + "***" + normalized.substring(at);
    }
}
