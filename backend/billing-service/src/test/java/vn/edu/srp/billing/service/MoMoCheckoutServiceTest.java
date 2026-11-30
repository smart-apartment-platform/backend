package vn.edu.srp.billing.service;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.RestClient;
import vn.edu.srp.billing.client.MoMoGateway;
import vn.edu.srp.billing.config.MoMoProperties;
import vn.edu.srp.billing.client.PaymentGateway;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;
import vn.edu.srp.billing.exception.ApiException;
import vn.edu.srp.billing.MoMoCheckoutPersistenceTest;
import vn.edu.srp.billing.entity.Payment;
import vn.edu.srp.billing.dto.PaymentResponse;

/**
 * Nhung bat bien thuoc ve viec DIEU PHOI ba nhip, chu khong thuoc ve mot nhip nao.
 *
 * <p>PaymentService duoc mock o day CO Y: cai dang kiem chung la "khi nhip X hong thi
 * MoMoCheckoutService goi gi tiep theo", khong phai nhip X lam gi ben trong. Ranh gioi
 * transaction that su cua tung nhip da co {@link MoMoCheckoutPersistenceTest} lo tren DB that.
 */
class MoMoCheckoutServiceTest {

    PaymentService paymentService = mock(PaymentService.class);
    PaymentGateway momo = mock(PaymentGateway.class);
    MoMoCheckoutService checkout = new MoMoCheckoutService(paymentService, momo);

    UUID invoiceId = UUID.randomUUID();

    ListAppender<ILoggingEvent> logAppender;
    ch.qos.logback.classic.Logger serviceLogger =
            (ch.qos.logback.classic.Logger) org.slf4j.LoggerFactory.getLogger(MoMoCheckoutService.class);

    @BeforeEach
    void startLog() {
        logAppender = new ListAppender<>();
        logAppender.start();
        serviceLogger.addAppender(logAppender);
    }

    @AfterEach
    void stopLog() {
        serviceLogger.detachAppender(logAppender);
    }

    private Payment newOrder() {
        Payment p = new Payment(invoiceId, 500_000, "MOMO", "PENDING", "ORD-MOI");
        when(paymentService.reserveOrder(invoiceId)).thenReturn(p);
        return p;
    }

    /**
     * I2 — nhip 1 da COMMIT hoa don sang PROCESSING. Nhip 3 nem 409 (mot IPN da chot don, hoac
     * mot request F5 song song da buoc no nhuong cho) thi khong con ai go: hoa don ket PROCESSING
     * vinh vien va QuaHanJob chi quet UNPAID nen no cung khong bao gio thanh OVERDUE.
     */
    @Test
    @DisplayName("I2: nhip 3 (luu payUrl) nem 409 -> van phai go hoa don khoi PROCESSING")
    void savePayUrlFails_stillReleasesInvoice() {
        newOrder();
        when(momo.createPayment(anyString(), anyLong(), anyString()))
                .thenReturn(new PaymentGateway.CreateResult("https://momo.vn/pay/x", "{}"));
        when(paymentService.savePayUrl(any(), any()))
                .thenThrow(new ApiException(HttpStatus.CONFLICT, "don thanh toan da doi trang thai"));

        assertThatThrownBy(() -> checkout.startMoMo(invoiceId))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.CONFLICT));

        verify(paymentService).releaseInvoiceFromProcessing(invoiceId);
    }

    @Test
    @DisplayName("duong thanh cong: KHONG duoc go hoa don khoi PROCESSING")
    void happyPath_doesNotReleaseInvoice() {
        newOrder();
        when(momo.createPayment(anyString(), anyLong(), anyString()))
                .thenReturn(new PaymentGateway.CreateResult("https://momo.vn/pay/ok", "{}"));
        when(paymentService.savePayUrl(any(), any())).thenReturn("https://momo.vn/pay/ok");

        assertThat(checkout.startMoMo(invoiceId).payUrl()).isEqualTo("https://momo.vn/pay/ok");

        verify(paymentService, never()).releaseInvoiceFromProcessing(any());
    }

    @Test
    @DisplayName("MoMo /query lỗi khi đơn cũ chưa rõ kết quả -> không mở đơn thứ hai")
    void queryFails_doesNotCreateAnotherOrder() {
        Payment donCu = new Payment(invoiceId, 500_000, "MOMO", "PENDING", "ORD-CU");
        when(paymentService.findPendingOrder(invoiceId)).thenReturn(donCu);   // het han: stillValid() false
        when(momo.queryStatus("ORD-CU")).thenThrow(new RuntimeException("MoMo /query 503"));

        assertThatThrownBy(() -> checkout.startMoMo(invoiceId))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus())
                        .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));

        assertThat(logAppender.list)
                .as("loi doi soat phai de lai dau vet kem orderId")
                .anyMatch(e -> e.getLevel() == Level.WARN && e.getFormattedMessage().contains("ORD-CU"));
        verify(paymentService, never()).reserveOrder(invoiceId);
        verify(momo, never()).createPayment(anyString(), anyLong(), anyString());
    }

    @Test
    @DisplayName("MoMo báo đơn cũ vẫn đang chờ -> giữ nguyên đơn, không tạo URL thứ hai")
    void queryStillPending_doesNotCreateAnotherOrder() {
        Payment donCu = new Payment(invoiceId, 500_000, "MOMO", "PENDING", "ORD-CU");
        when(paymentService.findPendingOrder(invoiceId)).thenReturn(donCu);
        when(momo.queryStatus("ORD-CU"))
                .thenReturn(new PaymentGateway.MoMoResult(true, 1000, null, 500_000, "{}"));
        when(paymentService.settleByResult(eq("ORD-CU"), any()))
                .thenReturn(java.util.Optional.of(new vn.edu.srp.billing.dto.PaymentResponse(
                        UUID.randomUUID(), 500_000, "MOMO", "PENDING", null, null)));

        assertThatThrownBy(() -> checkout.startMoMo(invoiceId))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.CONFLICT));

        verify(paymentService, never()).reserveOrder(invoiceId);
        verify(momo, never()).createPayment(anyString(), anyLong(), anyString());
    }

    @Test
    @DisplayName("thieu credential MoMo -> 503 truoc khi dat cho payment")
    void missingMoMoConfiguration_doesNotCreatePendingOrder() {
        var props = new MoMoProperties(
                "https://test-payment.momo.vn/v2/gateway/api", "", "", "",
                "smartres://billing/return", "https://example.test/momo/ipn");
        var unconfiguredGateway = new MoMoGateway(props, RestClient.create(), new com.fasterxml.jackson.databind.ObjectMapper());
        var service = new MoMoCheckoutService(paymentService, unconfiguredGateway);

        assertThatThrownBy(() -> service.startMoMo(invoiceId))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> {
                    var api = (ApiException) e;
                    assertThat(api.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                    assertThat(api.getMessage()).contains("chưa được cấu hình");
                });
        verifyNoInteractions(paymentService);
    }
}
