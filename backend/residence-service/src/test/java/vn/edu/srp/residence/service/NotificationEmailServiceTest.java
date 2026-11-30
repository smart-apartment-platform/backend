package vn.edu.srp.residence.service;

import jakarta.mail.Address;
import jakarta.mail.Message;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import vn.edu.srp.residence.entity.Resident;
import vn.edu.srp.residence.event.ResidentNotificationCreated;
import vn.edu.srp.residence.repository.ResidentRepository;

class NotificationEmailServiceTest {

    JavaMailSender mail = mock(JavaMailSender.class);
    ResidentRepository residents = mock(ResidentRepository.class);
    NotificationEmailService service = new NotificationEmailService(mail, residents, true,
            "SmartRes <no-reply@smartres.local>", "http://web.test", Runnable::run);

    @BeforeEach
    void setUp() {
        when(mail.createMimeMessage()).thenAnswer(i -> new MimeMessage(Session.getInstance(new Properties())));
    }

    static Resident cuDan(String apartment, String email, UUID userId, boolean nhanEmail) {
        Resident r = new Resident("Nguyễn Văn A", "A1", apartment, null, email, null, "MALE", "ACTIVE",
                LocalDate.of(2026, 1, 1), null);
        r.setUserId(userId);
        r.setEmailNotifications(nhanEmail);
        return r;
    }

    static ResidentNotificationCreated event(String audience, UUID userId, String apartment, String type) {
        return new ResidentNotificationCreated(UUID.randomUUID(), audience, userId, apartment,
                "Cúp nước <tầng 3>", "Dòng 1\nDòng 2", type);
    }

    List<MimeMessage> sent(int times) {
        var captor = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mail, times(times)).send(captor.capture());
        return captor.getAllValues();
    }

    /** Tim phan text/html trong thu (multipart alternative). */
    static String html(jakarta.mail.Part p) throws Exception {
        if (p.isMimeType("text/html")) return (String) p.getContent();
        if (p.getContent() instanceof jakarta.mail.Multipart mp) {
            for (int i = 0; i < mp.getCount(); i++) {
                String h = html(mp.getBodyPart(i));
                if (h != null) return h;
            }
        }
        return null;
    }

    static List<String> to(MimeMessage m) throws Exception {
        Address[] all = m.getAllRecipients();
        return Arrays.stream(all).map(Address::toString).toList();
    }

    @Test @DisplayName("PERSONAL theo userId -> mot thu cho dung cu dan do, tieu de = title, co nut ve web")
    void personal() throws Exception {
        UUID uid = UUID.randomUUID();
        when(residents.findByUserId(uid)).thenReturn(Optional.of(cuDan("A1-101", "a@x.vn", uid, true)));

        service.onCreated(event("PERSONAL", uid, null, "VISITOR_DECISION"));

        MimeMessage m = sent(1).get(0);
        assertThat(to(m)).containsExactly("a@x.vn");
        assertThat(m.getSubject()).isEqualTo("Cúp nước <tầng 3>");
        assertThat(m.getFrom()[0].toString()).contains("no-reply@smartres.local");
        m.saveChanges();
        assertThat(html(m)).contains("http://web.test/resident/notifications").contains("Dòng 1<br>Dòng 2");
    }

    @Test @DisplayName("PERSONAL theo can -> moi cu dan ACTIVE co email cua can, TUNG thu rieng, bo nguoi khong email/tat email")
    void apartment() throws Exception {
        when(residents.findAllByApartmentCodeAndStatus("A1-101", "ACTIVE")).thenReturn(List.of(
                cuDan("A1-101", "a@x.vn", null, true), cuDan("A1-101", "b@x.vn", null, true),
                cuDan("A1-101", null, null, true), cuDan("A1-101", " ", null, true),
                cuDan("A1-101", "tat@x.vn", null, false)));

        service.onCreated(event("PERSONAL", null, "A1-101", "HOA_DON"));

        List<MimeMessage> all = sent(2);
        assertThat(to(all.get(0))).containsExactly("a@x.vn");
        assertThat(to(all.get(1))).containsExactly("b@x.vn");
        for (MimeMessage m : all) {
            assertThat(m.getRecipients(Message.RecipientType.CC)).isNull();
            assertThat(m.getRecipients(Message.RecipientType.BCC)).isNull();
        }
    }

    @Test @DisplayName("GENERAL -> moi cu dan ACTIVE co email, email trung chi gui mot lan")
    void general() throws Exception {
        when(residents.findAllByStatus("ACTIVE")).thenReturn(List.of(
                cuDan("A1-101", "a@x.vn", null, true), cuDan("A1-102", "A@x.vn", null, true),
                cuDan("A1-103", "c@x.vn", null, true)));

        service.onCreated(event("GENERAL", null, null, "ANNOUNCEMENT"));

        List<MimeMessage> all = sent(2);
        assertThat(to(all.get(0))).containsExactly("a@x.vn");
        assertThat(to(all.get(1))).containsExactly("c@x.vn");
    }

    @Test @DisplayName("userId + can (thong bao xe) -> nguoi do va ca can, khong gui trung")
    void userVaCan() throws Exception {
        UUID uid = UUID.randomUUID();
        Resident chinh = cuDan("A1-101", "a@x.vn", uid, true);
        when(residents.findByUserId(uid)).thenReturn(Optional.of(chinh));
        when(residents.findAllByApartmentCodeAndStatus("A1-101", "ACTIVE"))
                .thenReturn(List.of(chinh, cuDan("A1-101", "b@x.vn", null, true)));

        service.onCreated(event("PERSONAL", uid, "A1-101", "VEHICLE_STATUS"));

        assertThat(sent(2)).hasSize(2);
    }

    @Test @DisplayName("cu dan da tat email nhung thong bao khan cap -> van gui")
    void khanCapLuonGui() {
        UUID uid = UUID.randomUUID();
        when(residents.findByUserId(uid)).thenReturn(Optional.of(cuDan("A1-101", "a@x.vn", uid, false)));

        service.onCreated(event("PERSONAL", uid, null, "EMERGENCY"));

        sent(1);
    }

    @Test @DisplayName("cu dan da chuyen di -> khong gui")
    void movedOut() {
        UUID uid = UUID.randomUUID();
        Resident r = cuDan("A1-101", "a@x.vn", uid, true);
        r.setStatus("MOVED_OUT");
        when(residents.findByUserId(uid)).thenReturn(Optional.of(r));

        service.onCreated(event("PERSONAL", uid, null, "X"));

        verify(mail, never()).send(any(MimeMessage.class));
    }

    @Test @DisplayName("srp.mail.enabled=false -> bo qua hoan toan")
    void tatMail() {
        NotificationEmailService off = new NotificationEmailService(mail, residents, false, "a@b", "http://w", Runnable::run);
        off.onCreated(event("GENERAL", null, null, "X"));
        verifyNoInteractions(residents);
        verify(mail, never()).send(any(MimeMessage.class));
    }

    @Test @DisplayName("loi SMTP o mot thu -> chi log, cac thu sau van gui, khong nem ra")
    void loiMailKhongNem() {
        when(residents.findAllByStatus("ACTIVE")).thenReturn(List.of(
                cuDan("A1-101", "a@x.vn", null, true), cuDan("A1-102", "b@x.vn", null, true)));
        doThrow(new MailSendException("smtp down")).doNothing().when(mail).send(any(MimeMessage.class));

        assertThatCode(() -> service.onCreated(event("GENERAL", null, null, "X"))).doesNotThrowAnyException();
        verify(mail, times(2)).send(any(MimeMessage.class));
    }

    @Test @DisplayName("loi doc DB khi tim nguoi nhan -> khong nem ra")
    void loiDbKhongNem() {
        when(residents.findAllByStatus("ACTIVE")).thenThrow(new RuntimeException("db"));
        assertThatCode(() -> service.onCreated(event("GENERAL", null, null, "X"))).doesNotThrowAnyException();
    }

    @Test @DisplayName("noi dung HTML duoc escape, co chan thu Ban quan ly SmartRes")
    void htmlEscape() {
        String html = service.html(event("GENERAL", null, null, "X"));
        assertThat(html).contains("Cúp nước &lt;tầng 3&gt;").contains("Dòng 1<br>Dòng 2")
                .contains("Ban quản lý SmartRes").contains("Xem trên SmartRes")
                .doesNotContain("<tầng 3>");
    }
}
