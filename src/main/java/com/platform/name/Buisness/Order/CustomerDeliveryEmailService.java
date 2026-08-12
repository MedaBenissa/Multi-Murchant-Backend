package com.platform.name.Buisness.Order;

import com.platform.name.Config.CustomerDelivery.CustomerDeliveryProperties;
import com.platform.name.Domain.Order.OrderStatus;
import com.platform.name.Domain.Order.PaymentMethod;
import com.platform.name.Domain.Order.PaymentStatus;
import com.platform.name.Persistence.Entity.Order.OrderEntity;
import com.platform.name.Persistence.Entity.Order.OrderItemEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.scheduling.annotation.Async;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Locale;
import java.time.Duration;

@Service
public class CustomerDeliveryEmailService {
    private static final Logger log = LoggerFactory.getLogger(CustomerDeliveryEmailService.class);
    private static final URI RESEND_EMAILS_URI = URI.create("https://api.resend.com/emails");
    private final CustomerDeliveryProperties properties;
    private final HttpClient resendHttpClient;

    public CustomerDeliveryEmailService(CustomerDeliveryProperties properties) {
        this.properties = properties;
        this.resendHttpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    public void requireReady() {
        String readinessProblem = readinessProblem();
        if (readinessProblem != null) {
            log.warn("Customer delivery email is unavailable: {}", readinessProblem);
            throw unavailable();
        }
    }

    /** OTP delivery is deliberately synchronous: the caller must know whether it was sent. */
    public void sendVerificationCode(
            String email, String merchantName, String merchantSlug, Long orderId, String accessToken, String code
    ) {
        requireReady();
        String link = secureOrderUrl(merchantSlug, orderId, accessToken);
        String minutes = String.valueOf(properties.getOtpTtl().toMinutes());
        String html = page(
                merchantName,
                "تأكيد هويتك", "Verify your identity",
                "نحتاج إلى تأكيد هويتك قبل إظهار محتوى طلبك الرقمي.",
                "We need to confirm your identity before revealing your digital order.",
                "<div style=\"margin:24px 0;background:#0b1327;border:1px solid #34446a;border-radius:12px;padding:18px;text-align:center\">"
                        + "<div style=\"color:#9faed0;font-size:12px\">رمز التحقق · VERIFICATION CODE</div>"
                        + "<div dir=\"ltr\" style=\"font-size:32px;letter-spacing:8px;font-weight:800;margin-top:9px\">" + escape(code) + "</div></div>"
                        + "<p style=\"color:#aebbd9;font-size:13px;line-height:1.7\">صالح لمدة " + minutes + " دقائق فقط. لا تشارك الرمز أو الرابط مع أي شخص.<br><span dir=\"ltr\">Valid for " + minutes + " minutes. Never share this code or link.</span></p>",
                link, "فتح الطلب بأمان", "Open secure order"
        );
        sendRequired(email, "رمز التحقق لطلبك #" + orderId + " | SmartMasar",
                "Your verification code is " + code + ". Valid for " + minutes + " minutes.\n" + link, html);
    }

    @Async("customerDeliveryEmailExecutor")
    public void sendOrderConfirmation(OrderEntity order, String merchantName, String merchantSlug, String accessToken) {
        sendOrderNotice(order, merchantName, merchantSlug, accessToken, Notice.OrderPlaced);
    }

    @Async("customerDeliveryEmailExecutor")
    public void sendOrderStatusUpdate(
            OrderEntity order, String merchantName, String merchantSlug, String accessToken, OrderStatus status
    ) {
        Notice notice = switch (status) {
            case Confirmed -> Notice.OrderConfirmed;
            case Completed -> Notice.OrderCompleted;
            case Cancelled -> Notice.OrderCancelled;
            case Pending -> null;
        };
        if (notice != null) sendOrderNotice(order, merchantName, merchantSlug, accessToken, notice);
    }

    @Async("customerDeliveryEmailExecutor")
    public void sendPaymentStatusUpdate(
            OrderEntity order, String merchantName, String merchantSlug, String accessToken, PaymentStatus status
    ) {
        Notice notice = switch (status) {
            case Paid -> Notice.PaymentApproved;
            case Failed -> Notice.PaymentRejected;
            case Refunded -> Notice.PaymentRefunded;
            case Cancelled -> Notice.PaymentCancelled;
            case Pending, AwaitingReview -> null;
        };
        if (notice != null) sendOrderNotice(order, merchantName, merchantSlug, accessToken, notice);
    }

    private void sendOrderNotice(
            OrderEntity order, String merchantName, String merchantSlug, String accessToken, Notice notice
    ) {
        if (order == null || order.getCustomerEmail() == null || order.getCustomerEmail().isBlank()) return;
        try {
            requireReady();
            String link = secureOrderUrl(merchantSlug, order.getId(), accessToken);
            String html = page(merchantName, notice.arabicTitle, notice.englishTitle,
                    notice.arabicMessage, notice.englishMessage,
                    orderSummary(order) + "<div style=\"margin-top:18px;padding:14px 16px;border-radius:10px;background:#13233d;color:#dce5fa;font-size:14px;line-height:1.7\">"
                            + notice.details(order) + "</div>",
                    link, "عرض الطلب", "View order");
            sendRequired(order.getCustomerEmail(), notice.arabicTitle + " · طلب #" + order.getId() + " | " + safeMerchantName(merchantName),
                    notice.englishTitle + "\n\n" + notice.englishMessage + "\nOrder #" + order.getId() + "\n" + link, html);
        } catch (RuntimeException exception) {
            // Status changes and payment decisions must never depend on mail-provider availability.
            log.warn("A customer transactional email could not be delivered");
        }
    }

    private String secureOrderUrl(String merchantSlug, Long orderId, String accessToken) {
        String base = properties.getStorefrontBaseUrl() == null ? "" : properties.getStorefrontBaseUrl().toString().replaceAll("/+$", "");
        if (base.isBlank() || merchantSlug == null || merchantSlug.isBlank() || orderId == null || accessToken == null || accessToken.isBlank()) {
            throw unavailable();
        }
        return base + "/store/" + URLEncoder.encode(merchantSlug, StandardCharsets.UTF_8)
                + "/checkout/success?orderId=" + orderId + "#access=" + URLEncoder.encode(accessToken, StandardCharsets.UTF_8);
    }

    private void sendRequired(String recipient, String subject, String text, String html) {
        try {
            String body = resendPayload(properties.getResendFromAddress(), recipient, subject, html, text);
            HttpRequest request = HttpRequest.newBuilder(RESEND_EMAILS_URI)
                    .timeout(Duration.ofSeconds(12))
                    .header("Authorization", "Bearer " + properties.getResendApiKey())
                    .header("Content-Type", "application/json")
                    .header("User-Agent", "SmartMasar/1.0")
                    .header("Idempotency-Key", emailIdempotencyKey(recipient, subject, html))
                    .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                    .build();
            HttpResponse<Void> response = resendHttpClient.send(request, HttpResponse.BodyHandlers.discarding());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new IOException("Transactional email provider rejected the request");
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            log.warn("Customer delivery email could not be sent because the transactional email provider is unavailable");
            throw unavailable();
        } catch (IOException | RuntimeException exception) {
            // Never log recipient data, OTPs, links, message bodies, API keys, or provider responses.
            log.warn("Customer delivery email could not be sent because the transactional email provider rejected or could not deliver it");
            throw unavailable();
        }
    }

    private String emailIdempotencyKey(String recipient, String subject, String html) {
        try {
            return java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest((recipient + '\n' + subject + '\n' + html).getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    private String resendPayload(String from, String recipient, String subject, String html, String text) {
        return "{\"from\":\"" + json(from) + "\",\"to\":\"" + json(recipient) + "\",\"subject\":\"" + json(subject)
                + "\",\"html\":\"" + json(html) + "\",\"text\":\"" + json(text) + "\"}";
    }

    private String json(String value) {
        String safe = value == null ? "" : value;
        StringBuilder escaped = new StringBuilder(safe.length() + 16);
        for (int index = 0; index < safe.length(); index++) {
            char character = safe.charAt(index);
            switch (character) {
                case '\"' -> escaped.append("\\\"");
                case '\\' -> escaped.append("\\\\");
                case '\b' -> escaped.append("\\b");
                case '\f' -> escaped.append("\\f");
                case '\n' -> escaped.append("\\n");
                case '\r' -> escaped.append("\\r");
                case '\t' -> escaped.append("\\t");
                default -> {
                    if (character < 0x20) {
                        escaped.append(String.format(Locale.ROOT, "\\u%04x", (int) character));
                    } else {
                        escaped.append(character);
                    }
                }
            }
        }
        return escaped.toString();
    }

    private String page(
            String merchantName, String arabicTitle, String englishTitle, String arabicMessage, String englishMessage,
            String content, String link, String arabicButton, String englishButton
    ) {
        return "<!doctype html><html lang=\"ar\" dir=\"rtl\"><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"></head>"
                + "<body style=\"margin:0;background:#020617;padding:28px 12px;font-family:Tahoma,Arial,sans-serif;color:#f8fafc\"><table role=\"presentation\" width=\"100%\" cellspacing=\"0\" cellpadding=\"0\"><tr><td align=\"center\">"
                + "<table role=\"presentation\" width=\"100%\" cellspacing=\"0\" cellpadding=\"0\" style=\"max-width:620px;background:#0f172a;border:1px solid #1e293b;border-radius:20px;overflow:hidden\"><tr><td style=\"padding:25px 30px;background:#0f172a\">"
                + "<div style=\"font-weight:800;font-size:19px\">" + escape(safeMerchantName(merchantName)) + "</div><div style=\"font-size:12px;color:#94a3b8;margin-top:5px\">عبر SmartMasar</div></td></tr>"
                + "<tr><td style=\"padding:32px 30px\"><div style=\"color:#c4b5fd;font-size:12px;font-weight:800;letter-spacing:.08em\">تحديث الطلب · ORDER UPDATE</div><h1 style=\"font-size:28px;line-height:1.25;margin:12px 0 8px\">" + escape(arabicTitle) + "</h1>"
                + "<p style=\"margin:0;color:#cbd5e1;font-size:16px;line-height:1.7\">" + escape(arabicMessage) + "</p>" + content
                + "<div style=\"margin-top:26px;text-align:center\"><a href=\"" + escape(link) + "\" style=\"display:inline-block;background:#7c3aed;color:#fff;text-decoration:none;font-weight:800;padding:14px 24px;border-radius:10px\">" + escape(arabicButton) + " <span dir=\"ltr\">· " + escape(englishButton) + "</span></a></div>"
                + "<hr style=\"border:0;border-top:1px solid #1e293b;margin:30px 0 18px\"><div dir=\"ltr\" style=\"font-family:Arial,sans-serif;color:#cbd5e1;font-size:14px;line-height:1.6\"><strong style=\"color:#f8fafc\">" + escape(englishTitle) + "</strong><br>" + escape(englishMessage) + "</div>"
                + "<p style=\"color:#94a3b8;font-size:12px;line-height:1.6;margin:22px 0 0\">لأمانك، لا تشارك هذا الرابط مع أي شخص. · For your security, never share this link.</p></td></tr></table></td></tr></table></body></html>";
    }

    private String orderSummary(OrderEntity order) {
        List<OrderItemEntity> items = order.getItems() == null ? List.of() : order.getItems();
        String itemText = items.stream().limit(4).map(item -> escape(item.getProductName()) + " × " + item.getQuantity()).reduce((a, b) -> a + "<br>" + b).orElse("—");
        if (items.size() > 4) itemText += "<br>+ " + (items.size() - 4) + " المزيد";
        return "<table role=\"presentation\" width=\"100%\" cellspacing=\"0\" cellpadding=\"0\" style=\"margin-top:24px;border:1px solid #1e293b;border-radius:12px;background:#020617\"><tr><td style=\"padding:18px\">"
                + "<div style=\"font-size:12px;color:#94a3b8\">طلب رقم</div><strong>#" + order.getId() + "</strong><div style=\"height:14px\"></div><div style=\"font-size:12px;color:#94a3b8\">الإجمالي</div><strong>" + money(order.getTotalAmount(), order.getShippingCurrency()) + "</strong>"
                + "<div style=\"height:14px\"></div><div style=\"font-size:12px;color:#94a3b8\">المنتجات</div><div style=\"margin-top:5px;line-height:1.6\">" + itemText + "</div></td></tr></table>";
    }

    private String money(BigDecimal amount, String currency) {
        BigDecimal safeAmount = amount == null ? BigDecimal.ZERO : amount.setScale(2, RoundingMode.HALF_UP);
        String code = currency == null || currency.isBlank() ? "LYD" : currency.toUpperCase(Locale.ROOT);
        return escape(code.equals("LYD") ? "د.ل " + safeAmount.toPlainString() : code + " " + safeAmount.toPlainString());
    }

    private String safeMerchantName(String name) { return name == null || name.isBlank() ? "SmartMasar" : name; }
    private String escape(String value) { return value == null ? "" : value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;"); }
    private ResponseStatusException unavailable() { return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Email verification is temporarily unavailable"); }

    private String readinessProblem() {
        if (!properties.isEmailEnabled()) return "email delivery is disabled";
        if (properties.getResendFromAddress().isBlank()) return "Resend sender address is not configured";
        if (properties.getResendApiKey().isBlank()) return "Resend API key is not configured";
        if (properties.getOtpHmacKey().isBlank()) return "OTP signing key is not configured";
        return null;
    }

    private enum Notice {
        OrderPlaced("تم استلام طلبك", "Your order has been placed", "تم استلام طلبك بنجاح. احتفظ بهذا الرابط الآمن للعودة إليه.", "Your order was placed successfully. Keep this secure link to return to it."),
        OrderConfirmed("تم تأكيد طلبك", "Your order is confirmed", "قام المتجر بتأكيد طلبك ويجري تحضيره الآن.", "The store has confirmed your order and is preparing it now."),
        OrderCompleted("اكتمل طلبك", "Your order is complete", "تم تحديث طلبك إلى مكتمل. شكرًا لتسوقك معنا.", "Your order has been marked complete. Thank you for shopping with us."),
        OrderCancelled("تم إلغاء طلبك", "Your order was cancelled", "تم إلغاء طلبك. إذا كنت تعتقد أن هذا حدث بالخطأ، تواصل مع المتجر.", "Your order was cancelled. Contact the store if you believe this was a mistake."),
        PaymentApproved("تمت الموافقة على الدفع", "Your payment is approved", "تمت الموافقة على دفعتك. يمكنك الآن متابعة طلبك بأمان.", "Your payment has been approved. You can now continue with your order securely."),
        PaymentRejected("لم تتم الموافقة على الدفع", "Your payment was not approved", "لم تتم الموافقة على إثبات التحويل البنكي. راجع التفاصيل أو تواصل مع المتجر.", "Your bank-transfer proof was not approved. Review the order details or contact the store."),
        PaymentRefunded("تمت إعادة المبلغ", "Your payment was refunded", "تم تحديث الدفع إلى مسترد. راجع طلبك لمعرفة التفاصيل.", "Your payment was marked as refunded. Review your order for details."),
        PaymentCancelled("تم إلغاء الدفع", "Your payment was cancelled", "تم إلغاء الدفع المرتبط بطلبك.", "The payment associated with your order was cancelled.");

        private final String arabicTitle;
        private final String englishTitle;
        private final String arabicMessage;
        private final String englishMessage;

        Notice(String arabicTitle, String englishTitle, String arabicMessage, String englishMessage) {
            this.arabicTitle = arabicTitle; this.englishTitle = englishTitle; this.arabicMessage = arabicMessage; this.englishMessage = englishMessage;
        }

        private String details(OrderEntity order) {
            if (this == OrderPlaced && order.getPaymentMethod() == PaymentMethod.BankTransfer) return "ارفع إثبات التحويل من صفحة الطلب ليتمكن المتجر من مراجعته.";
            if (this == PaymentApproved && order.getPaymentMethod() == PaymentMethod.BankTransfer) return "تم التحقق من التحويل البنكي بنجاح.";
            return "يمكنك الاطلاع على أحدث تفاصيل الطلب من الرابط الآمن أدناه.";
        }
    }
}
