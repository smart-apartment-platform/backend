package vn.edu.srp.residence.service;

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
import vn.edu.srp.residence.dto.NotificationSettings;
import vn.edu.srp.residence.dto.ResidentResponse;
import vn.edu.srp.residence.dto.UpdateResidentRequest;

import java.text.Normalizer;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import vn.edu.srp.residence.repository.ApartmentRepository;
import vn.edu.srp.residence.exception.ApiException;
import vn.edu.srp.residence.entity.Resident;
import vn.edu.srp.residence.event.ResidentEvent;
import vn.edu.srp.residence.repository.ResidentRepository;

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
    private final OcrService ocrService;

    public ResidentService(ResidentRepository residents, ApartmentRepository apartments,
                    OutboxRecorder outbox, ApartmentService apartmentService,
                    OcrService ocrService) {
        this.residents = residents;
        this.apartments = apartments;
        this.outbox = outbox;
        this.apartmentService = apartmentService;
        this.ocrService = ocrService;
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

    @Transactional
    public ResidentResponse updateMe(UUID userId, UpdateResidentRequest req) {
        Resident r = residents.findByUserId(userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Chua co ho so cu dan lien ket voi tai khoan nay"));
        if (req.block() != null || req.apartmentCode() != null || req.gender() != null || req.status() != null || req.joinDate() != null) {
            throw new ApiException(HttpStatus.FORBIDDEN, "cu dan khong duoc tu thay doi thong tin quan ly ho so");
        }
        if (req.fullName() != null) r.setFullName(req.fullName().trim());
        if (req.phone() != null) r.setPhone(blankToNull(req.phone()));
        boolean emailDoi = req.email() != null && doiEmail(r, req.email());
        if (req.avatarUrl() != null) r.setAvatarUrl(blankToNull(req.avatarUrl()));
        outbox.record(ResidentEvent.updated(r));
        if (emailDoi) outbox.record(ResidentEvent.emailChanged(r));
        return toResponse(r);
    }

    // -------------------------------------------------------------------------
    // P1 #2: cai dat nhan email thong bao — khong phai du lieu dong bo, khong phat su kien
    // -------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public NotificationSettings notificationSettings(UUID userId) {
        return new NotificationSettings(hoSoCuaToi(userId).isEmailNotifications());
    }

    @Transactional
    public NotificationSettings updateNotificationSettings(UUID userId, boolean emailEnabled) {
        Resident r = hoSoCuaToi(userId);
        r.setEmailNotifications(emailEnabled);
        return new NotificationSettings(r.isEmailNotifications());
    }

    private Resident hoSoCuaToi(UUID userId) {
        return residents.findByUserId(userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Chua co ho so cu dan lien ket voi tai khoan nay"));
    }

    /**
     * P1 #5 (nhap Excel): bo sung ngay sinh / que quan / dia chi thuong tru — cac truong CCCD
     * khong nam trong Create/UpdateResidentRequest. Ho so da xac thuc CCCD thi chi dien o
     * con trong, khong ghi de du lieu da doi chieu voi the. Truong null = giu nguyen.
     * Giong confirmCccd: cac truong nay khong nam trong su kien dong bo nen khong phat outbox.
     */
    @Transactional
    void applyCccdProfile(UUID id, java.time.LocalDate dateOfBirth, String hometown, String address) {
        Resident r = residents.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay cu dan"));
        boolean verified = "VERIFIED".equals(r.getVerificationStatus());
        if (dateOfBirth != null && (!verified || r.getDateOfBirth() == null)) r.setDateOfBirth(dateOfBirth);
        if (hometown != null && (!verified || r.getHometown() == null)) r.setHometown(hometown);
        if (address != null && (!verified || r.getAddress() == null)) r.setAddress(address);
    }

    // -------------------------------------------------------------------------
    // OCR CCCD — gui ca mat truoc va mat sau, gop ket qua cho Frontend kiem tra
    // -------------------------------------------------------------------------

    /**
     * Nhan du anh hai mat CCCD tu Frontend, OCR tung mat va gop ket qua de cu dan kiem tra.
     * KHONG luu du lieu vao database o buoc nay.
     *
     * @param userId  ID tai khoan tu header {@code X-User-Id}
     * @param frontImage Anh mat truoc CCCD (jpg/png/webp, toi da 5 MB)
     * @param backImage  Anh mat sau CCCD (jpg/png/webp, toi da 5 MB)
     * @return Thong tin OCR de Frontend hien thi cho cu dan xem truoc
     */
    @Transactional(noRollbackFor = ApiException.class)
    public CccdOcrResult ocrCccd(UUID userId, MultipartFile frontImage, MultipartFile backImage) {
        Resident r = residents.findByUserId(userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND,
                        "Chua co ho so cu dan lien ket voi tai khoan nay"));

        // Cho phep thu lai ngay ca khi da xac thuc that bai truoc do
        // Ho so da xac thuc day du thi khong cho quet lai. Ho so cu da xac
        // thuc nhung con thieu ngay cap duoc phep bo sung anh mat sau.
        if ("VERIFIED".equals(r.getVerificationStatus()) && r.getIssueDate() != null) {
            throw new ApiException(HttpStatus.CONFLICT, "Tai khoan nay da xac thuc CCCD");
        }

        // Chuyen sang PENDING de Frontend biet dang xu ly
        r.setVerificationStatus("PENDING_VERIFICATION");
        // flush ngay (van trong transaction) truoc khi goi API ngoai
        residents.saveAndFlush(r);

        try {
            CccdOcrResult result = backImage == null
                    ? ocrService.ocr(frontImage)
                    : ocrService.ocr(frontImage, backImage);

            // OCR thuong tra ten viet hoa khong dau (vi du TRANDOANKHOE).
            // Neu noi dung van trung voi ten da dang ky, dung ban co dau trong
            // ho so de giao dien va buoc confirm khong lam mat dau tieng Viet.
            result = giuTenCoDauTheoHoSo(r, result);

            // So CCCD tren anh mat truoc phai dung voi so da gan vao tai khoan.
            // Neu bo qua o buoc nay, cu dan co the xem va xac nhan mot the cua
            // nguoi khac; buoc confirm ben duoi van lap lai kiem tra de bao ve API.
            if (!soCccdTrungNhau(r.getIdCard(), result.citizenId())) {
                r.setVerificationStatus("VERIFICATION_FAILED");
                throw new ApiException(HttpStatus.CONFLICT,
                        "So CCCD tren anh khong trung voi so CCCD da dang ky cho tai khoan");
            }

            // Khong luu result vao DB o day — cu dan con phai kiem tra va xac nhan
            return result;
        } catch (ApiException e) {
            // OCR that bai: danh dau trang thai de Frontend hien thong bao
            r.setVerificationStatus("VERIFICATION_FAILED");
            throw e;
        }
    }

    /** Tuong thich noi bo voi luong cu, chi dung cho cac caller chua cap nhat. */
    @Transactional(noRollbackFor = ApiException.class)
    public CccdOcrResult ocrCccd(UUID userId, MultipartFile image) {
        return ocrCccd(userId, image, null);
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

        if (!"PENDING_VERIFICATION".equals(r.getVerificationStatus())) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "Can quet OCR CCCD truoc khi xac nhan thong tin");
        }

        // Khong tin citizenId tu client, ke ca client vua nhan duoc ket qua OCR.
        // Frontend cho phep sua que quan/dia chi, nhung so CCCD phai bat bien va
        // phai khop voi so da dang ky trong ho so.
        if (!soCccdTrungNhau(r.getIdCard(), req.citizenId())) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "So CCCD xac nhan khong trung voi so CCCD da dang ky cho tai khoan");
        }

        LocalDate today = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));
        if ((req.dateOfBirth() != null && !req.dateOfBirth().isBefore(today))
                || (req.issueDate() != null && req.issueDate().isAfter(today))
                || (req.issueDate() != null && req.dateOfBirth() != null && req.issueDate().isBefore(req.dateOfBirth()))
                || (req.expiryDate() != null && req.issueDate() != null && req.expiryDate().isBefore(req.issueDate()))) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Ngay sinh, ngay cap hoac ngay het han khong hop le");
        }
        if (req.gender() != null) validateGender(req.gender());

        // Luu chinh thuc cac truong CCCD
        if (req.gender() != null) r.setGender(req.gender());
        r.setDateOfBirth(req.dateOfBirth());
        r.setNationality(req.nationality());
        r.setHometown(req.hometown());
        r.setAddress(req.address());
        r.setIssueDate(req.issueDate());
        r.setExpiryDate(req.expiryDate());
        r.setVerificationStatus("VERIFIED");
        r.setVerifiedAt(Instant.now());

        // Neu client van gui ket qua OCR cu khong dau, giu lai ban co dau trong
        // ho so neu hai ten tuong duong khi bo dau.
        String previousName = r.getFullName();
        String fullName = giuTenCoDauTheoHoSo(r, req.fullName());
        if (fullName != null && !fullName.isBlank()) {
            r.setFullName(fullName);
        }
        if (!java.util.Objects.equals(previousName, r.getFullName())) outbox.record(ResidentEvent.updated(r));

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
        boolean emailDoi = req.email() != null && doiEmail(r, req.email());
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
        if (emailDoi) outbox.record(ResidentEvent.emailChanged(r));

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

    /**
     * Identity bao email tai khoan da doi: ap vao ho so qua {@link #update} (phat
     * resident.updated nhu sua tay). Email giong (theo {@link #cungEmail}) hoac khong co ho so
     * thi khong lam gi. resident.email_changed van phat tu update — identity thay bang nhau
     * nen vong ve dung o do.
     */
    @Transactional
    public void syncEmailFromAccount(UUID userId, String email) {
        residents.findByUserId(userId)
                .filter(r -> !cungEmail(r.getEmail(), email))
                .ifPresent(r -> update(r.getId(), new UpdateResidentRequest(
                        null, null, null, null, email == null ? "" : email, null, null, null, null)));
    }

    /**
     * DUONG GHI EMAIL DUY NHAT (setEmail chi duoc goi o day): luu email da trim, tra ve true
     * neu ho so co tai khoan va email thuc su doi — noi goi phai phat
     * {@link ResidentEvent#emailChanged} SAU cac su kien khac cua cung lan sua. Moi duong sua
     * ho so (ban quan ly, /me, nhap Excel, duyet de nghi doi thong tin, dong bo tu identity)
     * deu di qua update/updateMe nen deu qua day.
     */
    private static boolean doiEmail(Resident r, String raw) {
        String moi = raw == null || raw.isBlank() ? null : raw.trim();
        boolean doi = !cungEmail(r.getEmail(), moi);
        r.setEmail(moi);
        return doi && r.getUserId() != null;
    }

    /** So email khong phan biet hoa thuong, bo khoang trang; null va "" coi nhu nhau. */
    private static boolean cungEmail(String a, String b) {
        String x = a == null ? "" : a.trim();
        String y = b == null ? "" : b.trim();
        return x.equalsIgnoreCase(y);
    }

    /** Chuoi rong luu thanh null de cot nullable khong chua "" lan lon voi "chua co". */
    private static String blankToNull(String v) {
        return v == null || v.isBlank() ? null : v;
    }

    /** So sanh CCCD theo chu so, cho phep OCR chen dau cach/dau cham. */
    private static boolean soCccdTrungNhau(String daDangKy, String trenThe) {
        if (daDangKy == null || trenThe == null) {
            return false;
        }
        String expected = daDangKy.replaceAll("\\D", "");
        String actual = trenThe.replaceAll("\\D", "");
        return !expected.isBlank() && expected.equals(actual);
    }

    private static CccdOcrResult giuTenCoDauTheoHoSo(Resident resident, CccdOcrResult result) {
        if (result == null) return null;
        return new CccdOcrResult(
                result.citizenId(),
                giuTenCoDauTheoHoSo(resident, result.fullName()),
                result.dateOfBirth(), result.gender(), result.nationality(),
                result.hometown(), result.address(), result.issueDate(), result.expiryDate());
    }

    private static String giuTenCoDauTheoHoSo(Resident resident, String ocrName) {
        String registeredName = resident.getFullName();
        if (registeredName == null || registeredName.isBlank()) return ocrName;
        if (ocrName == null || ocrName.isBlank() || tenKhongDau(registeredName).equals(tenKhongDau(ocrName))) {
            return registeredName;
        }
        return ocrName;
    }

    private static String tenKhongDau(String value) {
        String decomposed = Normalizer.normalize(value, Normalizer.Form.NFD)
                .replace('đ', 'd').replace('Đ', 'D')
                .replaceAll("\\p{M}", "");
        return decomposed.replaceAll("[^\\p{L}\\p{N}]", "").toUpperCase(Locale.ROOT);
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
                r.getDateOfBirth(), r.getNationality(), r.getHometown(), r.getAddress(),
                r.getIssueDate(), r.getExpiryDate(), r.getVerifiedAt());
    }
}
