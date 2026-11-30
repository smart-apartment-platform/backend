package vn.edu.srp.residence.service;

import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import vn.edu.srp.residence.dto.CreateApartmentRequest;
import vn.edu.srp.residence.dto.UpdateApartmentRequest;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import vn.edu.srp.residence.entity.Apartment;
import vn.edu.srp.residence.repository.ApartmentRepository;
import vn.edu.srp.residence.exception.ApiException;
import vn.edu.srp.residence.util.ExcelSupport;
import vn.edu.srp.residence.dto.ImportResult;

/**
 * P1 #5: xuat/nhap Excel danh muc can ho. Khoa = Mã căn hộ: co thi cap nhat, chua co thi tao —
 * deu qua ApartmentService de phat su kien outbox nhu sua tay. Tat ca hoac khong: co loi o bat ky
 * dong nao (kiem truoc hoac luc ghi) hoac dryRun thi rollback ca transaction.
 */
@Service
public class ApartmentExcelService {

    static final String MA = "Mã căn hộ", TOA = "Tòa", TANG = "Tầng", DIEN_TICH = "Diện tích (m2)",
            PHONG_NGU = "Phòng ngủ", PHONG_TAM = "Phòng tắm", TRANG_THAI = "Trạng thái (Đang ở/Trống/Bảo trì)",
            PHI = "Phí quản lý/tháng";
    static final String[] COT = {MA, TOA, TANG, DIEN_TICH, PHONG_NGU, PHONG_TAM, TRANG_THAI, PHI};
    private static final int[] RONG = {14, 8, 8, 16, 12, 12, 32, 20};
    private static final java.util.regex.Pattern MA_HOP_LE = java.util.regex.Pattern.compile("^[A-Z]\\d?-\\d{3,4}$");

    private final ApartmentRepository apartments;
    private final ApartmentService service;

    ApartmentExcelService(ApartmentRepository apartments, ApartmentService service) {
        this.apartments = apartments;
        this.service = service;
    }

    @Transactional(readOnly = true)
    public byte[] export(String roles) {
        ExcelSupport.requireManager(roles);
        List<Object[]> rows = apartments.findAll(Sort.by("code")).stream()
                .map(a -> new Object[]{a.getCode(), a.getBlock(), (int) a.getFloor(), a.getAreaSqm(), (int) a.getBedrooms(),
                        (int) a.getBathrooms(), nhanTrangThai(a.getStatus()), a.getMonthlyFee()})
                .toList();
        return ExcelSupport.write("Căn hộ", COT, RONG, Set.of(0), Set.of(7), rows);
    }

    public byte[] template(String roles) {
        ExcelSupport.requireManager(roles);
        return ExcelSupport.write("Căn hộ", COT, RONG, Set.of(0), Set.of(7), List.of());
    }

    private record Plan(int row, Apartment existing, String code, String block, Short floor, BigDecimal area,
                        Short bedrooms, Short bathrooms, String status, Long fee) { }

    @Transactional
    public ImportResult importFile(String roles, MultipartFile file, boolean dryRun) {
        ExcelSupport.requireManager(roles);
        ExcelSupport.Table t = ExcelSupport.read(file, COT, Set.of(MA));
        int total = t.lines().size();
        if (!t.headerErrors().isEmpty()) return ExcelSupport.result(total, 0, 0, t.headerErrors(), dryRun);

        Map<String, Apartment> byCode = apartments.findAll().stream()
                .collect(Collectors.toMap(Apartment::getCode, Function.identity()));
        Map<String, Integer> seen = new HashMap<>();
        List<ImportResult.RowError> errors = new ArrayList<>();
        List<Plan> plans = new ArrayList<>();

        for (ExcelSupport.Line l : t.lines()) {
            String code = l.text(MA);
            if (code == null) {
                l.error(MA, "Không được để trống");
            } else {
                code = code.toUpperCase(Locale.ROOT);
                if (!MA_HOP_LE.matcher(code).matches()) {
                    l.error(MA, "Mã căn hộ phải có dạng A1-101 hoặc A-101");
                } else if (seen.containsKey(code)) {
                    l.error(MA, "Trùng mã căn hộ với dòng " + seen.get(code));
                } else {
                    seen.put(code, l.row);
                }
            }
            Apartment existing = code == null ? null : byCode.get(code);
            boolean tao = existing == null;

            String block = l.text(TOA);
            if (block == null && tao && code != null && code.contains("-")) block = code.substring(0, code.indexOf('-'));
            if (block != null && block.length() > 10) l.error(TOA, "Tối đa 10 ký tự");

            Short floor = shortIn(l, TANG, 1, "Tầng phải là số nguyên dương", tao);
            BigDecimal area = l.number(DIEN_TICH);
            if (area == null) {
                if (tao && l.errors.stream().noneMatch(e -> DIEN_TICH.equals(e.column()))) l.error(DIEN_TICH, "Không được để trống");
            } else if (area.signum() <= 0 || area.compareTo(new BigDecimal("99999")) > 0) {
                l.error(DIEN_TICH, "Diện tích phải lớn hơn 0 (m2)");
                area = null;
            }
            Short bedrooms = shortIn(l, PHONG_NGU, 0, "Phòng ngủ phải là số nguyên không âm", tao);
            Short bathrooms = shortIn(l, PHONG_TAM, 1, "Phòng tắm phải là số nguyên từ 1 trở lên", tao);

            String status = null;
            String nhan = l.text(TRANG_THAI);
            if (nhan != null) {
                status = maTrangThai(nhan);
                if (status == null) l.error(TRANG_THAI, "Trạng thái phải là Đang ở, Trống hoặc Bảo trì");
            }
            Long fee = l.whole(PHI);
            if (fee == null) {
                if (tao && l.errors.stream().noneMatch(e -> PHI.equals(e.column()))) l.error(PHI, "Không được để trống");
            } else if (fee < 0) {
                l.error(PHI, "Phí quản lý không được âm");
            }
            errors.addAll(l.errors);
            plans.add(new Plan(l.row, existing, code, block, floor, area, bedrooms, bathrooms, status, fee));
        }
        if (!errors.isEmpty()) return ExcelSupport.result(total, 0, 0, errors, dryRun);

        int created = 0, updated = 0;
        for (Plan p : plans) {
            try {
                if (p.existing() == null) {
                    service.create(new CreateApartmentRequest(p.code(), p.block(), p.floor(), p.area(), p.bedrooms(),
                            p.bathrooms(), p.status() == null ? "VACANT" : p.status(), p.fee(), null));
                    created++;
                } else {
                    service.update(p.existing().getId(), new UpdateApartmentRequest(p.block(), p.floor(), p.area(),
                            p.bedrooms(), p.bathrooms(), p.status(), p.fee(), null));
                    updated++;
                }
            } catch (ApiException e) {
                errors.add(new ImportResult.RowError(p.row(), null, e.getMessage()));
            } catch (RuntimeException e) {
                errors.add(new ImportResult.RowError(p.row(), null, "Không ghi được dòng này: " + e.getMessage()));
                break;   // loi CSDL lam hong transaction — dung, rollback ca file
            }
        }
        if (!errors.isEmpty() || dryRun) ExcelSupport.rollback();
        return ExcelSupport.result(total, created, updated, errors, dryRun);
    }

    private static Short shortIn(ExcelSupport.Line l, String col, int min, String msg, boolean required) {
        int before = l.errors.size();
        Long v = l.whole(col);
        if (v == null) {
            if (required && l.errors.size() == before) l.error(col, "Không được để trống");
            return null;
        }
        if (v < min || v > Short.MAX_VALUE) {
            l.error(col, msg);
            return null;
        }
        return v.shortValue();
    }

    static String nhanTrangThai(String status) {
        return switch (status) {
            case "OCCUPIED" -> "Đang ở";
            case "VACANT" -> "Trống";
            case "MAINTENANCE" -> "Bảo trì";
            default -> status;
        };
    }

    /** "Đang ở"/"Trống"/"Bảo trì" (khong phan biet hoa thuong) hoac ma goc. Đang ở/Trống chi la "khong bao tri" — trang thai that do ApartmentService tinh. */
    static String maTrangThai(String nhan) {
        return switch (ExcelSupport.key(nhan)) {
            case "đang ở", "occupied" -> "OCCUPIED";
            case "trống", "vacant" -> "VACANT";
            case "bảo trì", "maintenance" -> "MAINTENANCE";
            default -> null;
        };
    }
}
