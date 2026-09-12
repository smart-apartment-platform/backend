package vn.edu.srp.billing;

import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.billing.dto.*;
import vn.edu.srp.common.outbox.OutboxRecorder;
import vn.edu.srp.common.web.PhanTrang;
import vn.edu.srp.common.web.Trang;

import java.time.LocalDate;
import java.util.*;

@Service
public class InvoiceService {

    private static final Set<String> DUOC_XEM = Set.of("ADMIN", "MANAGER");

    private final InvoiceRepository invoices;
    private final PaymentRepository payments;
    private final ApartmentReadRepository apartments;
    private final FeeTypeRepository feeTypes;
    private final OutboxRecorder outbox;
    private final CuDanService cuDan;

    InvoiceService(InvoiceRepository invoices, PaymentRepository payments,
                   ApartmentReadRepository apartments, FeeTypeRepository feeTypes,
                   OutboxRecorder outbox, CuDanService cuDan) {
        this.invoices = invoices; this.payments = payments;
        this.apartments = apartments; this.feeTypes = feeTypes; this.outbox = outbox;
        this.cuDan = cuDan;
    }

    @Transactional(readOnly = true)
    public Trang<InvoiceResponse> list(String roles, Integer page, Integer size) {
        if (docVaiTro(roles).stream().noneMatch(DUOC_XEM::contains)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "khong du quyen xem hoa don");
        }
        var trang = invoices.findAllBy(PhanTrang.doc(page, size, Sort.by(Sort.Direction.DESC, "createdAt")));
        return Trang.tu(trang, this::toResponse);
    }

    @Transactional(readOnly = true)
    public InvoiceResponse get(String roles, UUID id) {
        if (docVaiTro(roles).stream().noneMatch(DUOC_XEM::contains)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "khong du quyen xem hoa don");
        }
        return toResponse(timHoacBaoLoi(id));
    }

    /**
     * Bao cao thu phi cho ADMIN/MANAGER. Khong tinh tu trang hoa don PAID mot minh,
     * vi he thong cho phep thu thanh nhieu payment va chi chot PAID khi tong payment
     * SUCCEEDED du tong hoa don.
     */
    @Transactional(readOnly = true)
    public RevenueSummaryResponse revenueSummary(String roles) {
        if (docVaiTro(roles).stream().noneMatch(DUOC_XEM::contains)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "khong du quyen xem bao cao thu phi");
        }

        long totalInvoices = invoices.count();
        long billedAmount = invoices.sumGiaTriHoaDonChuaHuy();
        long collectedAmount = payments.sumGiaoDichDaThuTrenHoaDonChuaHuy();
        return new RevenueSummaryResponse(
                totalInvoices,
                invoices.countByStatus("PAID"),
                invoices.countByStatus("UNPAID"),
                invoices.countByStatus("PROCESSING"),
                invoices.countByStatus("OVERDUE"),
                invoices.countByStatus("CANCELLED"),
                billedAmount,
                collectedAmount,
                Math.max(0, billedAmount - collectedAmount));
    }

    @Transactional
    public InvoiceResponse create(CreateInvoiceRequest req) {
        if (apartments.findById(req.apartmentCode()).isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "can ho khong ton tai: " + req.apartmentCode());
        }
        if (invoices.existsByApartmentCodeAndPeriod(req.apartmentCode(), req.period())) {
            throw new ApiException(HttpStatus.CONFLICT, "can ho da co hoa don ky " + req.period());
        }
        long tong = req.items().stream().mapToLong(ItemRequest::amount).sum();
        Invoice inv = new Invoice(sinhMa(), req.apartmentCode(), req.period(), "UNPAID",
                LocalDate.now(), req.dueDate(), tong, rongThanhNull(req.note()));
        napItems(inv, req.items());
        inv = invoices.save(inv);
        outbox.record(BillingEvent.invoiceIssued(inv));
        return toResponse(inv);
    }

    @Transactional
    public InvoiceResponse update(UUID id, UpdateInvoiceRequest req) {
        // THU TU KHOA CO DINH tren moi duong cham toi payment: payment TRUOC, hoa don SAU (xem
        // PaymentRepository#findByOurOrderIdForUpdate va spec §5b). Truoc day nhanh huy cham hang
        // hoa don truoc (va khoa no o lenh UPDATE) roi moi doi khoa payment — nguoc chieu voi settle va
        // recordManual, tuc la deadlock khi quan tri bam huy dung luc IPN cua chinh hoa don do dang
        // ve. Postgres abort mot ben: hoac mot IPN bi huy, hoac lenh huy hoa don tra 500.
        //
        // Doc CO KHOA cung la thu buoc Postgres doi chieu LAI dieu kien WHERE sau khi lay duoc
        // khoa: mot IPN vua chot don do thanh SUCCEEDED thi no khong con khop 'PENDING' nua, nen ta
        // khong ghi de FAILED len mot khoan tien da thu — giong het recordManual.
        //
        // Hang HOA DON cung phai doc CO KHOA, va vi cung ly do. Khi hoa don khong co don MoMo dang
        // cho thi phep doc ben tren khong tra ve gi — tuc la lenh huy khong giu MOT khoa nao — va
        // ca quyet dinh "hoa don con UNPAID nen huy duoc" nam tren mot anh chup co the da cu. Ke
        // toan thu tien mat song song (recordManual -> chotHoaDonNeuDuTien -> PAID +
        // payment.received) thi lenh huy doc thay UNPAID, quyet dinh huy, roi UPDATE cua no xep
        // hang sau va DAP CANCELLED len hoa don vua PAID: tien da nhan, su kien da phat, hoa don
        // hien "da huy". Doc co khoa buoc ta doi den luot roi doc lai ban MOI NHAT — luc do
        // guard PAID/CANCELLED ben duoi moi that su la mot guard.
        //
        // Thu tu van la payment TRUOC, hoa don SAU.
        Payment donMoMoDangCho = "CANCELLED".equals(req.status())
                ? payments.findPendingMoMoForUpdate(id).orElse(null)
                : null;
        Invoice inv = invoices.findByIdForUpdate(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay hoa don"));
        if (req.status() != null) {
            if (!"CANCELLED".equals(req.status())) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "chi cho phep chuyen trang thai CANCELLED");
            }
            if ("PAID".equals(inv.getStatus()) || "CANCELLED".equals(inv.getStatus())) {
                throw new ApiException(HttpStatus.CONFLICT, "khong huy duoc hoa don da PAID/CANCELLED");
            }
            inv.setStatus("CANCELLED");
            // Huy hoa don ma de lai don MoMo dang cho la de nguyen mot cua thu tien: payUrl da
            // phat ra TRUOC luc huy con song o MoMo, cu dan dang mo tab bam tra thi tien VAN ve va
            // IPN se chot no. Vo hieu ngay trong cung transaction voi viec dat CANCELLED — dung
            // cach PaymentService.recordManual da lam khi thu tien mat. (Hang da doc CO KHOA o dau
            // phuong thuc, truoc hoa don.)
            if (donMoMoDangCho != null) donMoMoDangCho.setStatus("FAILED");
        }
        if (!"UNPAID".equals(inv.getStatus()) && (req.items() != null || req.dueDate() != null)) {
            throw new ApiException(HttpStatus.CONFLICT, "chi sua duoc hoa don con UNPAID");
        }
        if (req.dueDate() != null) inv.setDueDate(req.dueDate());
        if (req.note() != null) inv.setNote(rongThanhNull(req.note()));
        if (req.items() != null) {
            napItems(inv, req.items());
            inv.setTotalAmount(req.items().stream().mapToLong(ItemRequest::amount).sum());
        }
        return toResponse(inv);
    }

    /**
     * Khoan phi cua can ho dang dang nhap.
     *
     * <p>KHONG noi quyen tren list() cho RESIDENT: chi can mot lan quen goi ham loc la
     * cu dan xem duoc hoa don ca toa nha. Duong rieng thi viec loc nam trong chinh duong di.
     */
    @Transactional(readOnly = true)
    public HoaDonCuaToiResponse hoaDonCuaToi(String userId, String period, String status,
                                             Integer page, Integer size) {
        String maCanHo = cuDan.canHoCuaToi(userId);
        var pageable = PhanTrang.doc(page, size, Sort.by(Sort.Direction.DESC, "period"));

        var trang = (period != null && status != null)
                ? invoices.findByApartmentCodeAndPeriodAndStatus(maCanHo, period, status, pageable)
                : period != null ? invoices.findByApartmentCodeAndPeriod(maCanHo, period, pageable)
                : status != null ? invoices.findByApartmentCodeAndStatus(maCanHo, status, pageable)
                : invoices.findByApartmentCode(maCanHo, pageable);

        return new HoaDonCuaToiResponse(maCanHo, invoices.sumConNo(maCanHo),
                Trang.tu(trang, this::toResponse));
    }

    /** 404 (khong phai 403) khi hoa don thuoc can khac — khong tiet lo no ton tai. */
    @Transactional(readOnly = true)
    public InvoiceResponse hoaDonCuaToiChiTiet(String userId, UUID id) {
        String maCanHo = cuDan.canHoCuaToi(userId);
        Invoice inv = timHoacBaoLoi(id);
        if (!maCanHo.equals(inv.getApartmentCode())) {
            throw new ApiException(HttpStatus.NOT_FOUND, "khong tim thay hoa don");
        }
        return toResponse(inv);
    }

    @Transactional
    public GenerateResponse generate(String period) {
        int daTao = 0, boQua = 0;
        for (ApartmentRead a : apartments.findByStatus("OCCUPIED")) {
            if (invoices.existsByApartmentCodeAndPeriod(a.getCode(), period)) { boQua++; continue; }
            Invoice inv = new Invoice(sinhMa(), a.getCode(), period, "UNPAID",
                    LocalDate.now(), LocalDate.now().plusDays(15), a.getMonthlyFee(), null);
            inv.replaceItems(List.of(new InvoiceItem("Phi quan ly", a.getMonthlyFee(), (short) 0, "MANAGEMENT")));
            invoices.save(inv);
            outbox.record(BillingEvent.invoiceIssued(inv));
            daTao++;
        }
        return new GenerateResponse(daTao, boQua);
    }

    // --- dung chung ---

    Invoice timHoacBaoLoi(UUID id) {
        return invoices.findById(id).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay hoa don"));
    }

    private void napItems(Invoice inv, List<ItemRequest> items) {
        List<InvoiceItem> ns = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
            ItemRequest it = items.get(i);
            if (!feeTypes.existsByCodeAndActiveTrue(it.feeTypeCode())) {
                throw new ApiException(HttpStatus.BAD_REQUEST,
                        "loai phi khong hop le hoac da vo hieu hoa: " + it.feeTypeCode());
            }
            ns.add(new InvoiceItem(it.name(), it.amount(), (short) i, it.feeTypeCode()));
        }
        inv.replaceItems(ns);
    }

    private String sinhMa() {
        return String.format("INV-%d-%04d", LocalDate.now().getYear(), invoices.count() + 1);
    }

    InvoiceResponse toResponse(Invoice i) {
        var items = i.getItems().stream()
                .map(it -> new InvoiceItemResponse(it.getId(), it.getName(), it.getAmount(),
                        it.getFeeTypeCode())).toList();
        var pays = payments.findByInvoiceIdAndStatus(i.getId(), "SUCCEEDED").stream()
                .map(p -> new PaymentResponse(p.getId(), p.getAmount(), p.getMethod(), p.getStatus(),
                        p.getProviderTxnId(), p.getPaidAt())).toList();
        return new InvoiceResponse(i.getId(), i.getCode(), i.getApartmentCode(), i.getPeriod(),
                i.getStatus(), i.getIssueDate(), i.getDueDate(), i.getTotalAmount(), i.getNote(), items, pays);
    }

    private static String rongThanhNull(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    private static List<String> docVaiTro(String header) {
        if (header == null || header.isBlank()) return List.of();
        return Arrays.stream(header.split(",")).map(String::trim).filter(v -> !v.isEmpty()).toList();
    }
}
