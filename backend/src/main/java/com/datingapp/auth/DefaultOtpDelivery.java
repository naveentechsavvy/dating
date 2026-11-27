package com.datingapp.auth;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

/**
 * Email codes are sent over SMTP (Mailpit catches them locally). No SMS provider is integrated, so SMS
 * codes are a <strong>mock</strong>: they are written to the server log, and only when
 * {@code app.otp.sms-mock-enabled=true}. With the mock off, phone sign-up is refused before this is reached.
 */
@Component
class DefaultOtpDelivery implements OtpDelivery {

    private static final Logger log = LoggerFactory.getLogger(DefaultOtpDelivery.class);

    private final JavaMailSender mailSender;
    private final AuthProperties.Otp properties;

    DefaultOtpDelivery(JavaMailSender mailSender, AuthProperties.Otp properties) {
        this.mailSender = mailSender;
        this.properties = properties;
    }

    @Override
    public void send(OtpChannel channel, String destination, OtpPurpose purpose, String code) {
        if (channel == OtpChannel.EMAIL) {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(properties.mailFrom());
            message.setTo(destination);
            message.setSubject(subject(purpose));
            message.setText(body(purpose, code));
            mailSender.send(message);
            return;
        }
        if (!properties.smsMockEnabled()) {
            throw new IllegalStateException("No SMS provider is configured");
        }
        log.warn("[MOCK SMS - development only] {} code for {}: {}", purpose, maskPhone(destination), code);
    }

    private static String subject(OtpPurpose purpose) {
        return purpose == OtpPurpose.PASSWORD_RESET
                ? "Reset your Dating App password"
                : "Your Dating App verification code";
    }

    private String body(OtpPurpose purpose, String code) {
        long minutes = properties.ttl().toMinutes();
        String action = purpose == OtpPurpose.PASSWORD_RESET ? "reset your password" : "verify your account";
        return """
                Your code to %s is: %s

                It expires in %d minutes. If you didn't request this, you can ignore this email.
                Never share this code with anyone.
                """.formatted(action, code, minutes);
    }

    private static String maskPhone(String phone) {
        return phone.length() <= 4 ? "****" : "*".repeat(phone.length() - 4) + phone.substring(phone.length() - 4);
    }
}
