package vn.edu.srp.billing.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import vn.edu.srp.billing.dto.PayResponse;
import vn.edu.srp.billing.dto.PaymentResponse;
import vn.edu.srp.billing.client.MoMoGateway;
import vn.edu.srp.billing.client.PaymentGateway;

import java.util.UUID;
import vn.edu.srp.billing.exception.ApiException;
import vn.edu.srp.billing.config.HttpClientConfig;
import vn.edu.srp.billing.entity.Payment;

/**
 * Dieu phoi luong tao don MoMo. Lop nay CO Y khong co mot @Transactional nao: no chi ghep
 * cac nhip lai voi nhau, con moi nhip cham DB la mot phuong thuc @Transactional cua
 * {@link PaymentService} — mot BEAN KHAC, tiem qua constructor, nen loi goi di qua AOP proxy
 * cua Spring va transaction that su co hieu luc.
 *
 * <p>Truoc day startMoMo() nam trong chinh PaymentService va goi cac nhip qua mot field
 * "self" tu-autowire (@Lazy). No chay dung, nhung de lai mot cai bay im lang: "self" la field
 * mutable mac dinh bang "this", ai lo viet {@code reserveOrder(...)} thay vi {@code self.reserveOrder(...)}
 * thi mat transaction ma khong co loi bien dich, khong test nao do. Tach bean nay di theo dung
 * mau hinh Task 5 ({@link OverdueJob} dieu phoi + {@link OverdueInvoiceProcessor} giu transaction):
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

    public MoMoCheckoutService(PaymentService paymentService, PaymentGateway momo) {
        this.paymentService = paymentService;
        this.momo = momo;
    }

    /** Tao (hoac tai dung) don thanh toan MoMo. Idempotent theo hoa don. */
    public PayResponse startMoMo(UUID invoiceId) {
        // Kiểm tra trước nhip đọc/đặt chỗ để môi trường chưa có credential không tạo
        // payment PENDING không có payUrl và không đẩy hóa đơn vào PROCESSING.
        if (momo instanceof MoMoGateway gateway && !gateway.isConfigured()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Thanh toán MoMo chưa được cấu hình cho môi trường này");
        }
        // NHIP 0 (transaction doc): don dang cho con han thi tra luon — LOP 2.
        Payment pending = paymentService.findPendingOrder(invoiceId);
        if (pending != null && pending.stillValid()) return new PayResponse(pending.getPayUrl());

        // NHIP 0b: don het han. Hoi MoMo trang thai THAT (NGOAI transaction, vi la goi mang)
        // roi chot, phong truong hop khach vua tra sat gio het han.
        if (pending != null) {
            PaymentGateway.MoMoResult result = tryQueryStatus(pending.getOurOrderId());
            if (result == null) {
                // Han cua captureWallet khong duoc MoMo cong bo ro rang. Neu /query dang loi,
                // khong the chung minh don cu da chet; tao don moi luc nay co the de ca hai URL
                // cung thanh toan duoc. Giu nguyen payment/invoice va cho cu dan doi soat lai.
                throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                        "Chưa xác minh được đơn MoMo trước đó; vui lòng kiểm tra lại sau");
            }
            PaymentResponse reconciled = paymentService.settleByResult(pending.getOurOrderId(), result)
                    .orElseThrow(() -> new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                            "Không tìm thấy đơn MoMo để đối soát; vui lòng liên hệ ban quản lý"));
            if (!"FAILED".equals(reconciled.status())) {
                // Thành công thì reserveOrder cũng sẽ từ chối do hóa đơn đã thu; PENDING / trạng
                // thái chưa biết thì phải giữ nguyên đơn cũ để IPN hoặc lần query sau còn chốt được.
                throw new ApiException(HttpStatus.CONFLICT,
                        "Đơn MoMo trước chưa có kết quả cuối cùng; hãy kiểm tra trạng thái giao dịch");
            }
        }

        // NHIP 1 (transaction): dat cho mot don moi roi commit.
        Payment p = paymentService.reserveOrder(invoiceId);

        // reserveOrder doc LAI co khoa truoc khi quyet dinh, nen no co the NHUONG LAI mot don van con
        // song: mot luong khac vua ghi xong payUrl trong dung cua so giua nhip 0 va nhip 1 o tren.
        // Don do da co mot don THAT o MoMo roi — goi /create them mot lan nua la mo don thu hai cho
        // cung mot hoa don, tuc la mo duong tru tien hai lan. Chi don MOI dat cho moi co payUrl NULL.
        if (p.getPayUrl() != null) return new PayResponse(p.getPayUrl());

        // NHIP 2 (NGOAI transaction): goi mang.
        PaymentGateway.CreateResult res;
        try {
            res = momo.createPayment(p.getOurOrderId(), p.getAmount(), "Thanh toan " + invoiceId);
        } catch (RuntimeException e) {
            // I4 — nhip 1 da COMMIT hoa don sang PROCESSING, khong con transaction nao de rollback.
            // Khong go thi hoa don ket PROCESSING vinh vien. Loi cua chinh viec go khong duoc che
            // mat loi goc nen nuot va log rieng.
            tryReleaseInvoiceFromProcessing(invoiceId);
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
        try {
            return new PayResponse(paymentService.savePayUrl(p.getId(), res));
        } catch (RuntimeException e) {
            // I2 — luuPayUrl tu choi (409: mot IPN da chot don nay, hoac mot request F5 song song
            // da buoc no nhuong cho) hoac DB hong. Nhip 1 da COMMIT hoa don sang PROCESSING nen
            // khong con transaction nao rollback ho: khong go o day thi hoa don ket PROCESSING
            // vinh vien. Nem tiep dung loi goc, khong boc lai.
            //
            // Minor 1 (vong 3) — comment cu o day khang dinh rang "hoa don CON o PROCESSING" da du
            // de phan biet. No SAI: khi 409 den tu viec mot luong B dat cho LAI, hoa don dung la
            // con PROCESSING, nhung PROCESSING do la cua B va B da co payUrl con song. Dieu kien
            // that su nam trong releaseInvoiceFromProcessing: chi go khi khong con don MoMo nao CON HAN.
            tryReleaseInvoiceFromProcessing(invoiceId);
            throw e;
        }
    }

    /**
     * Xac nhan ket qua mot don khi MoMo da redirect ve {@code /billing/return}.
     *
     * <p>Ba nhip, va viec tach nhip o day la CUNG MOT LY DO voi startMoMo: loi goi HTTP ra MoMo
     * KHONG duoc nam trong transaction. Truoc day ca phep doc CO KHOA hang payment lan loi goi
     * {@code /query} nam chung mot {@code @Transactional} trong PaymentService: mot /query cham
     * (RestClient nay moi co read timeout tu {@link HttpClientConfig}) giu khoa hang do suot thoi
     * gian cho, chan moi IPN cua chinh don do, va voi pool 10 connection thi vai request nhu vay
     * la du lam dung ca billing-service. Duong nay nay cu dan cham toi duoc tu /billing/return.
     */
    public PaymentResponse confirm(String orderId) {
        paymentService.validateOrderExists(orderId);                        // NHIP 0 (transaction doc)
        PaymentGateway.MoMoResult r = momo.queryStatus(orderId);      // NHIP 1 (NGOAI transaction)
        return paymentService.settleByResult(orderId, r)              // NHIP 2 (transaction ghi)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay giao dich"));
    }

    /**
     * Hoi MoMo trang thai mot don; tra ve null neu khong hoi duoc. Ben goi phai dung viec tao
     * don moi khi nhan null vi chua co bang chung don cu da ket thuc.
     *
     * <p>Khong hoi duoc trang thai co the tam thoi chan tao don moi. Day la chu y de khong co hai
     * payUrl cung con kha nang thu tien; chi resultCode that bai cuoi cung theo danh sach MoMo moi
     * cho phep thay don cu.
     */
    private PaymentGateway.MoMoResult tryQueryStatus(String orderId) {
        try {
            return momo.queryStatus(orderId);
        } catch (RuntimeException e) {
            log.warn("Khong hoi duoc trang thai don cu o MoMo; giu don cu, chua tao don moi. "
                    + "orderId={}", orderId, e);
            return null;
        }
    }

    /** Go hoa don khoi PROCESSING, nuot loi cua chinh viec go de no khong che mat loi goc. */
    private void tryReleaseInvoiceFromProcessing(UUID invoiceId) {
        try {
            paymentService.releaseInvoiceFromProcessing(invoiceId);
        } catch (RuntimeException releaseError) {
            log.error("Khong go duoc hoa don khoi PROCESSING. invoiceId={}", invoiceId, releaseError);
        }
    }
}
