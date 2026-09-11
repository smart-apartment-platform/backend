package vn.edu.srp.residence;

import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.common.outbox.OutboxRecorder;
import vn.edu.srp.common.web.PhanTrang;
import vn.edu.srp.common.web.Trang;
import vn.edu.srp.residence.dto.CreateResidentRequest;
import vn.edu.srp.residence.dto.ResidentResponse;
import vn.edu.srp.residence.dto.UpdateResidentRequest;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Nghiep vu cu dan (muc 4.1).
 *
 * <p>Gateway chan theo DUONG DAN: doc can ADMIN/MANAGER/RESIDENT, ghi chi ADMIN/MANAGER.
 * Nhung muc 9.2 con doi mot tang thu hai: loc theo BAN GHI — "cu dan chi thay du lieu
 * cua chinh minh". Gateway khong lam duoc vi no khong biet ban ghi thuoc ve ai, nen tang
 * do nam o day.
 *
 * <p>Danh ba day du la cong cu quan ly, khong phai thu cu dan duoc xem: no chua CCCD,
 * so dien thoai va email cua TOAN BO toa nha. Vi vay {@link #list} doi ADMIN hoac MANAGER.
 */
@Service
public class ResidentService {

    private static final Set<String> GIOI_TINH_HOP_LE = Set.of("MALE", "FEMALE");
    private static final Set<String> TRANG_THAI_HOP_LE = Set.of("ACTIVE", "MOVED_OUT");

    private final ResidentRepository residents;
    private final ApartmentRepository apartments;
    private final OutboxRecorder outbox;
    private final ApartmentService apartmentService;

    ResidentService(ResidentRepository residents, ApartmentRepository apartments,
                    OutboxRecorder outbox, ApartmentService apartmentService) {
        this.residents = residents;
        this.apartments = apartments;
        this.outbox = outbox;
        this.apartmentService = apartmentService;
    }

    /**
     * Ma can ho phai co that trong danh muc.
     *
     * <p>Khong dat khoa ngoai o tang database (xem V3__apartment.sql) nhung van phai chan o
     * day: go nham mot ky tu la cu dan tro toi mot can khong ton tai, roi bien mat khoi moi
     * thong ke ma khong ai biet. Can ho la danh muc co dinh cua toa nha, cu dan den va di —
     * nen doi can ho co truoc la dung thu tu nghiep vu.
     */
    private void kiemTraMaCanHo(String maCanHo) {
        if (!apartments.existsByCode(maCanHo)) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "can ho " + maCanHo + " khong co trong danh muc — them can ho truoc");
        }
    }

    /** Vai tro duoc xem toan bo danh ba. Cu dan va bao ve khong nam trong so nay. */
    private static final Set<String> DUOC_XEM_DANH_BA = Set.of("ADMIN", "MANAGER");

    /**
     * @param vaiTro chuoi tu header {@code X-Roles} do gateway ghi. Gateway LUON xoa header
     *               nay neu client tu gui (JwtClaimsRelayFilter), nen tin duoc.
     */
    @Transactional(readOnly = true)
    public Trang<ResidentResponse> list(String vaiTro, Integer page, Integer size) {
        if (docVaiTro(vaiTro).stream().noneMatch(DUOC_XEM_DANH_BA::contains)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "khong du quyen xem danh ba cu dan");
        }
        return Trang.tu(
                residents.findAllBy(PhanTrang.doc(page, size, Sort.by(Sort.Direction.DESC, "createdAt"))),
                ResidentService::toResponse);
    }

    // TODO khi tai khoan dang nhap co lien ket toi ban ghi cu dan: mo
    // GET /residents/toi tra ve DUNG ban ghi cua nguoi dang dang nhap. Luc do cu dan xem
    // duoc ho so cua minh ma khong cham vao du lieu ca nhan cua nguoi khac.

    private static List<String> docVaiTro(String header) {
        if (header == null || header.isBlank()) {
            return List.of();
        }
        return Arrays.stream(header.split(",")).map(String::trim).filter(v -> !v.isEmpty()).toList();
    }

    @Transactional
    public ResidentResponse create(CreateResidentRequest req) {
        return taoTuTaiKhoan(req, null);
    }

    /**
     * Tao ho so cu dan tu su kien identity, gan luon userId de billing-service
     * tra duoc "can ho cua toi". userId null nghia la ho so do quan tri tao tay.
     */
    @Transactional
    public ResidentResponse taoTuTaiKhoan(CreateResidentRequest req, UUID userId) {
        kiemTraGioiTinh(req.gender());
        kiemTraTrangThai(req.status());
        kiemTraMaCanHo(req.apartmentCode());
        if (residents.existsByIdCard(req.idCard())) {
            throw new ApiException(HttpStatus.CONFLICT, "CCCD nay da co trong danh ba");
        }
        Resident r = new Resident(
                req.fullName(), req.block(), req.apartmentCode(),
                rongThanhNull(req.phone()), rongThanhNull(req.email()), req.idCard(),
                req.gender(), req.status(), req.joinDate(), rongThanhNull(req.avatarUrl()));
        r.setUserId(userId);
        r = residents.save(r);

        // Cung transaction voi INSERT o tren — diem cot loi cua Outbox Pattern (muc 5.5).
        outbox.record(ResidentEvent.daTao(r));

        // flush truoc khi dong bo: dongBoTrangThai dem cu dan bang mot cau COUNT, ban ghi
        // vua save phai xuong DB thi no moi dem duoc. Khong dua vao auto-flush cua Hibernate.
        residents.flush();
        apartmentService.dongBoTrangThai(r.getApartmentCode());
        return toResponse(r);
    }

    @Transactional
    public ResidentResponse update(UUID id, UpdateResidentRequest req) {
        Resident r = residents.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay cu dan"));

        String canCu = r.getApartmentCode();          // TRUOC moi thay doi, de dong bo lai can cu neu doi ma

        if (req.fullName() != null) r.setFullName(req.fullName());
        if (req.block() != null) r.setBlock(req.block());
        if (req.apartmentCode() != null) {
            kiemTraMaCanHo(req.apartmentCode());
            r.setApartmentCode(req.apartmentCode());
        }
        if (req.phone() != null) r.setPhone(rongThanhNull(req.phone()));
        if (req.email() != null) r.setEmail(rongThanhNull(req.email()));
        if (req.joinDate() != null) r.setJoinDate(req.joinDate());
        if (req.avatarUrl() != null) r.setAvatarUrl(rongThanhNull(req.avatarUrl()));
        if (req.gender() != null) {
            kiemTraGioiTinh(req.gender());
            r.setGender(req.gender());
        }

        // Doi trang thai la su kien RIENG, khong gop vao "updated": access-service can biet
        // de thu hoi (hoac cap lai) quyen ra vao, billing-service can biet de chot hoa don.
        // Phai tinh TRUOC setStatus, neu khong thi so sanh cu-moi mat nghia.
        String trangThaiCu = r.getStatus();
        if (req.status() != null) {
            kiemTraTrangThai(req.status());
            r.setStatus(req.status());
        }
        boolean vuaChuyenDi = "MOVED_OUT".equals(r.getStatus()) && !"MOVED_OUT".equals(trangThaiCu);
        boolean vuaQuayLai = "ACTIVE".equals(r.getStatus()) && "MOVED_OUT".equals(trangThaiCu);

        // Request khong gui apartmentCode thi nhanh kiemTraMaCanHo o tren (dong 136) khong
        // chay — nhung ma can ho cu van co the da bi xoa khoi danh muc trong luc nguoi nay
        // MOVED_OUT (xoa can chi chan khi con cu dan ACTIVE). Quay lai ACTIVE ma khong kiem
        // tra lai se tao mot cu dan ACTIVE tro toi ma khong ton tai — vo hinh voi /apartments
        // va hoa don, y het loi da sua o create().
        if (vuaQuayLai) {
            kiemTraMaCanHo(r.getApartmentCode());
        }

        if (vuaChuyenDi) {
            outbox.record(ResidentEvent.daChuyenDi(r));
        } else if (vuaQuayLai) {
            // Thieu nhanh nay thi consumer da thu hoi quyen khi nhan deactivated se khong co
            // tin hieu nao de cap lai sau khi sua nham chuyen di.
            outbox.record(ResidentEvent.daQuayLai(r));
        } else {
            outbox.record(ResidentEvent.daCapNhat(r));
        }

        // flush truoc khi dong bo, cung ly do nhu taoTuTaiKhoan.
        residents.flush();
        if (!canCu.equals(r.getApartmentCode())) {
            apartmentService.dongBoTrangThai(canCu);               // can cu co the thanh VACANT
            apartmentService.dongBoTrangThai(r.getApartmentCode()); // can moi co the thanh OCCUPIED
        } else if (vuaChuyenDi || vuaQuayLai) {
            apartmentService.dongBoTrangThai(canCu);
        }
        return toResponse(r);
    }

    @Transactional
    public void delete(UUID id) {
        Resident r = residents.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay cu dan"));
        // resident.deleted chu KHONG phai deactivated: ban ghi bien mat han, consumer phai
        // don du lieu lien quan chu khong chi doi trang thai.
        outbox.record(ResidentEvent.daXoa(r));
        residents.delete(r);

        // flush truoc khi dong bo, cung ly do nhu taoTuTaiKhoan: dem ACTIVE bang COUNT,
        // ban ghi vua xoa phai xuong DB thi cau dem moi khong con tinh nham nguoi nay.
        residents.flush();
        apartmentService.dongBoTrangThai(r.getApartmentCode());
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
