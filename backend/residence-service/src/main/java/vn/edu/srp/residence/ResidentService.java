package vn.edu.srp.residence;

import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import vn.edu.srp.common.outbox.OutboxRecorder;
import vn.edu.srp.common.web.Paging;
import vn.edu.srp.common.web.PageResponse;
import vn.edu.srp.residence.dto.CccdOcrResult;
import vn.edu.srp.residence.dto.ConfirmCccdRequest;
import vn.edu.srp.residence.dto.CreateResidentRequest;
import vn.edu.srp.residence.dto.ResidentResponse;
import vn.edu.srp.residence.dto.UpdateResidentRequest;

import java.time.Instant;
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

    private static final Set<String> VALID_GENDERS = Set.of("MALE", "FEMALE");
    private static final Set<String> VALID_STATUSES = Set.of("ACTIVE", "MOVED_OUT");

    private final ResidentRepository residents;
    private final ApartmentRepository apartments;
    private final OutboxRecorder outbox;
    private final ApartmentService apartmentService;
    private final FptAiService fptAiService;

    ResidentService(ResidentRepository residents, ApartmentRepository apartments,
                    OutboxRecorder outbox, ApartmentService apartmentService,
                    FptAiService fptAiService) {
        this.residents = residents;
        this.apartments = apartments;
        this.outbox = outbox;
        this.apartmentService = apartmentService;
        this.fptAiService = fptAiService;
    }

    /**
     * Ma can ho phai co that trong danh muc.
     *
     * <p>Khong dat khoa ngoai o tang database (xem V3__apartment.sql) nhung van phai chan o
     * day: go nham mot ky tu la cu dan tro toi mot can khong ton tai, roi bien mat khoi moi
     * thong ke ma khong ai biet. Can ho la danh muc co dinh cua toa nha, cu dan den va di —
     * nen doi can ho co truoc la dung thu tu nghiep vu.
     */
    private void validateApartmentCode(String apartmentCode) {
        if (!apartments.existsByCode(apartmentCode)) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "can ho " + apartmentCode + " khong co trong danh muc — them can ho truoc");
        }
    }

    /** Vai tro duoc xem toan bo danh ba. Cu dan va bao ve khong nam trong so nay. */
    private static final Set<String> DIRECTORY_VIEWER_ROLES = Set.of("ADMIN", "MANAGER");

    /**
     * @param role chuoi tu header {@code X-Roles} do gateway ghi. Gateway LUON xoa header
     *               nay neu client tu gui (JwtClaimsRelayFilter), nen tin duoc.
     */
    @Transactional(readOnly = true)
    public PageResponse<ResidentResponse> list(String role, Integer page, Integer size) {
        if (parseRoles(role).stream().noneMatch(DIRECTORY_VIEWER_ROLES::contains)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "khong du quyen xem danh ba cu dan");
        }
        return PageResponse.from(
                residents.findAllBy(Paging.read(page, size, Sort.by(Sort.Direction.DESC, "createdAt"))),
                ResidentService::toResponse);
    }

    // -------------------------------------------------------------------------
    // /me — cu dan xem ban ghi cua chinh minh
    // -------------------------------------------------------------------------

    /**
     * Tra ve ho so cu dan cua nguoi dang dang nhap.
     *
     * @param userId  ID tai khoan tu header {@code X-User-Id} do gateway chuyen xuong
     */
    @Transactional(readOnly = true)
    public ResidentResponse getMe(UUID userId) {
        Resident r = residents.findByUserId(userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND,
                        "Chua co ho so cu dan lien ket voi tai khoan nay"));
        return toResponse(r);
    }

    // -------------------------------------------------------------------------
    // OCR CCCD — gui anh den FPT.AI, tra ket qua cho Frontend kiem tra
    // -------------------------------------------------------------------------

    /**
     * Nhan anh CCCD tu Frontend, gui FPT.AI OCR, tra ket qua de cu dan kiem tra.
     * KHONG luu du lieu vao database o buoc nay.
     *
     * @param userId  ID tai khoan tu header {@code X-User-Id}
     * @param image   Anh CCCD (jpg/png/webp, toi da 5 MB)
     * @return Thong tin OCR de Frontend hien thi cho cu dan xem truoc
     */
    @Transactional
    public CccdOcrResult ocrCccd(UUID userId, MultipartFile image) {
        Resident r = residents.findByUserId(userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND,
                        "Chua co ho so cu dan lien ket voi tai khoan nay"));

        // Cho phep thu lai ngay ca khi da xac thuc that bai truoc do
        if ("VERIFIED".equals(r.getVerificationStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "Tai khoan nay da xac thuc CCCD");
        }

        // Chuyen sang PENDING de Frontend biet dang xu ly
        r.setVerificationStatus("PENDING_VERIFICATION");
        // flush ngay (van trong transaction) truoc khi goi API ngoai
        residents.saveAndFlush(r);

        try {
            CccdOcrResult result = fptAiService.ocr(image);
            // Khong luu result vao DB o day — cu dan con phai kiem tra va xac nhan
            return result;
        } catch (ApiException e) {
            // OCR that bai: danh dau trang thai de Frontend hien thong bao
            r.setVerificationStatus("VERIFICATION_FAILED");
            throw e;
        }
    }

    // -------------------------------------------------------------------------
    // Confirm CCCD — cu dan xac nhan thong tin, luu chinh thuc
    // -------------------------------------------------------------------------

    /**
     * Luu thong tin CCCD da xac nhan va chuyen trang thai sang VERIFIED.
     *
     * @param userId  ID tai khoan tu header {@code X-User-Id}
     * @param req     Thong tin CCCD cu dan xac nhan (chinh xac la du lieu OCR da hien thi)
     */
    @Transactional
    public ResidentResponse confirmCccd(UUID userId, ConfirmCccdRequest req) {
        Resident r = residents.findByUserId(userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND,
                        "Chua co ho so cu dan lien ket voi tai khoan nay"));

        if ("VERIFIED".equals(r.getVerificationStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "Tai khoan nay da xac thuc CCCD roi");
        }

        // Luu chinh thuc cac truong CCCD
        r.setDateOfBirth(req.dateOfBirth());
        r.setNationality(req.nationality());
        r.setAddress(req.address());
        r.setIssueDate(req.issueDate());
        r.setExpiryDate(req.expiryDate());
        r.setVerificationStatus("VERIFIED");
        r.setVerifiedAt(Instant.now());

        // fullName tu CCCD co the khac fullName cua cu dan ban dau (loi chinh ta, etc.)
        // Cho phep cap nhat neu FPT.AI doc duoc
        if (req.fullName() != null && !req.fullName().isBlank()) {
            r.setFullName(req.fullName());
        }

        return toResponse(r);
    }

    // -------------------------------------------------------------------------
    // CRUD hien co (khong thay doi nghiep vu cu)
    // -------------------------------------------------------------------------

    @Transactional
    public ResidentResponse create(CreateResidentRequest req) {
        return createFromAccount(req, null);
    }

    /**
     * Tao ho so cu dan tu su kien identity, gan luon userId de billing-service
     * tra duoc "can ho cua toi". userId null nghia la ho so do quan tri tao tay.
     */
    @Transactional
    public ResidentResponse createFromAccount(CreateResidentRequest req, UUID userId) {
        validateGender(req.gender());
        validateStatus(req.status());
        validateApartmentCode(req.apartmentCode());
        if (residents.existsByIdCard(req.idCard())) {
            throw new ApiException(HttpStatus.CONFLICT, "CCCD nay da co trong danh ba");
        }
        Resident r = new Resident(
                req.fullName(), req.block(), req.apartmentCode(),
                blankToNull(req.phone()), blankToNull(req.email()), req.idCard(),
                req.gender(), req.status(), req.joinDate(), blankToNull(req.avatarUrl()));
        r.setUserId(userId);
        r = residents.save(r);

        // Cung transaction voi INSERT o tren — diem cot loi cua Outbox Pattern (muc 5.5).
        outbox.record(ResidentEvent.created(r));

        // flush truoc khi dong bo: syncStatus dem cu dan bang mot cau COUNT, ban ghi
        // vua save phai xuong DB thi no moi dem duoc. Khong dua vao auto-flush cua Hibernate.
        residents.flush();
        apartmentService.syncStatus(r.getApartmentCode());
        return toResponse(r);
    }

    @Transactional
    public ResidentResponse update(UUID id, UpdateResidentRequest req) {
        Resident r = residents.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay cu dan"));

        String previousApartmentCode = r.getApartmentCode();          // TRUOC moi thay doi, de dong bo lai can cu neu doi ma

        if (req.fullName() != null) r.setFullName(req.fullName());
        if (req.block() != null) r.setBlock(req.block());
        if (req.apartmentCode() != null) {
            validateApartmentCode(req.apartmentCode());
            r.setApartmentCode(req.apartmentCode());
        }
        if (req.phone() != null) r.setPhone(blankToNull(req.phone()));
        if (req.email() != null) r.setEmail(blankToNull(req.email()));
        if (req.joinDate() != null) r.setJoinDate(req.joinDate());
        if (req.avatarUrl() != null) r.setAvatarUrl(blankToNull(req.avatarUrl()));
        if (req.gender() != null) {
            validateGender(req.gender());
            r.setGender(req.gender());
        }

        // Doi trang thai la su kien RIENG, khong gop vao "updated": access-service can biet
        // de thu hoi (hoac cap lai) quyen ra vao, billing-service can biet de chot hoa don.
        // Phai tinh TRUOC setStatus, neu khong thi so sanh cu-moi mat nghia.
        String previousStatus = r.getStatus();
        if (req.status() != null) {
            validateStatus(req.status());
            r.setStatus(req.status());
        }
        boolean justMovedOut = "MOVED_OUT".equals(r.getStatus()) && !"MOVED_OUT".equals(previousStatus);
        boolean justReactivated = "ACTIVE".equals(r.getStatus()) && "MOVED_OUT".equals(previousStatus);

        // Request khong gui apartmentCode thi nhanh validateApartmentCode o tren (dong 136) khong
        // chay — nhung ma can ho cu van co the da bi xoa khoi danh muc trong luc nguoi nay
        // MOVED_OUT (xoa can chi chan khi con cu dan ACTIVE). Quay lai ACTIVE ma khong kiem
        // tra lai se tao mot cu dan ACTIVE tro toi ma khong ton tai — vo hinh voi /apartments
        // va hoa don, y het loi da sua o create().
        if (justReactivated) {
            validateApartmentCode(r.getApartmentCode());
        }

        if (justMovedOut) {
            outbox.record(ResidentEvent.deactivated(r));
        } else if (justReactivated) {
            // Thieu nhanh nay thi consumer da thu hoi quyen khi nhan deactivated se khong co
            // tin hieu nao de cap lai sau khi sua nham chuyen di.
            outbox.record(ResidentEvent.reactivated(r));
        } else {
            outbox.record(ResidentEvent.updated(r));
        }

        // flush truoc khi dong bo, cung ly do nhu taoTuTaiKhoan.
        residents.flush();
        if (!previousApartmentCode.equals(r.getApartmentCode())) {
            apartmentService.syncStatus(previousApartmentCode);               // can cu co the thanh VACANT
            apartmentService.syncStatus(r.getApartmentCode()); // can moi co the thanh OCCUPIED
        } else if (justMovedOut || justReactivated) {
            apartmentService.syncStatus(previousApartmentCode);
        }
        return toResponse(r);
    }

    @Transactional
    public void delete(UUID id) {
        Resident r = residents.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay cu dan"));
        // resident.deleted chu KHONG phai deactivated: ban ghi bien mat han, consumer phai
        // don du lieu lien quan chu khong chi doi trang thai.
        outbox.record(ResidentEvent.deleted(r));
        residents.delete(r);

        // flush truoc khi dong bo, cung ly do nhu taoTuTaiKhoan: dem ACTIVE bang COUNT,
        // ban ghi vua xoa phai xuong DB thi cau dem moi khong con tinh nham nguoi nay.
        residents.flush();
        apartmentService.syncStatus(r.getApartmentCode());
    }

    // -------------------------------------------------------------------------
    // Helper noi bo
    // -------------------------------------------------------------------------

    private static void validateGender(String v) {
        if (!VALID_GENDERS.contains(v)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "gioi tinh khong hop le: " + v);
        }
    }

    private static void validateStatus(String v) {
        if (!VALID_STATUSES.contains(v)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "trang thai khong hop le: " + v);
        }
    }

    /** Chuoi rong luu thanh null de cot nullable khong chua "" lan lon voi "chua co". */
    private static String blankToNull(String v) {
        return v == null || v.isBlank() ? null : v;
    }

    private static List<String> parseRoles(String header) {
        if (header == null || header.isBlank()) {
            return List.of();
        }
        return Arrays.stream(header.split(",")).map(String::trim).filter(v -> !v.isEmpty()).toList();
    }

    static ResidentResponse toResponse(Resident r) {
        return new ResidentResponse(
                r.getId(), r.getFullName(), r.getBlock(), r.getApartmentCode(),
                r.getPhone(), r.getEmail(), r.getIdCard(), r.getGender(), r.getStatus(),
                r.getJoinDate(), r.getAvatarUrl(),
                // Cac truong xac thuc CCCD
                r.getUserId(), r.getVerificationStatus(),
                r.getDateOfBirth(), r.getNationality(), r.getAddress(),
                r.getIssueDate(), r.getExpiryDate(), r.getVerifiedAt());
    }
}
