package vn.edu.srp.residence.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.residence.dto.UpdateResidentRequest;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import vn.edu.srp.residence.exception.ApiException;
import vn.edu.srp.residence.entity.Resident;
import vn.edu.srp.residence.entity.ResidentChangeRequest;
import vn.edu.srp.residence.dto.ResidentChangeRequestDto;
import vn.edu.srp.residence.repository.ResidentChangeRequestRepository;
import vn.edu.srp.residence.entity.ResidentNotification;
import vn.edu.srp.residence.repository.ResidentNotificationRepository;
import vn.edu.srp.residence.repository.ResidentRepository;

/**
 * P0-6: de nghi doi thong tin cu dan.
 *
 * <p>Duyet ap thay doi qua {@link ResidentService#update} (cung duong sua tay cua ban quan ly) de phat
 * resident.updated qua outbox. Bon truong UpdateResidentRequest khong co (dateOfBirth, address,
 * hometown, nationality) duoc gan len CUNG thuc the dang quan ly trong transaction truoc khi goi
 * update(), nen su kien va ban ghi phan anh du thay doi.
 */
@Service
public class ResidentChangeRequestService {
    private static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");
    static final Set<String> TRUONG_DUOC_DOI = Set.of(
            "fullName", "dateOfBirth", "gender", "phone", "email", "address", "hometown", "nationality");
    private static final Set<String> TRANG_THAI = Set.of("PENDING", "APPROVED", "REJECTED");
    private static final Pattern PHONE = Pattern.compile("^0\\d{9}$");
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    private static final String TYPE = "CHANGE_REQUEST";

    private final ResidentChangeRequestRepository changeRequests;
    private final ResidentRepository residents;
    private final ResidentService residentService;
    private final ResidentNotificationRepository notifications;

    ResidentChangeRequestService(ResidentChangeRequestRepository changeRequests, ResidentRepository residents,
                                 ResidentService residentService, ResidentNotificationRepository notifications) {
        this.changeRequests = changeRequests; this.residents = residents;
        this.residentService = residentService; this.notifications = notifications;
    }

    @Transactional(readOnly = true)
    public List<ResidentChangeRequestDto.ChangeRequest> mine(UUID userId) {
        return residents.findByUserId(userId)
                .map(r -> toDtos(changeRequests.findAllByResidentIdOrderByCreatedAtDesc(r.getId())))
                .orElse(List.of());
    }

    @Transactional
    public ResidentChangeRequestDto.ChangeRequest create(UUID userId, ResidentChangeRequestDto.Create req) {
        Resident resident = residents.findByUserId(userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Chua co ho so cu dan lien ket voi tai khoan nay"));
        if (req.changes() == null || req.changes().isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "chua co truong nao can doi");
        }
        Map<String, String> changes = new LinkedHashMap<>();
        Map<String, String> old = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : req.changes().entrySet()) {
            String key = e.getKey();
            if (!TRUONG_DUOC_DOI.contains(key)) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "truong khong duoc doi: " + key);
            }
            String value = chuanHoa(key, e.getValue());
            String current = giaTriHienTai(resident, key);
            if (Objects.equals(value, current)) continue;
            changes.put(key, value);
            old.put(key, current);
        }
        if (changes.isEmpty()) throw new ApiException(HttpStatus.BAD_REQUEST, "thong tin moi giong thong tin hien tai");
        if (changeRequests.existsByResidentIdAndStatus(resident.getId(), "PENDING")) {
            throw new ApiException(HttpStatus.CONFLICT, "da co mot de nghi dang cho duyet");
        }
        String reason = req.reason() == null || req.reason().isBlank() ? null : req.reason().trim();
        ResidentChangeRequest saved = changeRequests.save(new ResidentChangeRequest(resident.getId(), userId,
                resident.getApartmentCode(), changes, old, reason));
        return toDtos(List.of(saved)).get(0);
    }

    @Transactional
    public void cancel(UUID userId, UUID id) {
        ResidentChangeRequest r = changeRequests.findById(id).filter(c -> userId.equals(c.getUserId()))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay de nghi"));
        if (!"PENDING".equals(r.getStatus())) throw new ApiException(HttpStatus.CONFLICT, "de nghi da duoc xu ly");
        changeRequests.delete(r);
    }

    @Transactional(readOnly = true)
    public List<ResidentChangeRequestDto.ChangeRequest> adminList(String roles, String status) {
        kiemTraQuyen(roles);
        if (status == null || status.isBlank()) return toDtos(changeRequests.findAllByOrderByCreatedAtDesc());
        String st = status.trim().toUpperCase(Locale.ROOT);
        if (!TRANG_THAI.contains(st)) throw new ApiException(HttpStatus.BAD_REQUEST, "trang thai khong hop le");
        return toDtos(changeRequests.findAllByStatusOrderByCreatedAtDesc(st));
    }

    @Transactional
    public ResidentChangeRequestDto.ChangeRequest approve(UUID id, String note, UUID reviewerId, String roles) {
        kiemTraQuyen(roles);
        ResidentChangeRequest r = choDuyet(id);
        Resident resident = residents.findById(r.getResidentId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay cu dan"));
        Map<String, String> c = r.getChanges();
        boolean doiTenHoacNgaySinh = c.containsKey("fullName") || c.containsKey("dateOfBirth");
        boolean daXacThuc = "VERIFIED".equals(resident.getVerificationStatus());

        if (c.containsKey("dateOfBirth")) resident.setDateOfBirth(c.get("dateOfBirth") == null ? null : LocalDate.parse(c.get("dateOfBirth")));
        if (c.containsKey("address")) resident.setAddress(c.get("address"));
        if (c.containsKey("hometown")) resident.setHometown(c.get("hometown"));
        if (c.containsKey("nationality")) resident.setNationality(c.get("nationality"));
        // "" = xoa (ResidentService.update doi chuoi rong thanh null), null = khong doi.
        residentService.update(resident.getId(), new UpdateResidentRequest(
                c.get("fullName"), null, null, xoaDuoc(c, "phone"), xoaDuoc(c, "email"), c.get("gender"),
                null, null, null));

        String ghiChu = note == null || note.isBlank() ? null : note.trim();
        if (doiTenHoacNgaySinh && daXacThuc) {
            String canhBao = "Lưu ý: hồ sơ đã xác thực CCCD — họ tên/ngày sinh mới có thể không khớp CCCD đã xác thực.";
            ghiChu = ghiChu == null ? canhBao : ghiChu + "\n" + canhBao;
        }
        r.review("APPROVED", reviewerId, ghiChu);
        notifications.save(new ResidentNotification("PERSONAL", r.getUserId(), null,
                "Đề nghị cập nhật thông tin đã được duyệt",
                "Ban quản lý đã cập nhật hồ sơ của bạn theo đề nghị.", TYPE));
        return toDtos(List.of(r)).get(0);
    }

    @Transactional
    public ResidentChangeRequestDto.ChangeRequest reject(UUID id, String note, UUID reviewerId, String roles) {
        kiemTraQuyen(roles);
        ResidentChangeRequest r = choDuyet(id);
        r.review("REJECTED", reviewerId, note);
        notifications.save(new ResidentNotification("PERSONAL", r.getUserId(), null,
                "Đề nghị cập nhật thông tin bị từ chối", "Lý do: " + note, TYPE));
        return toDtos(List.of(r)).get(0);
    }

    private ResidentChangeRequest choDuyet(UUID id) {
        ResidentChangeRequest r = changeRequests.findByIdForUpdate(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay de nghi"));
        if (!"PENDING".equals(r.getStatus())) throw new ApiException(HttpStatus.CONFLICT, "de nghi da duoc xu ly");
        return r;
    }

    private static String xoaDuoc(Map<String, String> c, String key) {
        if (!c.containsKey(key)) return null;
        return c.get(key) == null ? "" : c.get(key);
    }

    /** Chuan hoa + kiem tra gia tri moi; null = xoa (chi cac truong khong bat buoc). */
    private static String chuanHoa(String key, String raw) {
        String v = raw == null || raw.isBlank() ? null : raw.trim();
        switch (key) {
            case "fullName" -> {
                if (v == null || v.length() > 100) throw bad("ho ten khong duoc de trong va toi da 100 ky tu");
            }
            case "dateOfBirth" -> {
                if (v == null) throw bad("ngay sinh khong duoc de trong");
                try {
                    if (LocalDate.parse(v).isAfter(LocalDate.now(VN))) throw bad("ngay sinh khong duoc o tuong lai");
                } catch (DateTimeParseException e) {
                    throw bad("ngay sinh phai dang YYYY-MM-DD");
                }
            }
            case "gender" -> {
                v = v == null ? null : v.toUpperCase(Locale.ROOT);
                if (!"MALE".equals(v) && !"FEMALE".equals(v)) throw bad("gioi tinh phai la MALE hoac FEMALE");
            }
            case "phone" -> {
                if (v != null && !PHONE.matcher(v).matches()) throw bad("so dien thoai phai gom 10 chu so va bat dau bang 0");
            }
            case "email" -> {
                if (v != null && (v.length() > 150 || !EMAIL.matcher(v).matches())) throw bad("email khong hop le");
            }
            case "nationality" -> {
                if (v != null && v.length() > 100) throw bad("quoc tich toi da 100 ky tu");
            }
            default -> {   // address, hometown
                if (v != null && v.length() > 500) throw bad(key + " toi da 500 ky tu");
            }
        }
        return v;
    }

    private static String giaTriHienTai(Resident r, String key) {
        return switch (key) {
            case "fullName" -> r.getFullName();
            case "dateOfBirth" -> r.getDateOfBirth() == null ? null : r.getDateOfBirth().toString();
            case "gender" -> r.getGender();
            case "phone" -> r.getPhone();
            case "email" -> r.getEmail();
            case "address" -> r.getAddress();
            case "hometown" -> r.getHometown();
            case "nationality" -> r.getNationality();
            default -> throw new IllegalArgumentException(key);
        };
    }

    private List<ResidentChangeRequestDto.ChangeRequest> toDtos(List<ResidentChangeRequest> list) {
        if (list.isEmpty()) return List.of();
        Map<UUID, Resident> byId = residents.findAllById(list.stream().map(ResidentChangeRequest::getResidentId).distinct().toList())
                .stream().collect(Collectors.toMap(Resident::getId, Function.identity()));
        return list.stream().map(c -> {
            Resident res = byId.get(c.getResidentId());
            return new ResidentChangeRequestDto.ChangeRequest(c.getId(), c.getResidentId(),
                    res == null ? null : res.getFullName(), c.getApartmentCode(), c.getChanges(), c.getOldValues(),
                    c.getReason(), c.getStatus(), c.getReviewNote(), c.getCreatedAt(), c.getReviewedAt());
        }).toList();
    }

    private static ApiException bad(String msg) { return new ApiException(HttpStatus.BAD_REQUEST, msg); }

    private static void kiemTraQuyen(String xRoles) {
        if (xRoles != null) {
            for (String r : xRoles.split(",")) {
                String v = r.trim().toUpperCase(Locale.ROOT);
                if (v.equals("ADMIN") || v.equals("MANAGER")) return;
            }
        }
        throw new ApiException(HttpStatus.FORBIDDEN, "khong du quyen duyet de nghi doi thong tin");
    }
}
