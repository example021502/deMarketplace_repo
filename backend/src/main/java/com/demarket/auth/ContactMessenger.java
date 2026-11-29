package com.demarket.auth;

import com.demarket.common.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

/**
 * Delivers one-time codes by e-mail (SMTP) or SMS. SMS is delegated to {@link SmsGateway}; plug a country-specific
 * provider in by providing another {@code SmsGateway} bean.
 */
@Service
public class ContactMessenger {

    private static final Logger log = LoggerFactory.getLogger(ContactMessenger.class);

    /** Country specific SMS provider. */
    public interface SmsGateway {
        void send(String e164Number, String text);
    }

    private final ObjectProvider<JavaMailSender> mailSender;
    private final ObjectProvider<SmsGateway> smsGateway;
    private final AppProperties props;

    public ContactMessenger(ObjectProvider<JavaMailSender> mailSender, ObjectProvider<SmsGateway> smsGateway, AppProperties props) {
        this.mailSender = mailSender;
        this.smsGateway = smsGateway;
        this.props = props;
    }

    @Async
    public void sendCode(VerificationCode.Channel channel, String destination, String code, VerificationCode.Purpose purpose) {
        String text = purpose == VerificationCode.Purpose.VERIFY
                ? "Your deMarket verification code is " + code + ". It expires in " + props.getOtp().getTtl().toMinutes() + " minutes."
                : "Your deMarket password reset code is " + code + ". If you did not request this, ignore this message.";
        if (props.getOtp().isLogCodes()) {
            log.info("[DEV] {} code for {}: {}", purpose, destination, code);
        }
        try {
            if (channel == VerificationCode.Channel.EMAIL) {
                JavaMailSender sender = mailSender.getIfAvailable();
                // An empty MAIL_HOST still yields a sender bean (pointing at localhost), so treat it as "not configured".
                if (sender instanceof JavaMailSenderImpl impl && (impl.getHost() == null || impl.getHost().isBlank())) {
                    sender = null;
                }
                if (sender == null) {
                    log.warn("No SMTP server configured; e-mail to {} was not sent", mask(destination));
                    return;
                }
                SimpleMailMessage msg = new SimpleMailMessage();
                msg.setFrom(props.getMail().getFrom());
                msg.setTo(destination);
                msg.setSubject(purpose == VerificationCode.Purpose.VERIFY ? "Verify your deMarket account" : "Reset your deMarket password");
                msg.setText(text);
                sender.send(msg);
            } else {
                SmsGateway gw = smsGateway.getIfAvailable();
                if (gw == null) {
                    log.warn("No SMS gateway configured; SMS to {} was not sent", mask(destination));
                    return;
                }
                gw.send(destination, text);
            }
        } catch (RuntimeException e) {
            log.error("Failed to deliver {} code to {}: {}", channel, mask(destination), e.getMessage());
        }
    }

    private static String mask(String s) {
        if (s == null || s.length() < 5) return "***";
        return s.substring(0, 2) + "***" + s.substring(s.length() - 2);
    }
}
