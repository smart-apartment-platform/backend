package vn.edu.srp.billing.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.billing.dto.*;
import vn.edu.srp.billing.client.PaymentGateway;
import vn.edu.srp.common.outbox.OutboxRecorder;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import vn.edu.srp.billing.exception.ApiException;
import vn.edu.srp.billing.entity.BankTransferChannel;
import vn.edu.srp.billing.event.BillingEvent;
import vn.edu.srp.billing.entity.Invoice;
import vn.edu.srp.billing.repository.InvoiceRepository;
import vn.edu.srp.billing.client.MoMoGateway;
import vn.edu.srp.billing.entity.Payment;
import vn.edu.srp.billing.repository.PaymentRepository;

@Service
public class PaymentService {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(PaymentService.class);

    /**
     * Các resultCode MoMo công bố là trạng thái chưa cuối cùng. Phải giữ payment PENDING để
     * IPN hoặc lần query tiếp theo còn chốt được; đặc biệt 42 là order chưa được MoMo tìm thấy,
     * có thể xảy ra khi request /create vẫn đang chạy.
     */
    private static final java.util.Set<Integer> NON_FINAL_RESULT_CODES = java.util.Set.of(
            10, 11, 12, 13, 20, 21, 22, 40, 41, 42, 43, 45, 47,
            1000, 7000, 7002, 9000);

    /** Chỉ những mã được MoMo đánh dấu final mới cho phép giải phóng đơn chờ và thử lại. */
    private static final java.util.Set<Integer> FINAL_FAILURE_RESULT_CODES = java.util.Set.of(
            98, 99, 1001, 1002, 1003, 1004, 1005, 1006, 1007, 1017, 1026,
            4001, 4002, 4100);

    /**
     * Khoang thoi gian he thong tai su dung payUrl truoc khi bat dau hoi trang thai MoMo.
     * Dat dai hon {@link vn.edu.srp.billing.client.MoMoGateway#MOMO_ORDER_EXPIRY} de tranh
     * ngung tai su dung som hon moc ta khai bao trong request.
     *
     * <p>Day KHONG phai bang chung don MoMo da het han. Tai lieu MoMo hien tai khong liet ke
     * {@code orderExpireTime} cho {@code requestType: captureWallet}; don chi duoc thay the sau
     * khi MoMo tra resultCode that bai cuoi cung. Query loi, trang thai chua cuoi cung, hoac ma
     * khong nhan dien deu giu payment PENDING va khong mo them payUrl.
     *
     * <p>Migration V6 chi don cac ban ghi cu mot lan luc migrate; nguong 30 phut trong migration
     * khong phai job runtime. Khong sua migration da chay tren cac DB dev de tranh lech checksum.
     * Test {@code MoMoIdempotencyTest#han_don_phai_dai_hon_han_gui_momo} giu quan he voi moc request.
     */
    public static final Duration ORDER_TTL = Duration.ofMinutes(25);

    private final InvoiceRepository invoices;
    private final PaymentRepository payments;
    private final OutboxRecorder outbox;
    private final PaymentGateway momo;      // chi dung o IPN (verifyIpn); luong thu cong khong cham toi
    private final ObjectMapper json;
    private final PaymentIpnLogWriter ipnLogWriter;

    public PaymentService(InvoiceRepository invoices, PaymentRepository payments, OutboxRecorder outbox,
                   PaymentGateway momo, ObjectMapper json, PaymentIpnLogWriter ipnLogWriter) {
        this.invoices = invoices; this.payments = payments; this.outbox = outbox;
        this.momo = momo; this.json = json; this.ipnLogWriter = ipnLogWriter;
    }

    /** Hoa don da PAID/CANCELLED thi MOI duong thu tien deu phai dung lai — thu them mot lan
     *  nua la thu hai lan tren cung mot hoa don. */
    private static boolean cannotCollect(Invoice inv) {
        return "PAID".equals(inv.getStatus()) || "CANCELLED".equals(inv.getStatus());
    }

    @Transactional
    public PaymentResponse recordManual(UUID invoiceId, RecordPaymentRequest req) {
        // Thu tien mat xong ma de lai mot don MoMo con song la de nguyen duong thu lan hai:
        // cu dan F5 tab cu van nhan duoc payUrl do va van tra duoc. Vo hieu ngay trong cung
        // transaction. Lam KE CA khi so tien thu tay chua du: so tien cua don MoMo duoc chot mot
        // lan luc dat cho (theo phan con no LUC DO), thu them tay xong thi no da sai — tra tiep la
        // thua tien.
        //
        // Doc don MoMo CO KHOA va doc TRUOC hoa don, vi hai le:
        // (1) THU TU KHOA phai giong settle() — payment truoc, hoa don sau. Neu o day khoa hoa don
        //     truoc roi moi doi khoa payment, hai duong bat tay nguoc chieu va Postgres abort mot
        //     trong hai vi deadlock. Day khong phai kich ban hiem: no la dung luc ke toan thu tien
        //     mat trong khi IPN cua chinh don do dang ve.
        // (2) Khong khoa thi day la doc-roi-ghi: mot IPN vua chot don nay thanh SUCCEEDED, ta doc
        //     ban cu thay PENDING roi ghi de FAILED (UPDATE ... WHERE id, khong doc lai) — xoa mat
        //     mot lan thu tien. Voi truy van co khoa, ta cho lay duoc khoa roi doi chieu LAI dieu
        //     kien WHERE: don da SUCCEEDED khong con khop 'PENDING' nua nen khong tra ve.
        Payment pendingMomoOrder = payments.findPendingMoMoForUpdate(invoiceId).orElse(null);
        Payment pendingBankTransfer = payments.findPendingBankTransferForUpdate(invoiceId).orElse(null);
        Invoice inv = invoices.findByIdForUpdate(invoiceId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay hoa don"));
        if (pendingBankTransfer != null || payments.findPendingBankTransfer(invoiceId).isPresent()) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "hóa đơn đang chờ quản lý xác nhận chuyển khoản");
        }
        if (pendingMomoOrder == null && payments.findPendingMoMo(invoiceId).isPresent()) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "hóa đơn đang có giao dịch MoMo cần được đối soát trước");
        }
        if (cannotCollect(inv)) {
            throw new ApiException(HttpStatus.CONFLICT, "hoa don khong o trang thai thu duoc");
        }
        // Thu vuot phan con no thi hoa don van chot PAID va doanh thu bi doi len so tien thua.
        long conNo = inv.getTotalAmount() - totalCollected(invoiceId);
        if (req.amount() > conNo) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "so tien thu (" + req.amount() + ") vuot phan con no cua hoa don (" + conNo + ")");
        }
        if (pendingMomoOrder != null) pendingMomoOrder.setStatus("FAILED");
        // Don MoMo vua chet la mot loi ra khoi PROCESSING: neu so thu tay chua du thi
        // settleInvoiceIfFullyPaid ben duoi khong dung toi trang thai, hoa don se ket PROCESSING.
        boolean vuaQuaHan = leaveProcessing(inv);
        Payment p = new Payment(inv.getId(), req.amount(), "MANUAL", "SUCCEEDED", null);
        p.setPaidAt(Instant.now());
        p = payments.save(p);
        settleInvoiceIfFullyPaid(inv, p);
        // Bao qua han SAU khi chot: thu du thi hoa don da PAID, khong bao "qua han" cho cu dan vua tra.
        if (vuaQuaHan && "OVERDUE".equals(inv.getStatus())) outbox.record(BillingEvent.overdue(inv));
        return toResponse(p);
    }

    /** Cư dân báo đã chuyển khoản; chỉ tạo khoản chờ, chưa ghi nhận doanh thu/đánh dấu hóa đơn PAID. */
    @Transactional
    public PaymentResponse requestBankTransfer(UUID invoiceId) {
        return requestBankTransfer(invoiceId, BankTransferChannel.BANK);
    }

    @Transactional
    public PaymentResponse requestBankTransfer(UUID invoiceId, BankTransferChannel channel) {
        Payment pendingMomoOrder = payments.findPendingMoMoForUpdate(invoiceId).orElse(null);
        Payment pendingTransfer = payments.findPendingBankTransferForUpdate(invoiceId).orElse(null);
        Invoice inv = invoices.findByIdForUpdate(invoiceId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "không tìm thấy hóa đơn"));
        if (cannotCollect(inv)) {
            throw new ApiException(HttpStatus.CONFLICT, "hóa đơn không ở trạng thái nhận thanh toán được");
        }
        if (pendingMomoOrder != null || payments.findPendingMoMo(invoiceId).isPresent()
                || "PROCESSING".equals(inv.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "hóa đơn đang có giao dịch MoMo cần được đối soát trước");
        }

        // Re-read sau khi giữ khóa hóa đơn: request MoMo hoặc request chuyển khoản khác có thể
        // vừa commit trong lúc request này chờ khóa.
        Payment currentTransfer = payments.findPendingBankTransfer(invoiceId).orElse(null);
        if (currentTransfer != null) return existingTransfer(currentTransfer, channel);
        if (pendingTransfer != null && "PENDING".equals(pendingTransfer.getStatus())) {
            return existingTransfer(pendingTransfer, channel);
        }

        long remaining = inv.getTotalAmount() - totalCollected(invoiceId);
        if (remaining <= 0) {
            throw new ApiException(HttpStatus.CONFLICT, "hóa đơn không còn khoản phải thu");
        }
        Payment request = new Payment(invoiceId, remaining, "BANK_TRANSFER", "PENDING", null);
        request.setTransferChannel(channel);
        return toResponse(payments.save(request));
    }

    private PaymentResponse existingTransfer(Payment request, BankTransferChannel channel) {
        BankTransferChannel existing = request.getTransferChannel() == null
                ? BankTransferChannel.BANK : request.getTransferChannel();
        if (existing != channel) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "Hóa đơn đã có yêu cầu qua phương thức khác đang chờ quản lý đối chiếu.");
        }
        return toResponse(request);
    }

    @Transactional(readOnly = true)
    public java.util.List<PendingBankTransferResponse> pendingBankTransfers() {
        return payments.findPendingBankTransfers();
    }

    /** Chỉ quản lý xác nhận được biến động ngân hàng; từ chối giải phóng yêu cầu, không thu tiền. */
    @Transactional
    public PaymentResponse reviewBankTransfer(UUID paymentId, boolean approved) {
        Payment payment = payments.findByIdForUpdate(paymentId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "không tìm thấy yêu cầu chuyển khoản"));
        if (!"BANK_TRANSFER".equals(payment.getMethod())) {
            throw new ApiException(HttpStatus.NOT_FOUND, "không tìm thấy yêu cầu chuyển khoản");
        }
        if (!"PENDING".equals(payment.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "yêu cầu chuyển khoản đã được xử lý");
        }
        Invoice invoice = invoices.findByIdForUpdate(payment.getInvoiceId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "không tìm thấy hóa đơn"));
        if ("CANCELLED".equals(invoice.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "hóa đơn đã bị hủy");
        }
        if (approved) {
            long remaining = invoice.getTotalAmount() - totalCollected(invoice.getId());
            if (payment.getAmount() > remaining) {
                throw new ApiException(HttpStatus.CONFLICT,
                        "số tiền chờ xác nhận vượt khoản còn phải thu; cần đối soát thủ công");
            }
            payment.setStatus("SUCCEEDED");
            payment.setPaidAt(Instant.now());
            settleInvoiceIfFullyPaid(invoice, payment);
        } else {
            payment.setStatus("FAILED");
        }
        return toResponse(payment);
    }

    /** Cong tong payment SUCCEEDED; du total thi hoa don -> PAID va phat payment.received. */
    void settleInvoiceIfFullyPaid(Invoice inv, Payment justSaved) {
        if ("CANCELLED".equals(inv.getStatus())) {
            // InvoiceService cam tuyet doi viec hoa don da CANCELLED quay lai trang thai khac, va
            // lat no thanh PAID la thu nguy hiem nhat: hoa don thuong bi huy vi lap sai va da co
            // hoa don thay the — chot PAID o day nghia la cu dan tra ca hai ma he thong bao on.
            // Chi de lai dau vet, giong nhanh recordPaymentOnSettledInvoice; nguoi doi soat quyet dinh.
            log.error("DOI SOAT TAY: tien ve tren hoa don DA HUY (status=CANCELLED) — KHONG chot PAID. "
                            + "invoiceId={} code={} paymentId={} orderId={} method={} amount={}",
                    inv.getId(), inv.getCode(), justSaved.getId(), justSaved.getOurOrderId(),
                    justSaved.getMethod(), justSaved.getAmount());
            return;
        }
        long totalPaid = totalCollected(inv.getId());
        if (!"PAID".equals(inv.getStatus()) && totalPaid >= inv.getTotalAmount()) {
            inv.setStatus("PAID");
            outbox.record(BillingEvent.paymentReceived(inv, justSaved));
        }
    }

    /** Tong cac payment DA THU DUOC cua mot hoa don. Chi dua vao repository (da gom ban vua luu
     *  vi cung transaction, Hibernate flush truoc query) — tranh dem doi so voi cong tay. */
    private long totalCollected(UUID invoiceId) {
        return payments.findByInvoiceIdAndStatus(invoiceId, "SUCCEEDED").stream()
                .mapToLong(Payment::getAmount).sum();
    }

    /**
     * Nhip 0 cua startMoMo. CO Y load ca Invoice de ap guard PAID/CANCELLED NGAY TAI DAY:
     * duong nhanh (don con han -> tra lai payUrl cu) khong di qua reserveOrder, nen neu guard chi
     * nam o reserveOrder thi duong nhanh di vong qua no. Kich ban that: ke toan thu tien mat ->
     * hoa don PAID; cu dan F5 tab cu -> nhan lai payUrl con song -> tra -> IPN chot SUCCEEDED
     * -> settleInvoiceIfFullyPaid thay da PAID nen khong phat event. Hoa don thu hai lan, im lang.
     */
    @Transactional(readOnly = true)
    Payment findPendingOrder(UUID invoiceId) {
        Invoice inv = invoices.findById(invoiceId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay hoa don"));
        if (cannotCollect(inv)) {
            throw new ApiException(HttpStatus.CONFLICT, "hoa don khong o trang thai tra duoc");
        }
        if (payments.findPendingBankTransfer(invoiceId).isPresent()) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "hóa đơn đang chờ quản lý xác nhận chuyển khoản");
        }
        return payments.findPendingMoMo(invoiceId).orElse(null);
    }

    /**
     * Nhip 0 cua luong xac nhan (xem {@link MoMoCheckoutService#confirm}). Don phai ton tai TRUOC
     * khi ta goi MoMo: mot orderId la khong duoc bien thanh mot loi goi mang ra ngoai, va
     * "khong tim thay giao dich" phai ra 404 chu khong phai 500 khi /query hong.
     *
     * <p>Doc KHONG khoa la dung o day: no khong dan toi phep ghi nao: chinh phep chot ben duoi moi
     * doc lai CO KHOA. Va truy van tra ve boolean chu khong phai entity Payment, nen bat bien
     * "moi lan doc Payment theo orderId deu la doc co khoa" (xem {@link PaymentRepository}) van con.
     */
    @Transactional(readOnly = true)
    void validateOrderExists(String orderId) {
        if (!payments.existsByOurOrderId(orderId)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "khong tim thay giao dich");
        }
    }

    /**
     * Chot mot giao dich theo ket qua DA LAY TU MoMo. Nguoi goi phai lay ket qua do NGOAI
     * transaction (xem {@link MoMoCheckoutService}); day la nhip ghi, chi cham DB.
     *
     * <p>Tra ve rong khi khong co don nao mang orderId do — nhip 0b cua startMoMo bo qua, con
     * duong xac nhan doi no thanh 404.
     */
    @Transactional
    public java.util.Optional<PaymentResponse> settleByResult(String orderId, PaymentGateway.MoMoResult r) {
        return payments.findByOurOrderIdForUpdate(orderId).map(p -> {
            settle(p, r);
            return toResponse(p);
        });
    }

    @Transactional
    Payment reserveOrder(UUID invoiceId) {
        // Ca HAI phep doc o day deu CO KHOA, va deu phai lay TRUOC moi quyet dinh ben duoi. Thu tu
        // la thu tu co dinh cua moi duong cham toi payment: payment TRUOC, hoa don SAU (§5b).
        //
        // (1) Hang payment: nhip 0 cua startMoMo co the da hoi trang thai truoc mot request /create
        //     dang chay song song. Sau khi lay khoa, neu hang PENDING moi nay chua co payUrl hoac
        //     da het moc tai su dung, KHONG duoc danh FAILED theo anh chup cu; tra 409 va doi soat
        //     lai o lan bam tiep theo. findPendingMoMoForUpdate buoc Postgres danh gia lai WHERE
        //     sau khi lay khoa.
        //
        // (2) Hang hoa don: guard khongConThuDuoc() ben duoi la thu DUY NHAT chan viec mo them mot
        //     cua thu tien tren hoa don da PAID/CANCELLED, nen no khong duoc doc mot anh cu. Ke
        //     toan thu tien mat song song (recordManual -> PAID + payment.received) thi ban khong
        //     khoa van thay UNPAID, daThuDuoc() van ra 0 -> con no nguyen so, va ta mo mot don MoMo
        //     PENDING roi DAP PROCESSING len hoa don vua PAID: cu dan cam mot payUrl con song tren
        //     mot hoa don da thu du tien. Doc co khoa buoc ta doi den luot roi doc ban MOI NHAT.
        //
        // Phep doc payment PHAI dung truoc phep doc hoa don, nen ca hai deu nam tren dau phuong
        // thuc; cac quyet dinh giu nguyen thu tu cu ben duoi.
        Payment existing = payments.findPendingMoMoForUpdate(invoiceId).orElse(null);
        Invoice inv = invoices.findByIdForUpdate(invoiceId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay hoa don"));
        if (cannotCollect(inv)) {
            throw new ApiException(HttpStatus.CONFLICT, "hoa don khong o trang thai tra duoc");
        }
        if (payments.findPendingBankTransfer(invoiceId).isPresent()) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "hóa đơn đang chờ quản lý xác nhận chuyển khoản");
        }
        if (inv.getTotalAmount() <= 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "hoa don khong co so tien de thanh toan");
        }
        // Don MoMo phai theo PHAN CON NO, khong theo totalAmount. Thu tay mot phan la luong duoc
        // ho tro (RecordPaymentRequest chi rang buoc @Positive, settleInvoiceIfFullyPaid chot PAID theo
        // cong don), nen hoa don 500k da thu tay 200k ma tao don MoMo 500k la thu thua 200k.
        long remainingDue = inv.getTotalAmount() - totalCollected(invoiceId);
        if (remainingDue <= 0) {
            // Khac hoan toan voi totalAmount <= 0 (hoa don lap sai, 400): o day hoa don HOP LE va da
            // thu du — le ra settleInvoiceIfFullyPaid da dua no ve PAID. Con vao duoc day nghia la co gi
            // do lech, khong duoc am tham tao them mot don thu nua.
            throw new ApiException(HttpStatus.CONFLICT, "hoa don da thu du tien, khong con gi de thanh toan");
        }

        if (existing != null && existing.stillValid()) {
            // Don cu VAN SONG: nhuong lai chinh no, dung nhu Lop 2 o nhip 0 cua startMoMo. Nguoi
            // goi thay payUrl da co san thi tra luon, khong goi /create lan hai.
            return existing;
        }
        if (existing != null) {
            // Don PENDING nay co the vua duoc tao boi request khac sau buoc query o nhip 0. Khong
            // the goi MoMo /query ben trong transaction giu khoa; danh FAILED o day se lam IPN tien
            // that ve sau khong chot duoc. Tra 409 de request tiep theo doi soat lai don cu.
            throw new ApiException(HttpStatus.CONFLICT,
                    "Đơn MoMo trước đó đang được đối soát; chưa thể tạo đơn thanh toán mới");
        }

        // Dung inv.getCode() (VD "INV-2026-0001", toi da 30 ky tu) chu KHONG dung invoiceId
        // (UUID 36 ky tu): our_order_id la VARCHAR(50), ghep voi UUID se vuot qua 50 ky tu va
        // INSERT loi that su tren Postgres (mock khong bat duoc vi khong ep do dai cot).
        String orderId = "ORD-" + inv.getCode() + "-" + System.currentTimeMillis();
        Payment p = payments.save(new Payment(invoiceId, remainingDue, "MOMO", "PENDING", orderId));
        p.setExpiresAt(Instant.now().plus(ORDER_TTL));
        inv.setStatus("PROCESSING");
        return p;
    }

    @Transactional
    String savePayUrl(UUID paymentId, PaymentGateway.CreateResult res) {
        Payment p = payments.findById(paymentId).orElseThrow();
        // Luoi cuoi cho mot payUrl rong. MoMoGateway da tu choi tu tang cong (resultCode != 0 ->
        // nem), nhung khong duoc de bat bien nay phu thuoc mot cai gateway duy nhat: mot payUrl
        // null di het duong nay se duoc lop idempotency CACHE LAI, va tu do moi lan bam sau deu
        // nhan lai 200 kem payUrl null — trinh duyet chay `location.href = null`.
        if (res.payUrl() == null || res.payUrl().isBlank()) {
            log.error("DOI SOAT TAY: MoMo tra ve khong co payUrl nhung khong bao loi. "
                            + "paymentId={} orderId={} rawResponse={}",
                    p.getId(), p.getOurOrderId(), res.rawResponse());
            throw new ApiException(HttpStatus.BAD_GATEWAY, "khong tao duoc don thanh toan MoMo");
        }
        if (!"PENDING".equals(p.getStatus())) {
            // Cua so hep giua nhip 2 va nhip 3: mot IPN da chot don nay, hoac mot request F5 song
            // song da buoc no nhuong cho. MoMo VAN co mot don that ung voi payUrl nay, nen phat no
            // ra la mo mot cua tra tien ma IPN ve se khong chot duoc (don da khong con PENDING).
            // Tu choi va de lai dau vet — dong thoi khong ghi de raw_response cua lan settle truoc.
            log.error("DOI SOAT TAY: MoMo da tao don nhung payment khong con PENDING nen KHONG phat "
                            + "payUrl. paymentId={} orderId={} status={} payUrl={}",
                    p.getId(), p.getOurOrderId(), p.getStatus(), res.payUrl());
            throw new ApiException(HttpStatus.CONFLICT, "don thanh toan da doi trang thai, vui long thu lai");
        }
        p.setPayUrl(res.payUrl());
        p.setRawResponse(res.rawResponse());
        p.setExpiresAt(Instant.now().plus(ORDER_TTL));
        return res.payUrl();
    }

    /**
     * Go hoa don khoi PROCESSING khi nhip 2 (goi MoMo) that bai.
     *
     * <p>Nhip 1 da COMMIT inv.setStatus("PROCESSING") roi nen khong con transaction nao de
     * rollback — phai go bang mot transaction RIENG. Khong go thi hoa don ket PROCESSING vinh
     * vien: OverdueJob chi quet status='UNPAID' nen no cung se khong bao gio thanh OVERDUE.
     *
     * <p>Chi go khi hoa don CON o PROCESSING: mot IPN den xen giua co the da chot PAID roi, ghi
     * de len do la xoa mat mot lan thu tien. Trang thai tra ve tinh LAI theo due_date
     * (Invoice#statusAfterProcessing) chu khong nho trang thai cu.
     *
     * <p>Va chi go khi KHONG CON don MoMo nao CON HAN. "Hoa don con PROCESSING" mot minh KHONG du:
     * 409 o nhip 3 thuong den tu chinh viec mot luong khac da dat cho lai, va luc do PROCESSING la
     * cua don MOI cua luong do — mot don da co payUrl con song. Go no di la de cu dan cam mot
     * payUrl hop le tren mot hoa don hien UNPAID/OVERDUE; tra vao do thi IPN roi vao nhanh
     * "payment khong con PENDING", tien ve ma khong chot duoc.
     *
     * <p>Nguoc lai, don PENDING CHUA co payUrl (nhip 2 hong — hang do CO Y duoc giu de con khop
     * IPN ve sau) khong chan gi: khong ai cam duoc cai gi de tra, nen hoa don van phai roi
     * PROCESSING, neu khong no ket vinh vien vi OverdueJob chi quet UNPAID.
     */
    @Transactional
    public void releaseInvoiceFromProcessing(UUID invoiceId) {
        if (payments.findPendingMoMo(invoiceId).filter(Payment::stillValid).isPresent()) return;
        // Doc CO KHOA (thu tu co dinh: payment truoc, hoa don sau). Khong khoa thi day la
        // doc-roi-ghi: mot IPN vua chot hoa don thanh PAID, ta doc ban cu thay PROCESSING roi ghi
        // de UNPAID/OVERDUE len — tien da nhan nam tren mot hoa don hien "chua thanh toan". Cung ho
        // voi cua so ma reserveOrder vua bit; vong quet cua OverdueJob goi thang vao day nen no chay
        // song song voi moi IPN dang ve.
        invoices.findByIdForUpdate(invoiceId).ifPresent(this::leaveProcessingAndNotify);
    }

    /** Cung viec do, tren mot Invoice DA nam trong transaction dang mo. Tach ra de cac nhanh ben
     *  trong PaymentService khong phai tu goi releaseInvoiceFromProcessing() — mot loi goi noi bo nhu vay
     *  khong di qua AOP proxy, dung o day nhung la cai bay cho nguoi doc sau. */
    private static boolean leaveProcessing(Invoice inv) {
        if (!"PROCESSING".equals(inv.getStatus())) return false;
        inv.setStatus(inv.statusAfterProcessing());
        return "OVERDUE".equals(inv.getStatus());
    }

    /** Roi PROCESSING sau han = mot loi vao OVERDUE ngoai OverdueJob: phat invoice.overdue nhu job. */
    private void leaveProcessingAndNotify(Invoice inv) {
        if (leaveProcessing(inv)) outbox.record(BillingEvent.overdue(inv));
    }

    @Transactional
    public void handleIpn(java.util.Map<String, String> body) {
        String orderId = body.get("orderId");
        Payment p = payments.findByOurOrderIdForUpdate(orderId).orElse(null);

        // Ghi MOI IPN vao billing.payment_ipn_log, ke ca mo coi va ke ca khi chu ky sai. Endpoint
        // nay tra 204 cho moi thu no khong xu ly duoc, nen mot IPN bi bo qua truoc day khong de
        // lai gi ca — trong khi phia MoMo tien CO THE da tru cua khach. Ghi TRUOC settle() vi
        // settle() nem khi chu ky khong hop le; nhat ky nam o giao dich RIENG (REQUIRES_NEW o
        // PaymentIpnLogWriter) nen no song sot qua lan rollback do.
        ipnLogWriter.write(orderId, toJson(body), p != null);

        if (p == null) {
            // IPN cho giao dich la. Van tra 204 cho MoMo (khong co gi de lam), nhung KHONG duoc im
            // lang: mot orderId ta khong biet co the la don ta da tao roi mat hang (transaction
            // rollback), tuc la tien that. Duong nay cong khai nen chi WARN — body chua qua chu ky
            // va ai cung goi duoc, khong duoc phep lam ngap kenh bao dong o muc ERROR. Dong nhat ky
            // matched=false ben tren moi la dau vet chinh; log nay chi de nguoi truc thay ngay.
            log.warn("IPN MoMo cho orderId khong co trong he thong, bo qua. orderId={}", orderId);
            return;
        }
        settle(p, momo.verifyIpn(body));
    }

    /** Body IPN o dang van ban de ghi vao raw_body (JSONB NOT NULL). */
    private String toJson(java.util.Map<String, String> body) {
        try {
            return json.writeValueAsString(body);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            // Ghi duoc "co mot IPN den" van hon mat han dau vet; noi dung that con o log nay.
            log.error("Khong serialize duoc body IPN de ghi nhat ky. body={}", body, e);
            return "{}";
        }
    }

    /**
     * Dung chung boi confirm (query) va handleIpn. Idempotent: chi chuyen PENDING mot lan.
     *
     * <p>Nguoi goi PHAI da doc {@code p} bang truy van CO KHOA
     * ({@link PaymentRepository#findByOurOrderIdForUpdate}). Khong co khoa, guard PENDING duoi day
     * chi la mot phep doc-roi-ghi: duoi READ COMMITTED, hai IPN cung orderId (MoMo CO retry) deu
     * doc thay PENDING, cung vuot qua guard va cung phat payment.received.
     */
    void settle(Payment p, PaymentGateway.MoMoResult r) {
        if (!"PENDING".equals(p.getStatus())) {
            recordPaymentOnSettledInvoice(p, r);
            return;
        }
        if (!r.verified()) throw new ApiException(HttpStatus.BAD_REQUEST, "chu ky MoMo khong hop le");
        p.setRawResponse(r.rawResponse());
        if (r.resultCode() == 0 && r.amount() != p.getAmount()) {
            // KHONG throw: throw se rollback ca transaction va mat luon update FAILED nay.
            // Ghi nhan FAILED de doi soat, KHONG chot hoa don.
            //
            // Voi resultCode == 0 thi day la mot duong TIEN THAT: MoMo bao da thu duoc, chi la
            // khong khop so ta cho. Truoc day nhanh nay khong ghi gi — tien ve ma khong con dau
            // vet nao, giong het nhung duong im lang da bit o recordPaymentOnSettledInvoice.
            log.error("DOI SOAT TAY: MoMo bao TIEN DA VE nhung SO TIEN LECH — KHONG chot hoa don. "
                            + "orderId={} paymentId={} invoiceId={} soTienKyVong={} soTienMoMoBao={} "
                            + "resultCode={} transId={}",
                    p.getOurOrderId(), p.getId(), p.getInvoiceId(), p.getAmount(), r.amount(),
                    r.resultCode(), r.transId());
            markFailed(p);
            return;
        }
        if (r.resultCode() == 0) {
            p.setStatus("SUCCEEDED");
            p.setProviderTxnId(r.transId());
            p.setPaidAt(Instant.now());
            // Khoa hang hoa don, SAU khi da khoa payment — thu tu co dinh tren moi duong ghi tien.
            // settleInvoiceIfFullyPaid cong tong roi doi trang thai: khong khoa thi hai payment cua cung
            // mot hoa don chot song song deu thay "chua PAID" va deu phat payment.received.
            Invoice inv = invoices.findByIdForUpdate(p.getInvoiceId()).orElseThrow();
            settleInvoiceIfFullyPaid(inv, p);
        } else if (FINAL_FAILURE_RESULT_CODES.contains(r.resultCode())) {
            if (r.amount() != p.getAmount()) {
                // Amount ở kết quả thất bại có thể không được gửi/không mang số tiền giao dịch;
                // ghi cảnh báo để đối soát nhưng resultCode final mới là điều kiện đóng đơn.
                log.warn("MoMo xác nhận đơn thất bại cuối cùng, amount không khớp. "
                                + "orderId={} expectedAmount={} reportedAmount={} resultCode={}",
                        p.getOurOrderId(), p.getAmount(), r.amount(), r.resultCode());
            }
            markFailed(p);
        } else {
            // Không suy diễn mã mới/lỗi hệ thống thành thất bại. Nếu MoMo chưa xác nhận trạng
            // thái cuối cùng thì giữ đơn; đóng nhầm có thể khiến khoản tiền về sau không đối soát.
            String reason = NON_FINAL_RESULT_CODES.contains(r.resultCode())
                    ? "MoMo trả resultCode chưa cuối cùng"
                    : "MoMo trả resultCode chưa nhận diện";
            log.warn("{}; giữ payment PENDING. orderId={} resultCode={}",
                    reason, p.getOurOrderId(), r.resultCode());
        }
    }

    /** Don da chet han. Hoa don PHAI roi PROCESSING cung luc: day la loi ra pho bien nhat cua
     *  trang thai do (cu dan bam huy o man hinh MoMo -> IPN resultCode != 0), va truoc day khong
     *  ai go — hoa don ket PROCESSING vinh vien, OverdueJob chi quet UNPAID nen no cung khong bao
     *  gio thanh OVERDUE. */
    private void markFailed(Payment p) {
        p.setStatus("FAILED");
        invoices.findByIdForUpdate(p.getInvoiceId()).ifPresent(this::leaveProcessingAndNotify);
    }

    /**
     * Mot ket qua MoMo den tren payment KHONG con PENDING. Hai truong hop rat khac nhau:
     *
     * <ul>
     *   <li>don DA SUCCEEDED va ket qua cung bao thanh cong: MoMo giao IPN at-least-once nen
     *       ban sao thu hai la chuyen binh thuong — khong duoc bao dong, keo bao dong gia.</li>
     *   <li>don da FAILED (het han, bi vo hieu khi thu tien mat, hoac bi buoc nhuong cho) ma
     *       MoMo bao TIEN DA VE: day la tien nam ngoai he thong. Truoc day settle() `return`
     *       trang o day — MoMo nhan 204, khong log, khong dau vet nao de doi soat.</li>
     * </ul>
     *
     * <p>KHONG tu dong chot SUCCEEDED tu day: khong biet don nay con hop le khong (co the hoa
     * don da duoc thu tien mat roi), chot tu dong la co the ghi nhan thu hai lan. Viec cua nhanh
     * nay la khong de mat dau vet; quyet dinh la cua nguoi doi soat. Rieng voi IPN thi con mot dau
     * vet nua doc lap voi log: {@code handleIpn} da ghi body vao bang billing.payment_ipn_log.
     */
    private void recordPaymentOnSettledInvoice(Payment p, PaymentGateway.MoMoResult r) {
        if (r.resultCode() != 0) return;                            // khong phai tien ve
        if ("SUCCEEDED".equals(p.getStatus())) {
            log.debug("Ket qua MoMo lap lai tren don da SUCCEEDED, bo qua. orderId={}", p.getOurOrderId());
            return;
        }
        if (!r.verified()) {
            // /payments/momo/ipn la duong PUBLIC (MoMo goi server-to-server, khong co JWT). Mot
            // body khong qua duoc chu ky KHONG phai bang chung tien ve, va neu no cung keo duoc
            // muc ERROR thi bat ky ai biet mot orderId cu deu lam ngap kenh bao dong doi soat.
            log.warn("Ket qua MoMo KHONG qua duoc chu ky tren payment khong con PENDING, bo qua. "
                    + "orderId={} status={}", p.getOurOrderId(), p.getStatus());
            return;
        }
        log.error("DOI SOAT TAY: MoMo bao TIEN DA VE (resultCode=0, amount={}, transId={}) nhung "
                        + "payment khong con PENDING. orderId={} paymentId={} status={} invoiceId={}",
                r.amount(), r.transId(),
                p.getOurOrderId(), p.getId(), p.getStatus(), p.getInvoiceId());
    }

    static PaymentResponse toResponse(Payment p) {
        return new PaymentResponse(p.getId(), p.getAmount(), p.getMethod(), p.getStatus(),
                p.getProviderTxnId(), p.getPaidAt());
    }
}
