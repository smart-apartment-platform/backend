package vn.edu.srp.residence.service;

import jakarta.annotation.PreDestroy;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.util.HtmlUtils;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import vn.edu.srp.residence.entity.Resident;
import vn.edu.srp.residence.event.ResidentNotificationCreated;
import vn.edu.srp.residence.repository.ResidentNotificationRepository;
import vn.edu.srp.residence.repository.ResidentRepository;

/**
 * P1 #2: gui email ban sao MOI thong bao cu dan — mot cho duy nhat.
 *
 * <p>Nghe {@link ResidentNotificationCreated} (entity tu phat khi save) SAU COMMIT: transaction
 * rollback thi khong co thu nao. Gui tren executor rieng nen nghiep vu khong cho SMTP; moi loi
 * (doc DB, SMTP) chi ghi log. Nguoi nhan suy ra giong {@code ResidentNotificationRepository.findVisible}:
 * GENERAL → moi cu dan ACTIVE; co userId → cu dan do; PERSONAL + ma can → cu dan ACTIVE cua can.
 * Moi nguoi mot thu rieng (chi mot dia chi To) — khong lo email nguoi khac.
 */
@Component
public class NotificationEmailService {

    private static final Logger log = LoggerFactory.getLogger(NotificationEmailService.class);

    /** Loai thong bao khan cap: van gui ke ca khi cu dan da tat email. */
    static final Set<String> LUON_GUI = Set.of("EMERGENCY", "KHAN_CAP", "SOS");

    private final JavaMailSender mail;
    private final ResidentRepository residents;
    private final boolean enabled;
    private final String from;
    private final String baseUrl;
    private final Executor executor;

    @Autowired
    public NotificationEmailService(JavaMailSender mail, ResidentRepository residents,
                             @Value("${srp.mail.enabled:true}") boolean enabled,
                             @Value("${srp.mail.from:SmartRes <no-reply@smartres.local>}") String from,
                             @Value("${srp.web.base-url:http://localhost:5173}") String baseUrl) {
        this(mail, residents, enabled, from, baseUrl, mailExecutor());
    }

    public NotificationEmailService(JavaMailSender mail, ResidentRepository residents, boolean enabled,
                             String from, String baseUrl, Executor executor) {
        this.mail = mail;
        this.residents = residents;
        this.enabled = enabled;
        this.from = from;
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.executor = executor;
    }

    /** 2 luong, hang doi co gioi han: SMTP treo khong duoc an het bo nho. Luong daemon, khong giu JVM. */
    private static ExecutorService mailExecutor() {
        AtomicInteger n = new AtomicInteger();
        return new ThreadPoolExecutor(2, 2, 0, TimeUnit.SECONDS, new LinkedBlockingQueue<>(10_000), r -> {
            Thread t = new Thread(r, "notification-mail-" + n.incrementAndGet());
            t.setDaemon(true);
            return t;
        });
    }

    @PreDestroy
    void shutdown() {
        if (executor instanceof ExecutorService es) es.shutdown();
    }

    // fallbackExecution: noi luu thong bao khong mo transaction thi van gui (sau khi save da commit).
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onCreated(ResidentNotificationCreated event) {
        if (!enabled) return;
        try {
            executor.execute(() -> send(event));
        } catch (RejectedExecutionException e) {
            log.warn("Hang doi email day, bo qua email cho thong bao {}", event.notificationId());
        }
    }

    void send(ResidentNotificationCreated event) {
        List<String> to;
        try {
            to = recipients(event);
        } catch (Exception e) {
            log.warn("Khong tim duoc nguoi nhan email cho thong bao {}", event.notificationId(), e);
            return;
        }
        if (to.isEmpty()) return;
        String html = html(event);
        int ok = 0;
        for (String address : to) {
            try {
                MimeMessage m = mail.createMimeMessage();
                MimeMessageHelper h = new MimeMessageHelper(m, true, StandardCharsets.UTF_8.name());
                h.setFrom(from);
                h.setTo(address);
                h.setSubject(event.title());
                h.setText(event.content() == null ? "" : event.content(), html);
                mail.send(m);
                ok++;
            } catch (Exception e) {
                // Khong ghi dia chi vao log o muc WARN de log khong thanh danh ba email.
                log.warn("Gui email thong bao {} that bai: {}", event.notificationId(), e.getMessage());
            }
        }
        log.info("Thong bao {}: da gui {}/{} email", event.notificationId(), ok, to.size());
    }

    /** Email da loc (co email, ACTIVE, cho phep nhan hoac loai khan cap), khong trung (khong phan biet hoa thuong). */
    List<String> recipients(ResidentNotificationCreated e) {
        Map<String, Resident> found = new LinkedHashMap<>();
        if ("GENERAL".equals(e.audience()) || "ALL".equals(e.audience())) {
            residents.findAllByStatus("ACTIVE").forEach(r -> found.putIfAbsent(r.getId() + "", r));
        } else {
            if (e.userId() != null) residents.findByUserId(e.userId()).ifPresent(r -> found.putIfAbsent(r.getId() + "", r));
            if ("PERSONAL".equals(e.audience()) && e.apartmentCode() != null) {
                residents.findAllByApartmentCodeAndStatus(e.apartmentCode(), "ACTIVE")
                        .forEach(r -> found.putIfAbsent(r.getId() + "", r));
            }
        }
        boolean khanCap = e.type() != null && LUON_GUI.contains(e.type().toUpperCase(Locale.ROOT));
        Map<String, String> emails = new LinkedHashMap<>();
        for (Resident r : found.values()) {
            if (!"ACTIVE".equals(r.getStatus())) continue;
            if (r.getEmail() == null || r.getEmail().isBlank()) continue;
            if (!khanCap && !r.isEmailNotifications()) continue;
            String email = r.getEmail().trim();
            emails.putIfAbsent(email.toLowerCase(Locale.ROOT), email);
        }
        return List.copyOf(emails.values());
    }

    /** Chi escape ky tu dac biet HTML, giu nguyen chu tieng Viet (UTF-8). */
    private static String esc(String s) {
        return HtmlUtils.htmlEscape(s == null ? "" : s, StandardCharsets.UTF_8.name());
    }

    String html(ResidentNotificationCreated e) {
        String title = esc(e.title());
        String body = esc(e.content()).replace("\r\n", "\n").replace("\n", "<br>");
        String link = esc(baseUrl + "/resident/notifications");
        return """
                <!doctype html>
                <html lang="vi"><body style="margin:0;padding:24px;background:#f4f5f7;font-family:Arial,Helvetica,sans-serif;color:#1f2937">
                <div style="max-width:560px;margin:0 auto;background:#ffffff;border:1px solid #e5e7eb;border-radius:8px;padding:24px">
                <h2 style="margin:0 0 16px;font-size:18px">%s</h2>
                <p style="margin:0 0 20px;line-height:1.6">%s</p>
                <p style="margin:0 0 24px"><a href="%s" style="display:inline-block;background:#1d4ed8;color:#ffffff;text-decoration:none;padding:10px 18px;border-radius:6px">Xem trên SmartRes</a></p>
                <hr style="border:none;border-top:1px solid #e5e7eb;margin:0 0 12px">
                <p style="margin:0;font-size:13px;color:#6b7280">Ban quản lý SmartRes<br>Bạn có thể tắt nhận thông báo qua email trong hồ sơ cư dân.</p>
                </div></body></html>
                """.formatted(title, body, link);
    }
}
