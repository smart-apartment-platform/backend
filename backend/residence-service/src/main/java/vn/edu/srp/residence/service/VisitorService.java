package vn.edu.srp.residence.service;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.common.outbox.OutboxRecorder;
import vn.edu.srp.common.web.Paging;
import vn.edu.srp.common.web.PageResponse;
import vn.edu.srp.residence.dto.CreateVisitorRequest;
import vn.edu.srp.residence.dto.DecideVisitorRequest;
import vn.edu.srp.residence.dto.VisitorResponse;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import vn.edu.srp.residence.exception.ApiException;
import vn.edu.srp.residence.exception.ApiExceptionHandler;
import vn.edu.srp.residence.entity.Resident;
import vn.edu.srp.residence.entity.ResidentNotification;
import vn.edu.srp.residence.repository.ResidentNotificationRepository;
import vn.edu.srp.residence.repository.ResidentRepository;
import vn.edu.srp.residence.entity.Visitor;
import vn.edu.srp.residence.event.VisitorEvent;
import vn.edu.srp.residence.repository.VisitorRepository;

/**
 * Nghiep vu dang ky va huy luot khach tham (spec muc 2.1, 6.1).
 *
 * <p>Chi phu trach NUA DAU cua khach tham: ai moi, moi ai, tham can nao, hieu luc tu luc
 * nao. Quet ma o cong va ghi vao/ra thuoc access-service (task sau) — o day KHONG duoc
 * dong bo cot "da dung": ban da sua dung con bug nay o apartment.status (spec muc 2.2).
 */
@Service
public class VisitorService {

    // Can khong han cho findByFilter: Postgres khong suy ra kieu cua tham so timestamp null
    // trong "? IS NULL", nen thay null bang moc rat som / rat muon thay vi truyen null.
    private static final Instant UNBOUNDED_FROM = Instant.parse("1970-01-01T00:00:00Z");
    private static final Instant UNBOUNDED_TO = Instant.parse("9999-12-31T23:59:59Z");

    private static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final Duration MAX_OVERNIGHT = Duration.ofDays(7);

    private static final String CODE_ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int MAX_GENERATE_CODE_ATTEMPTS = 3;
    private static final Set<String> VIEW_ALL_ROLES = Set.of("MANAGER", "SECURITY");

    private final VisitorRepository visitors;
    private final ResidentRepository residents;
    private final OutboxRecorder outbox;

    private final ResidentNotificationRepository notifications;

    VisitorService(VisitorRepository visitors, ResidentRepository residents, OutboxRecorder outbox,
                   ResidentNotificationRepository notifications) {
        this.visitors = visitors;
        this.residents = residents;
        this.outbox = outbox;
        this.notifications = notifications;
    }

    /**
     * @param role chuoi tu header {@code X-Roles}. Mot duong dan, hai duong xu ly: KHONG
     *               bao gio doc apartmentCode tu than request cho nhanh RESIDENT (spec 6.1).
     * @param userId ID tai khoan tu header {@code X-User-Id}; null khi bao ve/quan ly goi.
     */
    @Transactional
    public VisitorResponse register(CreateVisitorRequest req, String role, UUID userId) {
        List<String> roles = parseRoles(role);
        boolean isGuardOrManager = roles.contains("MANAGER") || roles.contains("SECURITY");

        String apartmentCode;
        UUID inviterId;
        String createdBy;

        if (isGuardOrManager) {
            // Vang lai do bao ve/quan ly tao truc tiep tai cong: khong co "nguoi moi" trong
            // he thong, va apartmentCode la thu DUY NHAT cho biet khach den tham can nao.
            if (req.apartmentCode() == null || req.apartmentCode().isBlank()) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "thieu ma can ho");
            }
            apartmentCode = req.apartmentCode();
            inviterId = null;
            createdBy = "BAO_VE";
        } else if (roles.contains("RESIDENT")) {
            // apartmentCode trong than KHONG duoc tin: tra tu ho so cu dan theo X-User-Id.
            // Neu tin than request, nguoi o A1-101 dang ky duoc khach vao B2-305 — gateway
            // khong chan noi vi no khong doc than request.
            Resident resident = residents.findByUserId(userId)
                    .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST,
                            "tai khoan chua gan voi ho so cu dan"));
            if (!"ACTIVE".equals(resident.getStatus())) {
                throw new ApiException(HttpStatus.FORBIDDEN, "ho so cu dan khong con hieu luc");
            }
            apartmentCode = resident.getApartmentCode();
            inviterId = resident.getId();
            createdBy = "CU_DAN";
        } else {
            throw new ApiException(HttpStatus.FORBIDDEN, "khong du quyen dang ky khach");
        }

        // Kiem TRUOC khi insert: de DB CHECK visitor_khoang_hieu_luc tu choi thi loi roi
        // vao ApiExceptionHandler cho DataIntegrityViolationException, tra ve "CCCD da ton
        // tai?" — sai hoan toan cho mot form khong he hoi CCCD (spec muc 3.1 van giu CHECK
        // o DB lam chot chan, day chi la kiem som de tra loi dung).
        if (!req.validTo().isAfter(req.validFrom())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "hieu luc den phai sau hieu luc tu");
        }

        String cccdKhach = null;
        if (req.quaDem()) {
            cccdKhach = req.cccdKhach() == null ? null : req.cccdKhach().trim();
            if (cccdKhach == null || !cccdKhach.matches("[0-9]{12}")) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "khach o qua dem phai co CCCD 12 so");
            }
            if (Duration.between(req.validFrom(), req.validTo()).compareTo(MAX_OVERNIGHT) > 0) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "khach o qua dem toi da 7 ngay");
            }
            if (soDem(req.validFrom(), req.validTo()) < 1) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "khach o qua dem phai qua it nhat mot dem");
            }
        }

        Visitor v = new Visitor(generateCode(), req.fullName(), req.phone(), req.plateNumber(),
                apartmentCode, inviterId, createdBy, req.validFrom(), req.validTo(), req.note(),
                req.quaDem(), cccdKhach);
        saveWithUniqueCode(v);

        // Cung transaction voi INSERT o tren — diem cot loi cua Outbox Pattern.
        outbox.record(VisitorEvent.invited(v));
        if (Visitor.BAO_VE.equals(createdBy)) {
            notifyApartment(v);
        }
        return toResponse(v);
    }

    /**
     * @param role chuoi tu header {@code X-Roles}.
     * @param userId ID tai khoan tu header {@code X-User-Id}, dung de doi chieu quyen so huu
     *               khi nguoi goi khong phai MANAGER. SECURITY huy duoc khach vang lai.
     */
    @Transactional
    public void cancel(UUID id, String role, UUID userId) {
        Visitor v = visitors.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay luot tham"));

        List<String> roles = parseRoles(role);
        boolean guardCancelsWalkIn = roles.contains("SECURITY") && Visitor.BAO_VE.equals(v.getCreatedBy());
        if (!roles.contains("MANAGER") && !guardCancelsWalkIn) {
            if (!roles.contains("RESIDENT")) {
                // SECURITY chi huy duoc luot vang lai (khach bo ve); luot cu dan dang ky la
                // cua cu dan va quan ly. Chan rieng o day de khong roi xuong nhanh RESIDENT ben
                // duoi va bi bao sai "tai khoan chua gan voi ho so cu dan".
                throw new ApiException(HttpStatus.FORBIDDEN, "vai tro nay khong duoc huy luot tham");
            }
            // RESIDENT chi huy duoc luot CUA CHINH MINH. Kiem "co phai RESIDENT" ma khong
            // kiem "co phai luot cua minh" thi ai cung huy duoc ma cua nguoi khac — mot kieu
            // pha hoai im lang, nan nhan chi biet khi bi chan o cong.
            Resident resident = residents.findByUserId(userId)
                    .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST,
                            "tai khoan chua gan voi ho so cu dan"));
            if (!resident.getId().equals(v.getInviterId())) {
                throw new ApiException(HttpStatus.FORBIDDEN, "khong duoc huy luot tham cua nguoi khac");
            }
        }

        // Nguyen tu nhu decideIfPending: doc-roi-ghi se de len quyet dinh vua commit cua nguoi khac.
        int updated = visitors.cancelIfActive(id);
        if (updated == 0) {
            throw new ApiException(HttpStatus.CONFLICT, "luot tham khong con huy duoc");
        }

        Visitor fresh = visitors.findById(id).orElseThrow();
        outbox.record(VisitorEvent.cancelled(fresh));
    }

    /**
     * PATCH /visitors/{id}/decision (spec 2026-10-02 muc 3.1, 5.1). Ai duoc quyet dinh phu
     * thuoc vao AI TAO luot, khong chi vao vai tro cua nguoi goi.
     */
    @Transactional
    public VisitorResponse decide(UUID id, DecideVisitorRequest req, String role, UUID userId) {
        Visitor v = visitors.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay luot tham"));

        String decision = req.decision().trim().toUpperCase(Locale.ROOT);
        if (!Set.of("DUYET", "TU_CHOI").contains(decision)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "quyet dinh khong hop le");
        }
        String reason = blankToNull(req.reason());
        String guardNote = blankToNull(req.note());
        if ("TU_CHOI".equals(decision) && reason == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "tu choi phai co ly do");
        }

        String method = approvalMethodFor(v, parseRoles(role), userId, guardNote);
        String newStatus = "DUYET".equals(decision) ? Visitor.HIEU_LUC : Visitor.TU_CHOI;
        // Duyet luot da qua gio ket thuc la vo nghia (ma QR khong con dung duoc). Tu choi van cho
        // de don hang doi.
        if (Visitor.HIEU_LUC.equals(newStatus) && Instant.now().isAfter(v.getValidTo())) {
            throw new ApiException(HttpStatus.CONFLICT, "luot khach da het han, khong the duyet");
        }
        String note = "BAO_VE_GOI_DIEN".equals(method) ? appendNote(v.getNote(), guardNote) : v.getNote();

        int updated = visitors.decideIfPending(id, newStatus, method, userId, Instant.now(),
                Visitor.TU_CHOI.equals(newStatus) ? reason : null, note);
        if (updated == 0) {
            throw new ApiException(HttpStatus.CONFLICT, "luot da duoc xu ly");
        }

        // decideIfPending xoa persistence context (clearAutomatically) — doc lai ban moi.
        Visitor fresh = visitors.findById(id).orElseThrow();
        outbox.record(Visitor.HIEU_LUC.equals(newStatus) ? VisitorEvent.approved(fresh) : VisitorEvent.rejected(fresh));
        if ("QUAN_LY".equals(method)) {
            notifyInviter(fresh, reason);
        }
        return toResponse(fresh);
    }

    /**
     * Bang 3.1 cua spec. Khach cu dan dang ky: chi MANAGER. Khach vang lai: cu dan CUNG CAN,
     * hoac bao ve ghi de kem ghi chu.
     */
    private String approvalMethodFor(Visitor v, List<String> roles, UUID userId, String guardNote) {
        if (Visitor.CU_DAN.equals(v.getCreatedBy())) {
            if (roles.contains("MANAGER")) return "QUAN_LY";
            throw new ApiException(HttpStatus.FORBIDDEN, "chi quan ly duyet khach do cu dan dang ky");
        }
        if (roles.contains("RESIDENT")) {
            Resident resident = residents.findByUserId(userId)
                    .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST,
                            "tai khoan chua gan voi ho so cu dan"));
            // 404 chu khong 403: khong de lo rang can khac dang co khach cho o quay.
            if (!"ACTIVE".equals(resident.getStatus())
                    || !resident.getApartmentCode().equals(v.getApartmentCode())) {
                throw new ApiException(HttpStatus.NOT_FOUND, "khong tim thay luot tham");
            }
            return "CU_DAN";
        }
        if (roles.contains("SECURITY")) {
            if (guardNote == null) {
                throw new ApiException(HttpStatus.BAD_REQUEST,
                        "bao ve quyet dinh thay cu dan phai ghi chu da xac nhan voi ai");
            }
            return "BAO_VE_GOI_DIEN";
        }
        throw new ApiException(HttpStatus.FORBIDDEN, "vai tro nay khong duoc xac nhan khach vang lai");
    }

    /**
     * Bao cho cu dan da moi khach biet quan ly vua duyet/tu choi. Gui theo userId cua nguoi moi,
     * KHONG theo can: nguoi khac cung can khong can biet ai moi khach. Nguoi moi chua co tai
     * khoan thi khong ai de bao — bo qua.
     */
    private void notifyInviter(Visitor v, String reason) {
        UUID userId = residents.findById(v.getInviterId()).map(Resident::getUserId).orElse(null);
        if (userId == null) return;
        boolean approved = Visitor.HIEU_LUC.equals(v.getStatus());
        String title = approved ? "Khách của bạn đã được duyệt" : "Khách của bạn bị từ chối";
        String content = approved
                ? "Ban quản lý đã duyệt khách " + v.getFullName() + ". Mở mục Khách để lấy mã QR gửi cho khách."
                : "Ban quản lý từ chối khách " + v.getFullName() + ". Lý do: " + reason + ".";
        notifications.save(new ResidentNotification("PERSONAL", userId, null, title, content, "VISITOR_DECISION"));
    }

    /**
     * Khach vang lai dang dung o quay: luu MOT thong bao PERSONAL cho ca can (user_id null,
     * V24), moi cu dan dang o can deu thay va ai mo app truoc thi xac nhan. Luu mot dong moi
     * can vi findVisible tra moi dong PERSONAL theo can: mot dong moi tai khoan thi cu dan
     * thay N ban. Can khong ai co tai khoan thi khong luu gi — bao ve dung ghi de qua dien
     * thoai (spec 2026-10-02 muc 7).
     */
    private void notifyApartment(Visitor v) {
        boolean anyAccount = residents.findAllByApartmentCodeAndStatus(v.getApartmentCode(), "ACTIVE").stream()
                .map(Resident::getUserId)
                .anyMatch(Objects::nonNull);
        if (!anyAccount) return;
        String phone = v.getPhoneNumber() == null ? "" : " (" + v.getPhoneNumber() + ")";
        String content = "Khách " + v.getFullName() + phone + " đang chờ ở quầy bảo vệ để thăm căn "
                + v.getApartmentCode() + ". Mở mục Khách để cho vào hoặc từ chối.";
        notifications.save(new ResidentNotification("PERSONAL", null, v.getApartmentCode(),
                "Khách đang chờ bạn xác nhận", content, "VISITOR_CONFIRMATION"));
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static String appendNote(String current, String extra) {
        return current == null || current.isBlank() ? extra : current + " · " + extra;
    }

    /**
     * GET /visitors/toi — cu dan xem luot DO CHINH MINH moi cong luot khach vang lai cua can
     * minh (spec 2026-10-02 muc 5.1). Luot do cu dan khac cung can moi KHONG hien: nguoi_moi_id
     * tra tu X-User-Id, chi luot vang lai (tao_boi = BAO_VE) moi mo theo apartmentCode.
     */
    @Transactional(readOnly = true)
    public PageResponse<VisitorResponse> myVisits(String role, UUID userId, Integer page, Integer size) {
        if (!parseRoles(role).contains("RESIDENT")) {
            throw new ApiException(HttpStatus.FORBIDDEN, "chi cu dan moi xem duoc luot khach cua minh");
        }
        Resident resident = residents.findByUserId(userId)
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST,
                        "tai khoan chua gan voi ho so cu dan"));

        if (!"ACTIVE".equals(resident.getStatus())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "ho so cu dan khong con hieu luc");
        }

        Page<Visitor> visitorPage = visitors.findMine(resident.getId(), resident.getApartmentCode(),
                Paging.read(page, size, Sort.by(Sort.Direction.DESC, "createdAt")));
        return PageResponse.from(visitorPage, VisitorService::toResponse);
    }

    /**
     * GET /visitors (spec 6.1) — danh cho MANAGER/SECURITY, khong danh cho RESIDENT (spec
     * 6.3 mo gateway /visitors/** cho ca SECURITY nen phai tu chan o day, khong dua vao
     * gateway).
     */
    @Transactional(readOnly = true)
    public PageResponse<VisitorResponse> findAll(String role, String apartmentCode, String status, String createdBy,
                                         Instant from, Instant to, Integer page, Integer size) {
        if (parseRoles(role).stream().noneMatch(VIEW_ALL_ROLES::contains)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "khong du quyen xem toan bo luot khach");
        }

        Instant lowerBound = from == null ? UNBOUNDED_FROM : from;
        // "Cho duyet" chi gom luot con duyet duoc: luot da qua gio ket thuc (validTo < now) la
        // het han, khong dua vao hang doi duyet — findByFilter loc v.validTo >= :from.
        if (Visitor.CHO_DUYET.equals(status)) {
            Instant now = Instant.now();
            if (lowerBound.isBefore(now)) lowerBound = now;
        }
        Page<Visitor> visitorPage = visitors.findByFilter(apartmentCode, status, createdBy,
                lowerBound, to == null ? UNBOUNDED_TO : to,
                Paging.read(page, size, Sort.by(Sort.Direction.DESC, "createdAt")));
        return PageResponse.from(visitorPage, VisitorService::toResponse);
    }

    /**
     * Ma doan duoc la ma vao duoc toa nha — nen dung SecureRandom, khong phai Random.
     * Bang chu bo 0 O 1 I L: bao ve go tay tu man hinh dien thoai cua khach, nham mot
     * ky tu la khach bi chan oan ngay truoc mat.
     */
    private static String generateCode() {
        StringBuilder sb = new StringBuilder(12);
        for (int i = 0; i < 12; i++) {
            sb.append(CODE_ALPHABET.charAt(RANDOM.nextInt(CODE_ALPHABET.length())));
        }
        return sb.toString();
    }

    /**
     * Kiem TRUOC bang existsByMa roi moi insert — KHONG bat loi tu insert de sinh lai nhu
     * truoc day. Insert nam trong @Transactional cua dangKy (:51): neu no nem
     * DataIntegrityViolationException thi Postgres da abort ca transaction va JPA danh dau
     * rollback-only, lan insert ke tiep trong CUNG transaction se nem mot loai loi KHAC
     * (TransactionSystemException) chu khong con la DataIntegrityViolationException nua —
     * bat lai o day khong bao gio thanh cong, roi thanh 500 vo co dung thu ma retry dinh
     * tranh. Tien kiem nay chi la tien kiem: UNIQUE(ma) o DB moi la chot chan that.
     *
     * <p>Trung ma co xac suat gan bang khong (khong gian 31^12 ≈ 7,9×10^17) nhung khong phai
     * KHONG THE, nen sinh lai toi da {@value #MAX_GENERATE_CODE_ATTEMPTS} lan; het luot ma van trung
     * thi bao loi ro rang thay vi de nguoi dung doan mo.
     */
    private void saveWithUniqueCode(Visitor v) {
        int attempts = 0;
        while (visitors.existsByCode(v.getCode())) {
            attempts++;
            if (attempts >= MAX_GENERATE_CODE_ATTEMPTS) {
                throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR,
                        "khong sinh duoc ma khach rieng, vui long thu lai");
            }
            v.changeCode(generateCode());
        }
        visitors.save(v);
    }

    private static List<String> parseRoles(String header) {
        if (header == null || header.isBlank()) return List.of();
        return Arrays.stream(header.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
    }

    /** So dem = so ngay lich (gio VN) giua luc vao va luc ra. */
    private static int soDem(Instant from, Instant to) {
        return (int) ChronoUnit.DAYS.between(from.atZone(VN).toLocalDate(), to.atZone(VN).toLocalDate());
    }

    private static VisitorResponse toResponse(Visitor v) {
        return new VisitorResponse(v.getId(), v.getCode(), v.getFullName(), v.getPhoneNumber(),
                v.getPlateNumber(), v.getApartmentCode(), v.getCreatedBy(), v.getValidFrom(),
                v.getValidTo(), v.getStatus(), v.getNote(), v.getApprovalMethod(), v.getApprovedAt(),
                v.getRejectReason(), Instant.now().isAfter(v.getValidTo()), v.isOvernight(),
                v.isOvernight() ? soDem(v.getValidFrom(), v.getValidTo()) : 0, v.getGuestIdCard());
    }
}
