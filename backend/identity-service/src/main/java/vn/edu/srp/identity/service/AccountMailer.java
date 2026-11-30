package vn.edu.srp.identity.service;

import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.util.HtmlUtils;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import vn.edu.srp.identity.event.AccountMailEvents;

/**
 * Gui email tai khoan (Goi P1 #1). Chay BAT DONG BO va chi SAU KHI transaction commit:
 * rollback thi khong co thu nao gui ra cho mot token khong ton tai. Loi SMTP chi ghi log,
 * khong lam hong nghiep vu (nguoi dung van nhan 202/204).
 */
@Component
public class AccountMailer {

    private static final Logger log = LoggerFactory.getLogger(AccountMailer.class);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm 'ngày' dd/MM/yyyy")
            .withZone(ZoneId.of("Asia/Ho_Chi_Minh"));

    private final JavaMailSender sender;
    private final boolean enabled;
    private final String from;
    private final String baseUrl;

    AccountMailer(JavaMailSender sender,
                  @Value("${srp.mail.enabled:true}") boolean enabled,
                  @Value("${srp.mail.from:SmartRes <no-reply@smartres.local>}") String from,
                  @Value("${srp.web.base-url:http://localhost:5173}") String baseUrl) {
        this.sender = sender;
        this.enabled = enabled;
        this.from = from;
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onResetRequested(AccountMailEvents.PasswordResetRequested e) {
        // Token base64url chi gom [A-Za-z0-9_-] nen dat thang vao query, khong can ma hoa.
        String link = baseUrl + "/dat-lai-mat-khau?token=" + e.token();
        send(e.email(), "Đặt lại mật khẩu tài khoản SmartRes", layout(e.fullName(),
                "<p>Chúng tôi nhận được yêu cầu đặt lại mật khẩu cho tài khoản của bạn.</p>"
                        + "<p>Liên kết có hiệu lực đến <b>" + TIME.format(e.expiresAt())
                        + "</b> và chỉ dùng được một lần.</p>",
                "Đặt lại mật khẩu", link,
                "<p>Nếu bạn không yêu cầu, hãy bỏ qua thư này — mật khẩu hiện tại vẫn giữ nguyên.</p>"));
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onPasswordChanged(AccountMailEvents.PasswordChanged e) {
        send(e.email(), "Mật khẩu tài khoản SmartRes vừa được đổi", layout(e.fullName(),
                "<p>Mật khẩu tài khoản SmartRes của bạn vừa được đổi lúc <b>" + TIME.format(e.changedAt())
                        + "</b>. Mọi phiên đăng nhập cũ đã bị đăng xuất.</p>"
                        + "<p>Nếu không phải bạn thực hiện, hãy đặt lại mật khẩu ngay và liên hệ Ban quản lý.</p>",
                "Đặt lại mật khẩu", baseUrl + "/quen-mat-khau", ""));
    }

    private static String layout(String fullName, String body, String buttonText, String link, String after) {
        String name = fullName == null || fullName.isBlank() ? "Quý cư dân" : HtmlUtils.htmlEscape(fullName);
        return "<!doctype html><html><body style=\"font-family:Arial,sans-serif;color:#1f2937;line-height:1.5\">"
                + "<p>Xin chào " + name + ",</p>" + body
                + "<p><a href=\"" + link + "\" style=\"display:inline-block;padding:10px 18px;background:#1d4ed8;"
                + "color:#ffffff;text-decoration:none;border-radius:4px\">" + buttonText + "</a></p>"
                + "<p style=\"font-size:12px;color:#6b7280\">Hoặc mở liên kết: " + link + "</p>"
                + after
                + "<p>Trân trọng,<br>Ban quản lý SmartRes</p></body></html>";
    }

    private void send(String to, String subject, String html) {
        if (!enabled) {
            return;
        }
        try {
            MimeMessage message = sender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, false, "UTF-8");
            helper.setFrom(from);
            helper.setTo(to);
            helper.setSubject(subject);
            helper.setText(html, true);
            sender.send(message);
        } catch (Exception ex) {
            log.warn("Khong gui duoc email '{}' toi {}: {}", subject, to, ex.getMessage());
        }
    }
}
