package vn.edu.srp.billing;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import vn.edu.srp.billing.dto.PayResponse;
import vn.edu.srp.billing.payment.PaymentGateway;

import java.util.UUID;

/**
 * Dieu phoi luong tao don MoMo. Lop nay CO Y khong co mot @Transactional nao: no chi ghep
 * cac nhip lai voi nhau, con moi nhip cham DB la mot phuong thuc @Transactional cua
 * {@link PaymentService} — mot BEAN KHAC, tiem qua constructor, nen loi goi di qua AOP proxy
 * cua Spring va transaction that su co hieu luc.
 *
 * <p>Truoc day startMoMo() nam trong chinh PaymentService va goi cac nhip qua mot field
 * "self" tu-autowire (@Lazy). No chay dung, nhung de lai mot cai bay im lang: "self" la field
 * mutable mac dinh bang "this", ai lo viet {@code datChoDon(...)} thay vi {@code self.datChoDon(...)}
 * thi mat transaction ma khong co loi bien dich, khong test nao do. Tach bean nay di theo dung
 * mau hinh Task 5 ({@link QuaHanJob} dieu phoi + {@link QuaHanInvoiceProcessor} giu transaction):
 * o day khong the goi nham vi cac phuong thuc @Transactional don gian la KHONG ton tai trong lop nay.
 *
 * <p>Ba nhip, va viec tach nhip la CO Y: loi goi HTTP ra MoMo KHONG duoc nam trong transaction.
 * Truoc day no nam trong, nen MoMo tao don xong ma response timeout la transaction rollback,
 * dong Payment bien mat, IPN ve sau khong khop duoc — tien da tru cua khach ma he thong khong
 * con dau vet. Nay orderId duoc commit TRUOC khi goi MoMo.
 */
@Service
public class MoMoCheckoutService {

    private static final Logger log = LoggerFactory.getLogger(MoMoCheckoutService.class);

    private final PaymentService paymentService;
    private final PaymentGateway momo;

    MoMoCheckoutService(PaymentService paymentService, PaymentGateway momo) {
        this.paymentService = paymentService;
        this.momo = momo;
    }

    /** Tao (hoac tai dung) don thanh toan MoMo. Idempotent theo hoa don. */
    public PayResponse startMoMo(UUID invoiceId) {
        // NHIP 0 (transaction doc): don dang cho con han thi tra luon — LOP 2.
        Payment dangCho = paymentService.timDonDangCho(invoiceId);
        if (dangCho != null && dangCho.conHan()) return new PayResponse(dangCho.getPayUrl());

        // NHIP 0b: don het han. Hoi MoMo trang thai THAT (NGOAI transaction, vi la goi mang)
        // roi chot, phong truong hop khach vua tra sat gio het han.
        if (dangCho != null) {
            paymentService.chotTheoKetQua(dangCho.getOurOrderId(), momo.queryStatus(dangCho.getOurOrderId()));
        }

        // NHIP 1 (transaction): dat cho mot don moi roi commit.
        Payment p = paymentService.datChoDon(invoiceId);

        // NHIP 2 (NGOAI transaction): goi mang.
        PaymentGateway.CreateResult res;
        try {
            res = momo.createPayment(p.getOurOrderId(), p.getAmount(), "Thanh toan " + invoiceId);
        } catch (RuntimeException e) {
            // I4 — nhip 1 da COMMIT hoa don sang PROCESSING, khong con transaction nao de rollback.
            // Khong go thi hoa don ket PROCESSING vinh vien. Loi cua chinh viec go khong duoc che
            // mat loi goc nen nuot va log rieng.
            try {
                paymentService.goHoaDonKhoiXuLy(invoiceId);
            } catch (RuntimeException loiGo) {
                log.error("Khong go duoc hoa don khoi PROCESSING sau khi tao don MoMo that bai. "
                        + "invoiceId={}", invoiceId, loiGo);
            }
            // I5 — ApiException khong co constructor nhan cause va ta KHONG doi ApiException chi vi
            // cho nay, nen log la duong song duy nhat cua nguyen nhan goc: thieu no thi timeout,
            // chu ky sai va payUrl null deu ra cung mot dong "khong tao duoc don thanh toan MoMo",
            // khong doi soat duoc. Ban ghi Payment CO Y giu nguyen PENDING: MoMo co the da tao don
            // that du response hong, va hang do la thu duy nhat khop duoc IPN ve sau.
            log.error("Tao don MoMo that bai. invoiceId={} orderId={} paymentId={}",
                    invoiceId, p.getOurOrderId(), p.getId(), e);
            throw new ApiException(HttpStatus.BAD_GATEWAY, "khong tao duoc don thanh toan MoMo");
        }

        // NHIP 3 (transaction): ghi payUrl + han.
        return new PayResponse(paymentService.luuPayUrl(p.getId(), res));
    }
}
