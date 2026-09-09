package vn.edu.srp.billing;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import vn.edu.srp.billing.payment.PaymentGateway;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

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
    void batLog() {
        logAppender = new ListAppender<>();
        logAppender.start();
        serviceLogger.addAppender(logAppender);
    }

    @AfterEach
    void tatLog() {
        serviceLogger.detachAppender(logAppender);
    }

    private Payment donMoi() {
        Payment p = new Payment(invoiceId, 500_000, "MOMO", "PENDING", "ORD-MOI");
        when(paymentService.datChoDon(invoiceId)).thenReturn(p);
        return p;
    }

    /**
     * I2 — nhip 1 da COMMIT hoa don sang PROCESSING. Nhip 3 nem 409 (mot IPN da chot don, hoac
     * mot request F5 song song da buoc no nhuong cho) thi khong con ai go: hoa don ket PROCESSING
     * vinh vien va QuaHanJob chi quet UNPAID nen no cung khong bao gio thanh OVERDUE.
     */
    @Test
    @DisplayName("I2: nhip 3 (luu payUrl) nem 409 -> van phai go hoa don khoi PROCESSING")
    void luu_payUrl_that_bai_van_go_hoa_don() {
        donMoi();
        when(momo.createPayment(anyString(), anyLong(), anyString()))
                .thenReturn(new PaymentGateway.CreateResult("https://momo.vn/pay/x", "{}"));
        when(paymentService.luuPayUrl(any(), any()))
                .thenThrow(new ApiException(HttpStatus.CONFLICT, "don thanh toan da doi trang thai"));

        assertThatThrownBy(() -> checkout.startMoMo(invoiceId))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.CONFLICT));

        verify(paymentService).goHoaDonKhoiXuLy(invoiceId);
    }

    @Test
    @DisplayName("duong thanh cong: KHONG duoc go hoa don khoi PROCESSING")
    void duong_thanh_cong_khong_go_hoa_don() {
        donMoi();
        when(momo.createPayment(anyString(), anyLong(), anyString()))
                .thenReturn(new PaymentGateway.CreateResult("https://momo.vn/pay/ok", "{}"));
        when(paymentService.luuPayUrl(any(), any())).thenReturn("https://momo.vn/pay/ok");

        assertThat(checkout.startMoMo(invoiceId).payUrl()).isEqualTo("https://momo.vn/pay/ok");

        verify(paymentService, never()).goHoaDonKhoiXuLy(any());
    }

    /**
     * Minor — nhip 0b hoi MoMo trang thai don cu. createPayment da co try/catch, queryStatus thi
     * chua: MoMo /query chet la cu dan co don het han khong mo duoc don moi suot thoi gian do,
     * va loi tho loang ra thanh 500. Don cu da qua HAN_DON, dai hon han ta bao MoMo qua
     * orderExpireTime, nen no gan nhu chac chan da dong o phia MoMo — di tiep la an toan, chi can
     * de lai dau vet.
     */
    @Test
    @DisplayName("Minor: MoMo /query chet o nhip 0b -> van tao duoc don moi, co canh bao")
    void query_chet_van_tao_duoc_don_moi() {
        Payment donCu = new Payment(invoiceId, 500_000, "MOMO", "PENDING", "ORD-CU");
        when(paymentService.timDonDangCho(invoiceId)).thenReturn(donCu);   // het han: conHan() false
        when(momo.queryStatus("ORD-CU")).thenThrow(new RuntimeException("MoMo /query 503"));
        donMoi();
        when(momo.createPayment(anyString(), anyLong(), anyString()))
                .thenReturn(new PaymentGateway.CreateResult("https://momo.vn/pay/moi", "{}"));
        when(paymentService.luuPayUrl(any(), any())).thenReturn("https://momo.vn/pay/moi");

        assertThat(checkout.startMoMo(invoiceId).payUrl()).isEqualTo("https://momo.vn/pay/moi");

        assertThat(logAppender.list)
                .as("bo qua buoc doi chieu voi MoMo phai de lai dau vet kem orderId")
                .anyMatch(e -> e.getLevel() == Level.WARN && e.getFormattedMessage().contains("ORD-CU"));
    }
}
