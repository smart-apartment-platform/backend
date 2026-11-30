package vn.edu.srp.billing.service;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.billing.entity.PaymentIpnLog;
import vn.edu.srp.billing.repository.PaymentIpnLogRepository;

/**
 * Ghi mot dong nhat ky IPN trong GIAO DICH RIENG.
 *
 * <p>Tach thanh bean rieng vi hai ly do, giong het khuon mau {@link OverdueJob} +
 * {@link OverdueInvoiceProcessor}:
 *
 * <ul>
 *   <li>{@code REQUIRES_NEW} la ban chat cua viec nay, khong phai lam cho chac. {@code settle()}
 *       nem khi chu ky MoMo khong hop le va keo ca transaction xu ly rollback; neu dong nhat ky
 *       ghi chung transaction do thi no bien mat cung — dung o truong hop can no nhat, vi mot IPN
 *       khong qua duoc chu ky la thu dang nghi nhat trong ca luong.</li>
 *   <li>{@code @Transactional} goi noi bo trong cung class khong di qua AOP proxy nen khong co
 *       tac dung. Neu de phuong thuc nay o {@code PaymentService}, no chay chung transaction voi
 *       {@code handleIpn} ma khong mot loi bien dich nao bao.</li>
 * </ul>
 *
 * <p>Danh doi: REQUIRES_NEW muon them MOT ket noi nua trong khi transaction ngoai van dang giu
 * ket noi cua no. Duong IPN co luu luong thap nen chap nhan duoc, nhung neu sau nay dat lai kich
 * thuoc pool thi phai tinh ca cho nay.
 */
@Component
public class PaymentIpnLogWriter {

    /** Do dai cot order_id trong V6__payment_idempotency.sql. */
    private static final int ORDER_ID_MAX_LENGTH = 50;

    private final PaymentIpnLogRepository logs;

    PaymentIpnLogWriter(PaymentIpnLogRepository logs) {
        this.logs = logs;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void write(String orderId, String rawBody, boolean matched) {
        logs.save(new PaymentIpnLog(truncate(orderId), rawBody, matched));
    }

    /**
     * /payments/momo/ipn la duong PUBLIC (MoMo goi server-to-server, khong co JWT): ai cung gui
     * duoc mot orderId dai hon VARCHAR(50). De nguyen thi INSERT chet va MAT LUON dong nhat ky —
     * dung cai ma bang nay sinh ra de giu. Gia tri day du van con nguyen trong raw_body.
     */
    private static String truncate(String orderId) {
        return orderId == null || orderId.length() <= ORDER_ID_MAX_LENGTH
                ? orderId
                : orderId.substring(0, ORDER_ID_MAX_LENGTH);
    }
}
