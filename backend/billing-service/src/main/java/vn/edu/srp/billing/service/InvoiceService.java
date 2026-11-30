package vn.edu.srp.billing.service;

import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.billing.dto.*;
import vn.edu.srp.common.outbox.OutboxRecorder;
import vn.edu.srp.common.web.Paging;
import vn.edu.srp.common.web.PageResponse;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;
import vn.edu.srp.billing.entity.ApartmentRead;
import vn.edu.srp.billing.repository.ApartmentReadRepository;
import vn.edu.srp.billing.exception.ApiException;
import vn.edu.srp.billing.event.BillingEvent;
import vn.edu.srp.billing.entity.FeeType;
import vn.edu.srp.billing.repository.FeeTypeRepository;
import vn.edu.srp.billing.entity.Invoice;
import vn.edu.srp.billing.entity.InvoiceItem;
import vn.edu.srp.billing.repository.InvoiceRepository;
import vn.edu.srp.billing.entity.Payment;
import vn.edu.srp.billing.repository.PaymentRepository;

@Service
public class InvoiceService {

    private static final Set<String> INVOICE_VIEWER_ROLES = Set.of("ADMIN", "MANAGER");
    private static final Set<String> INVOICE_STATUSES = Set.of("PAID", "UNPAID", "PROCESSING", "OVERDUE", "CANCELLED");
    private static final java.util.regex.Pattern KY = java.util.regex.Pattern.compile("\\d{4}-(0[1-9]|1[0-2])");
    private static final Set<String> METER_FEE_TYPES = Set.of("ELECTRIC", "WATER");
    // Gioi han tren de soLuong x donGia luon nam trong long; vuot -> 400 thay vi tran so (500).
    static final long DON_GIA_TOI_DA = 10_000_000L;
    static final BigDecimal CHI_SO_TOI_DA = new BigDecimal("99999999");

    private final InvoiceRepository invoices;
    private final PaymentRepository payments;
    private final ApartmentReadRepository apartments;
    private final FeeTypeRepository feeTypes;
    private final OutboxRecorder outbox;
    private final ResidentService residentService;

    public InvoiceService(InvoiceRepository invoices, PaymentRepository payments,
                   ApartmentReadRepository apartments, FeeTypeRepository feeTypes,
                   OutboxRecorder outbox, ResidentService residentService) {
        this.invoices = invoices; this.payments = payments;
        this.apartments = apartments; this.feeTypes = feeTypes; this.outbox = outbox;
        this.residentService = residentService;
    }

    /** {@code apartmentCode}/{@code period} null hoac rong = khong loc theo truong do. */
    @Transactional(readOnly = true)
    public PageResponse<InvoiceResponse> list(String roles, List<String> statuses, String apartmentCode, String period,
                                              Integer page, Integer size) {
        if (parseRoles(roles).stream().noneMatch(INVOICE_VIEWER_ROLES::contains)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "khong du quyen xem hoa don");
        }
        var pageable = Paging.read(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));
        List<String> wanted = statuses == null ? List.of() : statuses.stream()
                .map(String::trim).filter(v -> !v.isEmpty()).map(v -> v.toUpperCase(java.util.Locale.ROOT)).distinct().toList();
        if (!wanted.stream().allMatch(INVOICE_STATUSES::contains)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "trang thai hoa don khong hop le");
        }
        String can = apartmentCode == null ? "" : apartmentCode.trim().toUpperCase(java.util.Locale.ROOT);
        String ky = period == null ? "" : period.trim();
        var invoicePage = !can.isEmpty() || !ky.isEmpty()
                ? invoices.timTheoCanKy(wanted.isEmpty() ? INVOICE_STATUSES : wanted, can, ky, pageable)
                : wanted.isEmpty() ? invoices.findAllBy(pageable) : invoices.findByStatusIn(wanted, pageable);
        return PageResponse.from(invoicePage, this::toResponse);
    }

    @Transactional(readOnly = true)
    public InvoiceResponse get(String roles, UUID id) {
        if (parseRoles(roles).stream().noneMatch(INVOICE_VIEWER_ROLES::contains)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "khong du quyen xem hoa don");
        }
        return toResponse(findOrThrow(id));
    }

    /**
     * Bao cao thu phi cho ADMIN/MANAGER. Khong tinh tu trang hoa don PAID mot minh,
     * vi he thong cho phep thu thanh nhieu payment va chi chot PAID khi tong payment
     * SUCCEEDED du tong hoa don.
     */
    @Transactional(readOnly = true)
    public RevenueSummaryResponse revenueSummary(String roles, String period) {
        if (parseRoles(roles).stream().noneMatch(INVOICE_VIEWER_ROLES::contains)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "khong du quyen xem bao cao thu phi");
        }

        String ky = period == null || period.isBlank() ? null : period.trim();
        if (ky != null && !KY.matcher(ky).matches()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "ky phai co dang YYYY-MM");
        }
        java.util.function.ToLongFunction<String> dem = st -> ky == null
                ? invoices.countByStatus(st) : invoices.countByPeriodAndStatus(ky, st);
        long totalInvoices = ky == null ? invoices.count() : invoices.countByPeriod(ky);
        long billedAmount = ky == null ? invoices.sumGiaTriHoaDonChuaHuy() : invoices.sumGiaTriHoaDonChuaHuyTheoKy(ky);
        long collectedAmount = ky == null ? payments.sumGiaoDichDaThuTrenHoaDonChuaHuy() : payments.sumGiaoDichDaThuTheoKy(ky);
        return new RevenueSummaryResponse(
                totalInvoices,
                dem.applyAsLong("PAID"),
                dem.applyAsLong("UNPAID"),
                dem.applyAsLong("PROCESSING"),
                dem.applyAsLong("OVERDUE"),
                dem.applyAsLong("CANCELLED"),
                billedAmount,
                collectedAmount,
                Math.max(0, billedAmount - collectedAmount));
    }

    @Transactional
    public InvoiceResponse create(CreateInvoiceRequest req) {
        validatePeriod(req.period());
        if (apartments.findById(req.apartmentCode()).isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "can ho khong ton tai: " + req.apartmentCode());
        }
        if (invoices.existsByApartmentCodeAndPeriod(req.apartmentCode(), req.period())) {
            throw new ApiException(HttpStatus.CONFLICT, "can ho da co hoa don ky " + req.period());
        }
        Invoice inv = new Invoice(generateCode(), req.apartmentCode(), req.period(), "UNPAID",
                LocalDate.now(), req.dueDate(), 0, blankToNull(req.note()));
        loadItems(inv, req.items());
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
        // toan thu tien mat song song (recordManual -> settleInvoiceIfFullyPaid -> PAID +
        // payment.received) thi lenh huy doc thay UNPAID, quyet dinh huy, roi UPDATE cua no xep
        // hang sau va DAP CANCELLED len hoa don vua PAID: tien da nhan, su kien da phat, hoa don
        // hien "da huy". Doc co khoa buoc ta doi den luot roi doc lai ban MOI NHAT — luc do
        // guard PAID/CANCELLED ben duoi moi that su la mot guard.
        //
        // Thu tu van la payment TRUOC, hoa don SAU.
        Payment pendingMomoOrder = "CANCELLED".equals(req.status())
                ? payments.findPendingMoMoForUpdate(id).orElse(null)
                : null;
        Payment pendingBankTransfer = "CANCELLED".equals(req.status())
                || req.items() != null || req.dueDate() != null
                ? payments.findPendingBankTransferForUpdate(id).orElse(null)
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
            outbox.record(BillingEvent.invoiceCancelled(inv));
            // Huy hoa don ma de lai don MoMo dang cho la de nguyen mot cua thu tien: payUrl da
            // phat ra TRUOC luc huy con song o MoMo, cu dan dang mo tab bam tra thi tien VAN ve va
            // IPN se chot no. Vo hieu ngay trong cung transaction voi viec dat CANCELLED — dung
            // cach PaymentService.recordManual da lam khi thu tien mat. (Hang da doc CO KHOA o dau
            // phuong thuc, truoc hoa don.)
            if (pendingMomoOrder != null) pendingMomoOrder.setStatus("FAILED");
            Payment currentTransfer = payments.findPendingBankTransfer(id).orElse(null);
            if (currentTransfer != null) currentTransfer.setStatus("FAILED");
            else if (pendingBankTransfer != null) pendingBankTransfer.setStatus("FAILED");
        }
        if (req.items() != null || req.dueDate() != null) {
            boolean hasPendingTransfer = pendingBankTransfer != null
                    || payments.findPendingBankTransfer(id).isPresent();
            if (hasPendingTransfer) {
                throw new ApiException(HttpStatus.CONFLICT,
                        "không sửa được hóa đơn đang chờ xác nhận chuyển khoản");
            }
        }
        if (!"UNPAID".equals(inv.getStatus()) && (req.items() != null || req.dueDate() != null)) {
            throw new ApiException(HttpStatus.CONFLICT, "chi sua duoc hoa don con UNPAID");
        }
        if (req.dueDate() != null && !req.dueDate().equals(inv.getDueDate())) {
            inv.setDueDate(req.dueDate());
            // Han moi thi DueSoonJob phai nhac lai theo han moi.
            inv.setDueSoonNotifiedAt(null);
        }
        if (req.note() != null) inv.setNote(blankToNull(req.note()));
        if (req.items() != null) {
            loadItems(inv, req.items());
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
    public MyInvoicesResponse myInvoices(String userId, String period, String status,
                                             Integer page, Integer size) {
        String apartmentCode = residentService.myApartment(userId);
        var pageable = Paging.read(page, size, Sort.by(Sort.Direction.DESC, "period"));

        var invoicePage = (period != null && status != null)
                ? invoices.findByApartmentCodeAndPeriodAndStatus(apartmentCode, period, status, pageable)
                : period != null ? invoices.findByApartmentCodeAndPeriod(apartmentCode, period, pageable)
                : status != null ? invoices.findByApartmentCodeAndStatus(apartmentCode, status, pageable)
                : invoices.findByApartmentCode(apartmentCode, pageable);

        return new MyInvoicesResponse(apartmentCode, invoices.sumDue(apartmentCode),
                PageResponse.from(invoicePage, this::toResponse));
    }

    /** 404 (khong phai 403) khi hoa don thuoc can khac — khong tiet lo no ton tai. */
    @Transactional(readOnly = true)
    public InvoiceResponse myInvoiceDetail(String userId, UUID id) {
        String apartmentCode = residentService.myApartment(userId);
        Invoice inv = findOrThrow(id);
        if (!apartmentCode.equals(inv.getApartmentCode())) {
            throw new ApiException(HttpStatus.NOT_FOUND, "khong tim thay hoa don");
        }
        return toResponse(inv);
    }

    /**
     * Tao hoa don hang loat cho mot danh sach can.
     *
     * <p>Danh sach ma can do GIAO DIEN gui xuong (xem javadoc {@link GenerateRequest} ve ly do).
     * De trong thi lay moi can dang o, giu dung hanh vi cu cua endpoint.
     *
     * <p>Ba truong hop bi bo qua deu duoc DEM RIENG chu khong gop lam mot, de nguoi dung
     * biet vi sao 20 can chon ma chi ra 12 hoa don.
     */
    @Transactional
    public GenerateResponse generate(GenerateRequest req) {
        validatePeriod(req.period());
        List<ApartmentRead> apartmentList = (req.apartmentCodes() == null || req.apartmentCodes().isEmpty())
                ? apartments.findByStatus("OCCUPIED")
                : null;

        int created = 0, alreadyInvoiced = 0, noFee = 0, notFound = 0;
        List<String> codes = apartmentList != null
                ? apartmentList.stream().map(ApartmentRead::getCode).toList()
                : req.apartmentCodes().stream().distinct().toList();

        for (String code : codes) {
            ApartmentRead a = apartments.findById(code).orElse(null);
            if (a == null) { notFound++; continue; }
            if (a.getMonthlyFee() <= 0) { noFee++; continue; }
            if (invoices.existsByApartmentCodeAndPeriod(code, req.period())) { alreadyInvoiced++; continue; }

            Invoice inv = new Invoice(generateCode(), code, req.period(), "UNPAID",
                    LocalDate.now(), req.dueDate(), a.getMonthlyFee(), null);
            inv.replaceItems(List.of(new InvoiceItem("Phi quan ly", a.getMonthlyFee(), (short) 0, "MANAGEMENT")));
            invoices.save(inv);
            outbox.record(BillingEvent.invoiceIssued(inv));
            created++;
        }
        return new GenerateResponse(created, alreadyInvoiced + noFee + notFound,
                alreadyInvoiced, noFee, notFound);
    }

    private static void validatePeriod(String period) {
        if (period == null || !KY.matcher(period.trim()).matches()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "ky phai co dang YYYY-MM");
        }
    }

    // --- dung chung ---

    Invoice findOrThrow(UUID id) {
        return invoices.findById(id).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay hoa don"));
    }

    /** Thay danh sach dong va dat lai tong = tong cac dong DA tinh (khong phai amount client gui). */
    private void loadItems(Invoice inv, List<ItemRequest> items) {
        List<InvoiceItem> ns = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
            ItemRequest it = items.get(i);
            if (!feeTypes.existsByCodeAndActiveTrue(it.feeTypeCode())) {
                throw new ApiException(HttpStatus.BAD_REQUEST,
                        "loai phi khong hop le hoac da vo hieu hoa: " + it.feeTypeCode());
            }
            boolean coChiSo = METER_FEE_TYPES.contains(it.feeTypeCode())
                    && (it.chiSoCu() != null || it.chiSoMoi() != null);
            ns.add(coChiSo ? meterItem(it, (short) i)
                    : new InvoiceItem(it.name(), it.amount(), (short) i, it.feeTypeCode()));
        }
        inv.replaceItems(ns);
        long total = 0;
        try {
            for (InvoiceItem it : ns) total = Math.addExact(total, it.getAmount());
        } catch (ArithmeticException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "tong tien hoa don vuot gioi han");
        }
        inv.setTotalAmount(total);
    }

    /** Dong dien/nuoc: soLuong = moi - cu, amount = round(soLuong x donGia), donGia snapshot. */
    private InvoiceItem meterItem(ItemRequest it, short sortOrder) {
        if (it.chiSoCu() == null || it.chiSoMoi() == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "can nhap ca chi so cu va chi so moi");
        }
        if (it.chiSoCu().compareTo(CHI_SO_TOI_DA) > 0 || it.chiSoMoi().compareTo(CHI_SO_TOI_DA) > 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "chi so toi da " + CHI_SO_TOI_DA.toPlainString());
        }
        if (it.chiSoMoi().compareTo(it.chiSoCu()) < 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "chi so moi phai lon hon hoac bang chi so cu");
        }
        FeeType fee = feeTypes.findById(it.feeTypeCode()).orElseThrow(() -> new ApiException(
                HttpStatus.BAD_REQUEST, "loai phi khong hop le hoac da vo hieu hoa: " + it.feeTypeCode()));
        long donGia = it.donGia() != null ? it.donGia() : fee.getUnitPrice();
        if (donGia <= 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "chua co don gia cho " + it.feeTypeCode() + ", nhap don gia");
        }
        if (donGia > DON_GIA_TOI_DA) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "don gia toi da " + DON_GIA_TOI_DA + " dong");
        }
        BigDecimal soLuong = it.chiSoMoi().subtract(it.chiSoCu());
        long amount = soLuong.multiply(BigDecimal.valueOf(donGia)).setScale(0, RoundingMode.HALF_UP).longValueExact();
        return new InvoiceItem(it.name(), amount, sortOrder, it.feeTypeCode(), fee.getUnit(),
                it.chiSoCu(), it.chiSoMoi(), soLuong, donGia);
    }

    String generateCode() {
        return String.format("INV-%d-%04d", LocalDate.now().getYear(), invoices.count() + 1);
    }

    InvoiceResponse toResponse(Invoice i) {
        var items = i.getItems().stream()
                .map(it -> new InvoiceItemResponse(it.getId(), it.getName(), it.getAmount(),
                        it.getFeeTypeCode(), it.getUnit(), it.getChiSoCu(), it.getChiSoMoi(),
                        it.getSoLuong(), it.getDonGia())).toList();
        var pays = payments.findByInvoiceId(i.getId()).stream()
                .map(p -> new PaymentResponse(p.getId(), p.getAmount(), p.getMethod(), p.getStatus(),
                        p.getProviderTxnId(), p.getPaidAt())).toList();
        return new InvoiceResponse(i.getId(), i.getCode(), i.getApartmentCode(), i.getPeriod(),
                i.getStatus(), i.getIssueDate(), i.getDueDate(), i.getTotalAmount(), i.getNote(), items, pays);
    }

    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    private static List<String> parseRoles(String header) {
        if (header == null || header.isBlank()) return List.of();
        return Arrays.stream(header.split(",")).map(String::trim).filter(v -> !v.isEmpty()).toList();
    }
}
