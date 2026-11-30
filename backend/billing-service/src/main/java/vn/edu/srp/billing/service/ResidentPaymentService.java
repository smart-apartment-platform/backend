package vn.edu.srp.billing.service;

import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.billing.dto.TransactionResponse;
import vn.edu.srp.billing.dto.PayResponse;
import vn.edu.srp.billing.dto.PaymentResponse;
import vn.edu.srp.common.web.Paging;
import vn.edu.srp.common.web.PageResponse;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import vn.edu.srp.billing.exception.ApiException;
import vn.edu.srp.billing.entity.Invoice;
import vn.edu.srp.billing.controller.InvoiceController;
import vn.edu.srp.billing.repository.InvoiceRepository;
import vn.edu.srp.billing.entity.Payment;
import vn.edu.srp.billing.repository.PaymentRepository;

/**
 * Duong thanh toan phia cu dan: tra hoa don CUA CHINH MINH, xem lich su giao dich CUA CHINH
 * CAN HO MINH, va xac nhan ket qua khi MoMo da ve /billing/return.
 *
 * <p>Lop nay la mot BEAN RIENG, khong phai vai phuong thuc them vao {@link PaymentService}, va
 * do la mot rang buoc ky thuat chu khong phai so thich:
 *
 * <ul>
 *   <li>{@code payMyInvoice} phai goi {@link MoMoCheckoutService#startMoMo}, ma
 *       MoMoCheckoutService da phu thuoc PaymentService. Dat no trong PaymentService la tao vong
 *       phu thuoc constructor PaymentService -> MoMoCheckoutService -> PaymentService, Spring
 *       khong dung duoc context.</li>
 *   <li>Ke ca khong co vong, goi {@code confirm(...)} hay {@code recordManual(...)} tu ben trong
 *       PaymentService la SELF-INVOCATION: khong di qua AOP proxy nen {@code @Transactional} cua
 *       chung im lang bien mat. Day dung la cai bay ma Task 6 da tach MoMoCheckoutService de
 *       tranh; giai phap o day theo cung mau hinh do.</li>
 * </ul>
 *
 * <p>KHONG duoc dat {@code @Transactional} len {@link #payMyInvoice}: startMoMo CO Y chia ba
 * nhip transaction rieng de loi goi HTTP ra MoMo nam NGOAI transaction (xem javadoc
 * MoMoCheckoutService). Mot transaction bao quanh o day se nuot ca ba nhip vao lam mot va lam
 * sai lai dung cai loi "MoMo da tao don ma ban ghi Payment bi rollback" da duoc sua.
 */
@Service
public class ResidentPaymentService {

    /** Han duoi/tren khi client khong loc — de truy van luon co hai moc, khoi phai sinh JPQL dong. */
    private static final Instant EARLIEST_INSTANT = Instant.EPOCH;
    private static final Instant LATEST_INSTANT = Instant.parse("9999-12-31T00:00:00Z");

    /**
     * Bien cua {@code from}/{@code to}. {@code DateTimeFormatter.ISO_DATE} nhan ca NAM MO RONG,
     * nen {@code ?to=%2B999999999-12-31} la mot URL hop le — va o do {@code to.plusDays(1)} nem
     * DateTimeException, con {@code atStartOfDay(...).toInstant()} tran voi nam cuc lon: endpoint
     * tra 500 cho mot loi cua THAM SO. Bien lay dung theo SOM_NHAT/MUON_NHAT: ngoai khoang nay
     * vua khong co giao dich nao, vua khong bieu dien duoc.
     */
    private static final LocalDate EARLIEST_DATE = LocalDate.of(1970, 1, 1);
    private static final LocalDate LATEST_DATE = LocalDate.of(9999, 12, 31);

    private final ResidentService residentService;
    private final IdempotencyService idem;
    private final MoMoCheckoutService checkout;
    private final PaymentRepository payments;
    private final InvoiceRepository invoices;

    ResidentPaymentService(ResidentService residentService, IdempotencyService idem, MoMoCheckoutService checkout,
                        PaymentRepository payments, InvoiceRepository invoices) {
        this.residentService = residentService; this.idem = idem; this.checkout = checkout;
        this.payments = payments; this.invoices = invoices;
    }

    /**
     * Cay 3.2 — cu dan tra hoa don CUA CHINH MINH. Idempotency-Key bat buoc.
     *
     * <p>Kiem quyen so huu TRUOC khi cham vao idempotency: hoa don cua can khac khong duoc phep
     * chiem mot khoa nao ca, neu khong client do duoc su ton tai cua hoa don qua viec khoa bi
     * dung (lan hai cung khoa se ra 409 thay vi 404).
     */
    public PayResponse payMyInvoice(String userId, UUID invoiceId, String idemKey) {
        String apartmentCode = residentService.myApartment(userId);
        Invoice inv = invoices.findById(invoiceId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay hoa don"));
        if (!apartmentCode.equals(inv.getApartmentCode())) {
            // Trung khit voi thong diep 404 that ben tren: khong xac nhan hoa don do co ton tai.
            throw new ApiException(HttpStatus.NOT_FOUND, "khong tim thay hoa don");
        }
        return idem.run(idemKey, "POST /invoices/toi/" + invoiceId + "/pay/momo",
                invoiceId.toString(), HttpStatus.OK, PayResponse.class,
                () -> checkout.startMoMo(invoiceId));
    }

    /** Cay 3.3 — lich su giao dich cua can ho minh, loc theo khoang ngay va phan trang. */
    @Transactional(readOnly = true)
    public PageResponse<TransactionResponse> myPaymentHistory(String userId, LocalDate from, LocalDate to,
                                                Integer page, Integer size) {
        validateDateBounds(from, "from");
        validateDateBounds(to, "to");
        String apartmentCode = residentService.myApartment(userId);
        Instant fromInstant = from == null ? EARLIEST_INSTANT : startOfDay(from);
        // Moc tren MO: "den ngay 30/9" phai gom ca cac giao dich TRONG ngay 30/9, nen bien la dau
        // ngay 1/10. Dung `<= dauNgay(to)` se cat mat gan het mot ngay du lieu.
        Instant toInstant = to == null ? LATEST_INSTANT : startOfDay(to.plusDays(1));

        var paymentPage = payments.apartmentHistory(apartmentCode, fromInstant, toInstant,
                Paging.read(page, size, Sort.unsorted()));   // thu tu da co trong truy van
        Map<UUID, String> invoiceCodes = invoiceCodesByInvoiceId(paymentPage.getContent());
        return PageResponse.from(paymentPage, p -> toTransactionResponse(p, invoiceCodes.get(p.getInvoiceId())));
    }

    /** Chi tiet mot giao dich cua can ho minh; giao dich cua can khac ra 404 y het khong ton tai. */
    @Transactional(readOnly = true)
    public TransactionResponse myTransactionDetail(String userId, UUID paymentId) {
        String apartmentCode = residentService.myApartment(userId);
        Payment p = payments.findByIdAndApartmentCode(paymentId, apartmentCode)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay giao dich"));
        return toTransactionResponse(p, invoiceCodesByInvoiceId(List.of(p)).get(p.getInvoiceId()));
    }

    /**
     * Loi 4 — xac nhan ket qua thanh toan. ADMIN/MANAGER xac nhan moi giao dich; RESIDENT chi
     * xac nhan giao dich thuoc can ho minh.
     *
     * <p>Truoc day endpoint nay bat {@code requireAdminAccess(roles)} (chi ADMIN/MANAGER), nen cu dan tra
     * tien xong, MoMo da ve /billing/return, trang do goi confirm va nhan 403: luong thanh toan
     * cua cu dan dut ngay o buoc cuoi, tien da tru ma man hinh khong bao gio bao thanh cong.
     *
     * <p>Phep kiem quyen nam TRONG day chu khong o controller: noi quyen tren endpoint roi loc tay
     * o cho goi la dung cai bay ma javadoc {@link ResidentService} canh bao — quen mot lan la cu dan
     * chot duoc giao dich cua nguoi khac.
     */
    public PaymentResponse confirmForResident(String roles, String userId, String orderId) {
        if (!InvoiceController.isAdmin(roles)) {
            String apartmentCode = residentService.myApartment(userId);
            String ownerApartmentCode = payments.apartmentCodeByOrderId(orderId)
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay giao dich"));
            if (!apartmentCode.equals(ownerApartmentCode)) {
                // Cung thong diep voi 404 cua confirm() ben duoi: khong do duoc su ton tai cua don.
                throw new ApiException(HttpStatus.NOT_FOUND, "khong tim thay giao dich");
            }
        }
        // Qua MoMoCheckoutService chu khong goi thang PaymentService: viec hoi MoMo phai nam
        // NGOAI transaction (xem javadoc MoMoCheckoutService#xacNhan), va lop dieu phoi do la cho
        // duy nhat trong billing giu duoc ranh gioi ay.
        return checkout.confirm(orderId);
    }

    /** Ma hoa don cho ca trang trong MOT truy van, thay vi mot truy van moi dong (N+1). */
    private Map<UUID, String> invoiceCodesByInvoiceId(List<Payment> paymentList) {
        List<UUID> ids = paymentList.stream().map(Payment::getInvoiceId).distinct().toList();
        if (ids.isEmpty()) return Map.of();
        return invoices.findAllById(ids).stream()
                .collect(Collectors.toMap(Invoice::getId, Invoice::getCode, (a, b) -> a));
    }

    private static TransactionResponse toTransactionResponse(Payment p, String invoiceCode) {
        return new TransactionResponse(p.getId(), p.getInvoiceId(), invoiceCode, p.getAmount(),
                p.getMethod(), p.getStatus(), p.getOurOrderId(), p.getProviderTxnId(),
                p.getPaidAt(), p.getCreatedAt());
    }

    private static void validateDateBounds(LocalDate date, String fieldName) {
        if (date != null && (date.isBefore(EARLIEST_DATE) || date.isAfter(LATEST_DATE))) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    fieldName + " phai trong khoang " + EARLIEST_DATE + " den " + LATEST_DATE);
        }
    }

    /** Ngay lich (client gui yyyy-MM-dd) doi ra moc thoi gian theo mui gio may chu, giong LocalDate.now(). */
    static Instant startOfDay(LocalDate date) {
        return date.atStartOfDay(ZoneId.systemDefault()).toInstant();
    }
}
