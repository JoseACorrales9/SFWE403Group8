package edu.arizona.gdas;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

@Service
public class InvitationMailer {
    public record Result(String status, String errorCode) {}
    private final String mode;
    private final String from;
    private final ObjectProvider<JavaMailSender> senders;

    public InvitationMailer(@Value("${gdas.mail.mode:preview}") String mode,
                            @Value("${gdas.mail.from:noreply@example.test}") String from,
                            ObjectProvider<JavaMailSender> senders) {
        this.mode = mode;
        this.from = from;
        this.senders = senders;
        if (!mode.equals("preview") && !mode.equals("smtp")) throw new IllegalArgumentException("GDAS_MAIL_MODE must be preview or smtp.");
    }

    public Result send(String recipient, String subject, String body) {
        if (mode.equals("preview")) return new Result("PREVIEW", null);
        try {
            var sender = senders.getIfAvailable();
            if (sender == null) return new Result("FAILED", "SMTP_NOT_CONFIGURED");
            var message = new SimpleMailMessage();
            message.setFrom(from);
            message.setTo(recipient);
            message.setSubject(subject);
            message.setText(body);
            sender.send(message);
            return new Result("SMTP_ACCEPTED", null);
        } catch (RuntimeException failure) {
            // Mail exceptions can contain message contents or credentials. Store only a safe code.
            return new Result("FAILED", "SMTP_SEND_FAILED");
        }
    }
}

