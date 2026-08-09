package com.platform.name.Buisness.Order;

import com.platform.name.Config.CustomerDelivery.CustomerDeliveryProperties;
import org.springframework.http.HttpStatus;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.beans.factory.ObjectProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

@Service
public class CustomerDeliveryEmailService {
    private static final Logger log = LoggerFactory.getLogger(CustomerDeliveryEmailService.class);
    private final CustomerDeliveryProperties properties;
    private final ObjectProvider<JavaMailSender> mailSenderProvider;

    public CustomerDeliveryEmailService(CustomerDeliveryProperties properties, ObjectProvider<JavaMailSender> mailSenderProvider) {
        this.properties = properties;
        this.mailSenderProvider = mailSenderProvider;
    }

    public void requireReady() {
        String readinessProblem = readinessProblem();
        if (readinessProblem != null) {
            log.warn("Customer delivery email is unavailable: {}", readinessProblem);
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Email verification is temporarily unavailable"
            );
        }
    }

    public void sendVerificationCode(String email, String merchantSlug, Long orderId, String accessToken, String code) {
        requireReady();
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(properties.getFromAddress());
        message.setTo(email);
        message.setSubject("Verify access to your digital order");
        message.setText("Your verification code is " + code + ". It expires in "
                + properties.getOtpTtl().toMinutes() + " minutes.\n\n"
                + "Return to your secure order page: " + secureOrderUrl(merchantSlug, orderId, accessToken) + "\n\n"
                + "Do not share this code or link with anyone.");
        send(message);
    }

    public void sendApprovedOrderLink(String email, String merchantSlug, Long orderId, String accessToken) {
        requireReady();
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(properties.getFromAddress());
        message.setTo(email);
        message.setSubject("Your payment was approved");
        message.setText("Your payment has been approved. Use this secure link to access your order and verify your email before revealing any digital code:\n\n"
                + secureOrderUrl(merchantSlug, orderId, accessToken) + "\n\n"
                + "Do not share this link with anyone.");
        send(message);
    }

    public void sendOrderAccessLink(String email, String merchantSlug, Long orderId, String accessToken) {
        requireReady();
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(properties.getFromAddress());
        message.setTo(email);
        message.setSubject("Your secure order link");
        message.setText("Your order was placed successfully. Keep this secure link to return to your order, upload a bank-transfer receipt, or access your digital delivery when it is ready:\n\n"
                + secureOrderUrl(merchantSlug, orderId, accessToken)
                + "\n\nDo not share this link with anyone.");
        send(message);
    }

    private String secureOrderUrl(String merchantSlug, Long orderId, String accessToken) {
        String base = properties.getStorefrontBaseUrl() == null
                ? ""
                : properties.getStorefrontBaseUrl().toString().replaceAll("/+$", "");
        if (base.isBlank() || merchantSlug == null || merchantSlug.isBlank() || orderId == null
                || accessToken == null || accessToken.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Email verification is temporarily unavailable");
        }
        return base + "/store/" + URLEncoder.encode(merchantSlug, StandardCharsets.UTF_8)
                + "/checkout/success?orderId=" + orderId
                + "#access=" + URLEncoder.encode(accessToken, StandardCharsets.UTF_8);
    }

    private JavaMailSender sender() {
        JavaMailSender sender = mailSenderProvider.getIfAvailable();
        if (sender == null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Email verification is temporarily unavailable");
        }
        return sender;
    }

    private void send(SimpleMailMessage message) {
        try {
            sender().send(message);
        } catch (MailException exception) {
            // Never leak provider diagnostics, recipient data, or message content.
            log.warn("Customer delivery email could not be sent because the SMTP provider rejected or could not deliver it");
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Email verification is temporarily unavailable"
            );
        }
    }

    private String readinessProblem() {
        if (!properties.isEmailEnabled()) {
            return "email delivery is disabled";
        }
        if (properties.getFromAddress().isBlank()) {
            return "sender address is not configured";
        }
        if (properties.getOtpHmacKey().isBlank()) {
            return "OTP signing key is not configured";
        }
        if (mailSenderProvider.getIfAvailable() == null) {
            return "SMTP mail sender is not configured";
        }
        return null;
    }
}
