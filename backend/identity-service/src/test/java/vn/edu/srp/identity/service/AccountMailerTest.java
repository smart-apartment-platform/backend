package vn.edu.srp.identity.service;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import vn.edu.srp.identity.event.AccountMailEvents;

/** Email cua #1: chi gui SAU commit, noi dung co link dat lai, loi gui khong lan ra ngoai. */
class AccountMailerTest {

    JavaMailSender sender = mock(JavaMailSender.class);
    AccountMailer mailer = new AccountMailer(sender, true, "SmartRes <no-reply@smartres.local>",
            "http://localhost:5173/");

    @BeforeEach
    void setUp() {
        when(sender.createMimeMessage()).thenAnswer(i -> new MimeMessage((Session) null));
    }

    private MimeMessage sent() {
        ArgumentCaptor<MimeMessage> c = ArgumentCaptor.forClass(MimeMessage.class);
        verify(sender).send(c.capture());
        return c.getValue();
    }

    private static String raw(MimeMessage m) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        m.writeTo(out);
        return out.toString(StandardCharsets.UTF_8);
    }

    private static String body(MimeMessage m) throws Exception {
        return (String) m.getContent();
    }

    @Test
    @DisplayName("thu dat lai mat khau: gui toi email user, co link base-url/dat-lai-mat-khau?token=, chan thu BQL")
    void resetMail() throws Exception {
        mailer.onResetRequested(new AccountMailEvents.PasswordResetRequested(
                "a@srp.local", "Nguyễn <Văn> A", "abc_DEF-123", Instant.parse("2026-10-26T01:30:00Z")));

        MimeMessage m = sent();
        assertThat(m.getAllRecipients()[0].toString()).isEqualTo("a@srp.local");
        assertThat(m.getFrom()[0].toString()).contains("no-reply@smartres.local");
        assertThat(m.getSubject()).contains("Đặt lại mật khẩu");
        String html = body(m);
        assertThat(html).contains("http://localhost:5173/dat-lai-mat-khau?token=abc_DEF-123")
                .contains("Ban quản lý SmartRes")
                .contains("08:30")
                .contains("Nguyễn &lt;Văn&gt; A");
        assertThat(raw(m)).contains("text/html");
    }

    @Test
    @DisplayName("thu bao mat khau vua doi")
    void changedMail() throws Exception {
        mailer.onPasswordChanged(new AccountMailEvents.PasswordChanged(
                "a@srp.local", "Nguyễn Văn A", Instant.parse("2026-10-26T01:10:00Z")));

        MimeMessage m = sent();
        assertThat(m.getSubject()).contains("Mật khẩu");
        assertThat(body(m)).contains("vừa được đổi").contains("http://localhost:5173/quen-mat-khau")
                .contains("Ban quản lý SmartRes");
    }

    @Test
    @DisplayName("srp.mail.enabled=false -> khong gui")
    void disabled() {
        AccountMailer off = new AccountMailer(sender, false, "x@y", "http://localhost:5173");
        off.onPasswordChanged(new AccountMailEvents.PasswordChanged("a@srp.local", "A", Instant.now()));
        verify(sender, never()).send(any(MimeMessage.class));
    }

    @Test
    @DisplayName("SMTP loi -> chi log, khong nem ra")
    void sendFailureSwallowed() {
        doThrow(new MailSendException("smtp chet")).when(sender).send(any(MimeMessage.class));
        assertThatCode(() -> mailer.onPasswordChanged(
                new AccountMailEvents.PasswordChanged("a@srp.local", "A", Instant.now())))
                .doesNotThrowAnyException();
    }

    /** Transaction gia: du de Spring chay TransactionSynchronization (AFTER_COMMIT). */
    static class FakeTxManager extends AbstractPlatformTransactionManager {
        @Override protected Object doGetTransaction() { return new Object(); }
        @Override protected void doBegin(Object tx, TransactionDefinition def) { }
        @Override protected void doCommit(DefaultTransactionStatus s) { }
        @Override protected void doRollback(DefaultTransactionStatus s) { }
    }

    @Configuration
    @EnableTransactionManagement
    static class Ctx {
        @Bean JavaMailSender sender() {
            JavaMailSender s = mock(JavaMailSender.class);
            when(s.createMimeMessage()).thenAnswer(i -> new MimeMessage((Session) null));
            return s;
        }
        @Bean PlatformTransactionManager txManager() { return new FakeTxManager(); }
        @Bean AccountMailer mailer(JavaMailSender s) {
            return new AccountMailer(s, true, "x@smartres.local", "http://localhost:5173");
        }
    }

    @Test
    @DisplayName("su kien phat trong transaction: chua gui truoc commit, gui sau commit, rollback thi khong gui")
    void sentOnlyAfterCommit() {
        try (var ctx = new AnnotationConfigApplicationContext(Ctx.class)) {
            JavaMailSender s = ctx.getBean(JavaMailSender.class);
            TransactionTemplate tx = new TransactionTemplate(ctx.getBean(PlatformTransactionManager.class));
            var event = new AccountMailEvents.PasswordChanged("a@srp.local", "A", Instant.now());

            tx.executeWithoutResult(st -> {
                ctx.publishEvent(event);
                verify(s, never()).send(any(MimeMessage.class));
            });
            verify(s).send(any(MimeMessage.class));

            tx.executeWithoutResult(st -> {
                ctx.publishEvent(event);
                st.setRollbackOnly();
            });
            verify(s).send(any(MimeMessage.class));   // van chi mot lan
        }
    }
}
