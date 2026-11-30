package vn.edu.srp.residence.service;

import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import vn.edu.srp.residence.dto.CreateResidentRequest;
import vn.edu.srp.residence.dto.ResidentResponse;
import vn.edu.srp.residence.dto.UpdateResidentRequest;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import vn.edu.srp.residence.entity.Apartment;
import vn.edu.srp.residence.repository.ApartmentRepository;
import vn.edu.srp.residence.exception.ApiException;
import vn.edu.srp.residence.util.ExcelSupport;
import vn.edu.srp.residence.dto.ImportResult;
import vn.edu.srp.residence.entity.Resident;
import vn.edu.srp.residence.repository.ResidentRepository;

/**
 * P1 #5: xuat/nhap Excel danh ba cu dan. Khoa: Số CCCD (neu co), roi (Họ tên + Mã căn hộ).
 * Tao/cap nhat QUA ResidentService (outbox resident.*, dong bo trang thai can) nhu sua tay.
 * O trong khi cap nhat = giu nguyen. Tat ca hoac khong, dryRun = chay het roi rollback.
 */
@Service
public class ResidentExcelService {

    static final String HO_TEN = "Họ tên", MA_CAN = "Mã căn hộ", SDT = "Số điện thoại", EMAIL = "Email",
            CCCD = "Số CCCD", GIOI_TINH = "Giới tính (Nam/Nữ)", NGAY_SINH = "Ngày sinh (dd/MM/yyyy)",
            QUE_QUAN = "Quê quán", DIA_CHI = "Địa chỉ thường trú", NGAY_VAO = "Ngày vào ở";
    static final String[] COT = {HO_TEN, MA_CAN, SDT, EMAIL, CCCD, GIOI_TINH, NGAY_SINH, QUE_QUAN, DIA_CHI, NGAY_VAO};
    private static final int[] RONG = {26, 12, 14, 26, 16, 16, 20, 20, 36, 14};
    /** SDT, CCCD va cac cot ngay de dinh dang Text: Excel khong nuot so 0 dau / tu doi ngay. */
    private static final Set<Integer> COT_CHU = Set.of(1, 2, 4, 6, 9);
    private static final Pattern SDT_HOP_LE = Pattern.compile("^0\\d{9}$");
    private static final Pattern EMAIL_HOP_LE = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    private static final Pattern CCCD_HOP_LE = Pattern.compile("^\\d{9}$|^\\d{12}$");

    private final ResidentRepository residents;
    private final ApartmentRepository apartments;
    private final ResidentService service;

    ResidentExcelService(ResidentRepository residents, ApartmentRepository apartments, ResidentService service) {
        this.residents = residents;
        this.apartments = apartments;
        this.service = service;
    }

    @Transactional(readOnly = true)
    public byte[] export(String roles) {
        ExcelSupport.requireManager(roles);
        List<Object[]> rows = residents.findAll(Sort.by("apartmentCode", "fullName")).stream()
                .map(r -> new Object[]{r.getFullName(), r.getApartmentCode(), r.getPhone(), r.getEmail(), r.getIdCard(),
                        "FEMALE".equals(r.getGender()) ? "Nữ" : "Nam", r.getDateOfBirth(), r.getHometown(), r.getAddress(),
                        r.getJoinDate()})
                .toList();
        return ExcelSupport.write("Cư dân", COT, RONG, COT_CHU, Set.of(), rows);
    }

    public byte[] template(String roles) {
        ExcelSupport.requireManager(roles);
        return ExcelSupport.write("Cư dân", COT, RONG, COT_CHU, Set.of(), List.of());
    }

    private record Plan(int row, Resident existing, String name, String apartmentCode, String block, String phone,
                        String email, String idCard, String gender, LocalDate dob, String hometown, String address,
                        LocalDate joinDate) { }

    @Transactional
    public ImportResult importFile(String roles, MultipartFile file, boolean dryRun) {
        ExcelSupport.requireManager(roles);
        ExcelSupport.Table t = ExcelSupport.read(file, COT, Set.of(HO_TEN, MA_CAN));
        int total = t.lines().size();
        if (!t.headerErrors().isEmpty()) return ExcelSupport.result(total, 0, 0, t.headerErrors(), dryRun);

        Map<String, Apartment> canHo = apartments.findAll().stream()
                .collect(Collectors.toMap(Apartment::getCode, Function.identity()));
        Map<String, Integer> seen = new HashMap<>();
        List<ImportResult.RowError> errors = new ArrayList<>();
        List<Plan> plans = new ArrayList<>();

        for (ExcelSupport.Line l : t.lines()) {
            String name = l.text(HO_TEN);
            if (name == null) l.error(HO_TEN, "Không được để trống");
            else if (name.length() > 100) l.error(HO_TEN, "Tối đa 100 ký tự");

            String code = l.text(MA_CAN);
            Apartment apt = null;
            if (code == null) {
                l.error(MA_CAN, "Không được để trống");
            } else {
                code = code.toUpperCase(Locale.ROOT);
                apt = canHo.get(code);
                if (apt == null) l.error(MA_CAN, "Căn hộ " + code + " chưa có trong danh mục — thêm căn hộ trước");
            }

            String phone = l.text(SDT);
            if (phone != null) {
                phone = phone.replaceAll("[\\s.\\-]", "");
                if (phone.matches("^[1-9]\\d{8}$")) phone = "0" + phone;   // o so lam mat so 0 dau
                if (!SDT_HOP_LE.matcher(phone).matches()) l.error(SDT, "Số điện thoại phải gồm 10 chữ số và bắt đầu bằng 0");
            }
            String email = l.text(EMAIL);
            if (email != null && (email.length() > 150 || !EMAIL_HOP_LE.matcher(email).matches())) {
                l.error(EMAIL, "Email không hợp lệ");
            }
            String idCard = l.text(CCCD);
            if (idCard != null) {
                idCard = idCard.replaceAll("[\\s.]", "");
                if (idCard.matches("^\\d{11}$")) idCard = "0" + idCard;     // o so lam mat so 0 dau
                if (!CCCD_HOP_LE.matcher(idCard).matches()) {
                    l.error(CCCD, "Số CCCD phải có 12 chữ số (hoặc CMND 9 chữ số)");
                } else if (seen.containsKey("cccd:" + idCard)) {
                    l.error(CCCD, "Trùng Số CCCD với dòng " + seen.get("cccd:" + idCard));
                } else {
                    seen.put("cccd:" + idCard, l.row);
                }
            }
            String gender = null;
            String gt = l.text(GIOI_TINH);
            if (gt != null) {
                gender = switch (ExcelSupport.key(gt)) {
                    case "nam", "male" -> "MALE";
                    case "nữ", "nu", "female" -> "FEMALE";
                    default -> null;
                };
                if (gender == null) l.error(GIOI_TINH, "Giới tính phải là Nam hoặc Nữ");
            }
            LocalDate dob = l.date(NGAY_SINH);
            String hometown = l.text(QUE_QUAN);
            String address = l.text(DIA_CHI);
            LocalDate joinDate = l.date(NGAY_VAO);

            // Tim ho so hien co theo khoa
            Resident existing = null;
            if (l.errors.isEmpty()) {
                if (idCard != null) {
                    existing = residents.findByIdCard(idCard).orElse(null);
                } else {
                    String k = "ten:" + ExcelSupport.key(name) + "|" + code;
                    if (seen.containsKey(k)) {
                        l.error(HO_TEN, "Trùng Họ tên + Mã căn hộ với dòng " + seen.get(k) + " — điền Số CCCD để phân biệt");
                    } else {
                        seen.put(k, l.row);
                        List<Resident> found = residents.findAllByFullNameIgnoreCaseAndApartmentCode(name, code);
                        if (found.size() > 1) {
                            l.error(HO_TEN, "Căn " + code + " có nhiều cư dân trùng họ tên — điền Số CCCD để xác định");
                        } else if (found.size() == 1) {
                            existing = found.get(0);
                        }
                    }
                }
                if (existing == null && gender == null) l.error(GIOI_TINH, "Không được để trống khi thêm cư dân mới");
            }
            errors.addAll(l.errors);
            plans.add(new Plan(l.row, existing, name, code, apt == null ? null : apt.getBlock(), phone, email, idCard,
                    gender, dob, hometown, address, joinDate));
        }
        if (!errors.isEmpty()) return ExcelSupport.result(total, 0, 0, errors, dryRun);

        int created = 0, updated = 0;
        for (Plan p : plans) {
            try {
                ResidentResponse saved;
                if (p.existing() == null) {
                    LocalDate join = p.joinDate() != null ? p.joinDate() : LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));
                    saved = service.create(new CreateResidentRequest(p.name(), p.block(), p.apartmentCode(), p.phone(),
                            p.email(), p.idCard(), p.gender(), "ACTIVE", join, null));
                    created++;
                } else {
                    saved = service.update(p.existing().getId(), new UpdateResidentRequest(p.name(), p.block(),
                            p.apartmentCode(), p.phone(), p.email(), p.gender(), null, p.joinDate(), null));
                    updated++;
                }
                if (p.dob() != null || p.hometown() != null || p.address() != null) {
                    service.applyCccdProfile(saved.id(), p.dob(), p.hometown(), p.address());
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
}
