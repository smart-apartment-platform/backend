package vn.edu.srp.billing.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import vn.edu.srp.billing.exception.ApiException;
import vn.edu.srp.billing.entity.Invoice;
import vn.edu.srp.billing.controller.InvoiceController;
import vn.edu.srp.billing.repository.InvoiceRepository;
import vn.edu.srp.billing.entity.Payment;
import vn.edu.srp.billing.repository.PaymentRepository;

/**
 * Bao cao thu phi (P0-5): tong hop theo ky, cong no theo can ho, chi tiet hoa don trong
 * khoang ky [from, to] (bao gom hai dau). Hoa don CANCELLED khong vao tong/cong no.
 * "Da thu" = tong giao dich SUCCEEDED (co the thu tay mot phan), cung cach /invoices/summary.
 */
@Service
public class RevenueReportService {

    public record KyTongHop(String ky, long soHoaDon, long tongPhatHanh, long daThu, long conNo, long soQuaHan) { }

    public record CongNoCanHo(String canHo, long soHoaDonChuaThu, long tongNo,
                              String maQuaHanLauNhat, LocalDate hanQuaHanLauNhat) { }

    public record ChiTiet(String ma, String canHo, String ky, LocalDate han, long tong,
                          String trangThai, LocalDate ngayThanhToan) { }

    public record BaoCao(String from, String to, List<KyTongHop> tongHop,
                         List<CongNoCanHo> congNo, List<ChiTiet> chiTiet) { }

    private static final Pattern KY = Pattern.compile("\\d{4}-\\d{2}");
    private static final Set<String> CHUA_THU = Set.of("UNPAID", "OVERDUE", "PROCESSING");

    private final InvoiceRepository invoices;
    private final PaymentRepository payments;
    private final Clock clock;

    @Autowired
    RevenueReportService(InvoiceRepository invoices, PaymentRepository payments) {
        this(invoices, payments, Clock.system(DueSoonJob.ZONE));
    }

    RevenueReportService(InvoiceRepository invoices, PaymentRepository payments, Clock clock) {
        this.invoices = invoices; this.payments = payments; this.clock = clock;
    }

    @Transactional(readOnly = true)
    public BaoCao baoCao(String roles, String fromParam, String toParam) {
        if (!InvoiceController.isAdmin(roles)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "khong du quyen xem bao cao thu phi");
        }
        LocalDate homNay = LocalDate.now(clock);
        YearMonth to = toParam == null || toParam.isBlank() ? YearMonth.from(homNay) : ky(toParam, "to");
        YearMonth from = fromParam == null || fromParam.isBlank() ? to.minusMonths(11) : ky(fromParam, "from");
        if (from.isAfter(to)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "from phai nho hon hoac bang to");
        }

        List<Invoice> ds = invoices.findByPeriodBetweenOrderByPeriodAscCodeAsc(from.toString(), to.toString());
        Map<UUID, Long> daThu = new HashMap<>();
        Map<UUID, Instant> lanThuCuoi = new HashMap<>();
        if (!ds.isEmpty()) {
            for (Payment p : payments.findByInvoiceIdInAndStatus(ds.stream().map(Invoice::getId).toList(), "SUCCEEDED")) {
                daThu.merge(p.getInvoiceId(), p.getAmount(), Long::sum);
                Instant t = p.getPaidAt() != null ? p.getPaidAt() : p.getCreatedAt();
                lanThuCuoi.merge(p.getInvoiceId(), t, (a, b) -> a.isAfter(b) ? a : b);
            }
        }

        // Tong hop: du moi ky trong khoang, ky khong co hoa don van co dong 0.
        Map<String, long[]> theoKy = new LinkedHashMap<>(); // soHD, phatHanh, daThu, conNo, quaHan
        for (YearMonth k = from; !k.isAfter(to); k = k.plusMonths(1)) theoKy.put(k.toString(), new long[5]);
        Map<String, List<Invoice>> noTheoCan = new LinkedHashMap<>();
        Map<UUID, Long> conNo = new HashMap<>();
        List<ChiTiet> chiTiet = new ArrayList<>();

        for (Invoice i : ds) {
            Instant thuCuoi = lanThuCuoi.get(i.getId());
            chiTiet.add(new ChiTiet(i.getCode(), i.getApartmentCode(), i.getPeriod(), i.getDueDate(),
                    i.getTotalAmount(), i.getStatus(),
                    "PAID".equals(i.getStatus()) && thuCuoi != null ? LocalDate.ofInstant(thuCuoi, clock.getZone()) : null));
            if ("CANCELLED".equals(i.getStatus())) continue;

            long thu = daThu.getOrDefault(i.getId(), 0L);
            long no = "PAID".equals(i.getStatus()) ? 0 : Math.max(0, i.getTotalAmount() - thu);
            long[] k = theoKy.get(i.getPeriod());
            if (k != null) {
                k[0]++; k[1] += i.getTotalAmount(); k[2] += thu; k[3] += no;
                if (quaHan(i, homNay)) k[4]++;
            }
            if (CHUA_THU.contains(i.getStatus()) && no > 0) {
                conNo.put(i.getId(), no);
                noTheoCan.computeIfAbsent(i.getApartmentCode(), c -> new ArrayList<>()).add(i);
            }
        }

        List<KyTongHop> tongHop = theoKy.entrySet().stream()
                .map(e -> new KyTongHop(e.getKey(), e.getValue()[0], e.getValue()[1], e.getValue()[2],
                        e.getValue()[3], e.getValue()[4]))
                .toList();

        List<CongNoCanHo> congNo = noTheoCan.entrySet().stream()
                .map(e -> {
                    Invoice lauNhat = e.getValue().stream().filter(i -> quaHan(i, homNay))
                            .min(Comparator.comparing(Invoice::getDueDate)).orElse(null);
                    return new CongNoCanHo(e.getKey(), e.getValue().size(),
                            e.getValue().stream().mapToLong(i -> conNo.get(i.getId())).sum(),
                            lauNhat == null ? null : lauNhat.getCode(),
                            lauNhat == null ? null : lauNhat.getDueDate());
                })
                .sorted(Comparator.comparingLong(CongNoCanHo::tongNo).reversed().thenComparing(CongNoCanHo::canHo))
                .toList();

        return new BaoCao(from.toString(), to.toString(), tongHop, congNo, chiTiet);
    }

    /** OVERDUE, hoac chua thu ma han da qua (OverdueJob chua kip chay). */
    private static boolean quaHan(Invoice i, LocalDate homNay) {
        return "OVERDUE".equals(i.getStatus())
                || (CHUA_THU.contains(i.getStatus()) && i.getDueDate().isBefore(homNay));
    }

    private static YearMonth ky(String s, String ten) {
        if (!KY.matcher(s).matches()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ten + " phai co dang YYYY-MM");
        }
        try {
            return YearMonth.parse(s);
        } catch (DateTimeParseException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ten + " phai co dang YYYY-MM");
        }
    }
}
