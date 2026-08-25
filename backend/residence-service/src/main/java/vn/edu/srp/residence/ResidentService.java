package vn.edu.srp.residence;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.common.outbox.OutboxRecorder;
import vn.edu.srp.residence.dto.CreateResidentRequest;
import vn.edu.srp.residence.dto.ResidentResponse;
import vn.edu.srp.residence.dto.UpdateResidentRequest;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Nghiep vu cu dan (muc 4.1).
 *
 * <p>Phan quyen da chan o gateway: doc can ADMIN/MANAGER/RESIDENT, ghi chi ADMIN/MANAGER.
 * Dich vu nay khong kiem tra lai vai tro — dung nguyen tac xac thuc mot lan tai bien.
 *
 * <p>CHUA CO loc theo pham vi ban ghi: cu dan dang doc duoc danh sach cua MOI nguoi chu
 * khong chi cua chinh minh (muc 9.2 yeu cau, gateway khong lam duoc vi khong biet ban ghi
 * thuoc ve ai). Lam duoc khi tai khoan dang nhap co lien ket toi ban ghi cu dan.
 */
@Service
public class ResidentService {

    private static final Set<String> GIOI_TINH_HOP_LE = Set.of("MALE", "FEMALE");
    private static final Set<String> TRANG_THAI_HOP_LE = Set.of("ACTIVE", "MOVED_OUT");

    private final ResidentRepository residents;
    private final OutboxRecorder outbox;

    ResidentService(ResidentRepository residents, OutboxRecorder outbox) {
        this.residents = residents;
        this.outbox = outbox;
    }

    @Transactional(readOnly = true)
    public List<ResidentResponse> list() {
        return residents.findAllByOrderByCreatedAtDesc().stream().map(ResidentService::toResponse).toList();
    }

    @Transactional
    public ResidentResponse create(CreateResidentRequest req) {
        kiemTraGioiTinh(req.gender());
        kiemTraTrangThai(req.status());
        if (residents.existsByIdCard(req.idCard())) {
            throw new ApiException(HttpStatus.CONFLICT, "CCCD nay da co trong danh ba");
        }
        Resident r = residents.save(new Resident(
                req.fullName(), req.block(), req.apartmentCode(),
                rongThanhNull(req.phone()), rongThanhNull(req.email()), req.idCard(),
                req.gender(), req.status(), req.joinDate(), rongThanhNull(req.avatarUrl())));

        // Cung transaction voi INSERT o tren — day chinh la diem cot loi cua Outbox Pattern
        // (muc 5.5): du lieu va su kien commit chung mot lan, khong the co cai nay ma thieu cai kia.
        outbox.record(ResidentEvent.daTao(r));
        return toResponse(r);
    }

    @Transactional
    public ResidentResponse update(UUID id, UpdateResidentRequest req) {
        Resident r = residents.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay cu dan"));

        if (req.fullName() != null) r.setFullName(req.fullName());
        if (req.block() != null) r.setBlock(req.block());
        if (req.apartmentCode() != null) r.setApartmentCode(req.apartmentCode());
        if (req.phone() != null) r.setPhone(rongThanhNull(req.phone()));
        if (req.email() != null) r.setEmail(rongThanhNull(req.email()));
        if (req.joinDate() != null) r.setJoinDate(req.joinDate());
        if (req.avatarUrl() != null) r.setAvatarUrl(rongThanhNull(req.avatarUrl()));
        if (req.gender() != null) {
            kiemTraGioiTinh(req.gender());
            r.setGender(req.gender());
        }

        boolean vuaChuyenDi = false;
        if (req.status() != null) {
            kiemTraTrangThai(req.status());
            vuaChuyenDi = "MOVED_OUT".equals(req.status()) && !"MOVED_OUT".equals(r.getStatus());
            r.setStatus(req.status());
        }

        // Chuyen di la su kien rieng, khong gop vao "updated": access-service can biet de
        // thu hoi quyen ra vao, con billing-service can biet de chot hoa don cuoi.
        outbox.record(vuaChuyenDi ? ResidentEvent.daChuyenDi(r) : ResidentEvent.daCapNhat(r));
        return toResponse(r);
    }

    @Transactional
    public void delete(UUID id) {
        Resident r = residents.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay cu dan"));
        outbox.record(ResidentEvent.daChuyenDi(r));
        residents.delete(r);
    }

    private static void kiemTraGioiTinh(String v) {
        if (!GIOI_TINH_HOP_LE.contains(v)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "gioi tinh khong hop le: " + v);
        }
    }

    private static void kiemTraTrangThai(String v) {
        if (!TRANG_THAI_HOP_LE.contains(v)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "trang thai khong hop le: " + v);
        }
    }

    /** Chuoi rong luu thanh null de cot nullable khong chua "" lan lon voi "chua co". */
    private static String rongThanhNull(String v) {
        return v == null || v.isBlank() ? null : v;
    }

    private static ResidentResponse toResponse(Resident r) {
        return new ResidentResponse(r.getId(), r.getFullName(), r.getBlock(), r.getApartmentCode(),
                r.getPhone(), r.getEmail(), r.getIdCard(), r.getGender(), r.getStatus(),
                r.getJoinDate(), r.getAvatarUrl());
    }
}
