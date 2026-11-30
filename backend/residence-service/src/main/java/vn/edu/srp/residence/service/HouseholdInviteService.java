package vn.edu.srp.residence.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.common.outbox.OutboxRecorder;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Locale;
import java.util.UUID;
import vn.edu.srp.residence.exception.ApiException;
import vn.edu.srp.residence.entity.Household;
import vn.edu.srp.residence.entity.HouseholdInvite;
import vn.edu.srp.residence.repository.HouseholdInviteRepository;
import vn.edu.srp.residence.entity.HouseholdMember;
import vn.edu.srp.residence.dto.HouseholdPortalDto;
import vn.edu.srp.residence.repository.HouseholdRepository;
import vn.edu.srp.residence.entity.Resident;
import vn.edu.srp.residence.event.ResidentEvent;
import vn.edu.srp.residence.entity.ResidentNotification;
import vn.edu.srp.residence.repository.ResidentNotificationRepository;
import vn.edu.srp.residence.repository.ResidentRepository;

/**
 * Chu ho moi thanh vien da co ho so (chua co tai khoan) tu dang ky tai khoan. Khi
 * identity bao co tai khoan moi kem ma, ho so CU duoc gan userId thay vi tao ho so moi.
 */
@Service
public class HouseholdInviteService {

    private static final Logger log = LoggerFactory.getLogger(HouseholdInviteService.class);
    // Cung bang chu voi ma khach (VisitorService): bo 0 O 1 I L de go tay khong nham.
    private static final String CODE_ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
    private static final int DO_DAI_MA = 10;
    private static final Duration HIEU_LUC = Duration.ofDays(7);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final HouseholdInviteRepository invites;
    private final ResidentRepository residents;
    private final HouseholdRepository households;
    private final ResidentNotificationRepository notifications;
    private final OutboxRecorder outbox;

    public HouseholdInviteService(HouseholdInviteRepository invites, ResidentRepository residents,
                           HouseholdRepository households, ResidentNotificationRepository notifications,
                           OutboxRecorder outbox) {
        this.invites = invites;
        this.residents = residents;
        this.households = households;
        this.notifications = notifications;
        this.outbox = outbox;
    }

    @Transactional
    public HouseholdPortalDto.Invite taoMa(UUID userId, UUID memberId) {
        HouseholdPortalService.NguCanh c = HouseholdPortalService.nguCanh(residents, households, userId);
        if (!c.laChuHo()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "chi chu ho moi duoc thuc hien thao tac nay");
        }
        HouseholdMember m = HouseholdPortalService.thanhVien(c, memberId);
        if (m.getResidentId() == null) {
            throw new ApiException(HttpStatus.CONFLICT, "thanh vien chua co ho so cu dan, lien he ban quan ly");
        }
        Resident r = residents.findById(m.getResidentId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay thanh vien"));
        if (r.getUserId() != null) {
            throw new ApiException(HttpStatus.CONFLICT, "thanh vien da co tai khoan");
        }
        invites.deleteUnusedByResidentId(r.getId());
        String code;
        do { code = sinhMa(); } while (invites.existsById(code));
        HouseholdInvite moi = invites.save(new HouseholdInvite(code, r.getId(), userId, Instant.now().plus(HIEU_LUC)));
        return new HouseholdPortalDto.Invite(moi.getCode(), moi.getExpiresAt());
    }

    /**
     * Gan tai khoan moi vao ho so trong ma. Tra ve null neu thanh cong, nguoc lai la ly do
     * (ben goi ghi DLQ). KHONG nem loi cho truong hop ma sai: listener dang o trong
     * transaction, nem ra se danh dau rollback-only ca lan ghi DLQ.
     *
     * <p>Ma la bearer token nen doi them ngay sinh khop household_member.dob — lo ma ma
     * khong biet ngay sinh thi khong chiem duoc ho so. Sai ngay sinh KHONG danh dau ma.
     *
     * <p>Dung ma va gan userId deu la UPDATE co dieu kien (kiem so dong): hai su kien cung
     * ma xu ly dong thoi thi chi mot ben thang, ben kia ghi DLQ.
     */
    /**
     * identity goi TRUOC khi luu tai khoan: ma sai thi dang ky bi tu choi ngay, khong de lai
     * tai khoan mo coi khong ho so. Chi doc, khong danh dau ma — lienKet van kiem lai vi
     * giua hai buoc ma co the bi dung/het han.
     *
     * @return null neu hop le, nguoc lai la thong bao hien cho nguoi dang ky. Ma khong ton
     *         tai va sai ngay sinh tra CUNG mot cau: khong cho ke co ma bi lo do ngay sinh.
     */
    @Transactional(readOnly = true)
    public String kiemTra(String maTho, LocalDate ngaySinh) {
        String loi = doiChieu(chuanHoa(maTho), ngaySinh).loi();
        if (loi == null) return null;
        return switch (loi) {
            case "ma moi da duoc su dung" -> "ma moi da duoc su dung";
            case "ma moi da het han" -> "ma moi da het han, nho chu ho tao ma moi";
            case "ma moi khong ton tai", "ngay sinh khong khop ho so" -> "ma moi hoac ngay sinh khong dung";
            default -> "ma moi khong con dung duoc, lien he chu ho";
        };
    }

    private record DoiChieu(String loi, Resident r, Household ho) {
        static DoiChieu loi(String loi) { return new DoiChieu(loi, null, null); }
    }

    private static String chuanHoa(String maTho) {
        return maTho == null ? "" : maTho.trim().toUpperCase(Locale.ROOT);
    }

    /** Cac dieu kien cua ma khong phu thuoc tai khoan dang ky. */
    private DoiChieu doiChieu(String code, LocalDate ngaySinh) {
        HouseholdInvite moi = invites.findById(code).orElse(null);
        if (moi == null) return DoiChieu.loi("ma moi khong ton tai");
        if (moi.getUsedAt() != null) return DoiChieu.loi("ma moi da duoc su dung");
        if (!moi.getExpiresAt().isAfter(Instant.now())) return DoiChieu.loi("ma moi da het han");
        Resident r = residents.findById(moi.getResidentId()).orElse(null);
        if (r == null || !"ACTIVE".equals(r.getStatus())) return DoiChieu.loi("ho so trong ma moi khong con hoat dong");
        if (r.getUserId() != null) return DoiChieu.loi("ho so trong ma moi da co tai khoan");
        Household ho = households.findByResidentIdAndStatus(r.getId(), "APPROVED").stream().findFirst().orElse(null);
        HouseholdMember m = ho == null ? null : ho.getMembers().stream()
                .filter(x -> r.getId().equals(x.getResidentId())).findFirst().orElse(null);
        if (m == null) return DoiChieu.loi("ho so trong ma moi khong con trong so ho");
        if (ngaySinh == null || !ngaySinh.equals(m.getDob())) return DoiChieu.loi("ngay sinh khong khop ho so");
        return new DoiChieu(null, r, ho);
    }

    @Transactional
    public String lienKet(String maTho, UUID userId, LocalDate ngaySinh) {
        String code = chuanHoa(maTho);
        DoiChieu dc = doiChieu(code, ngaySinh);
        if (dc.loi() != null) return dc.loi();
        Resident r = dc.r();
        Household ho = dc.ho();
        if (residents.findByUserId(userId).isPresent()) return "tai khoan da lien ket ho so khac";
        // Lay chu ho TRUOC cac UPDATE ben duoi (clearAutomatically lam entity tach khoi context).
        UUID chuHoUserId = ho.getMembers().stream().filter(HouseholdMember::isHead)
                .map(HouseholdMember::getResidentId).filter(java.util.Objects::nonNull).findFirst()
                .flatMap(residents::findById).map(Resident::getUserId).orElse(null);
        String ten = r.getFullName();
        String can = r.getApartmentCode();

        if (invites.dungMa(code, Instant.now()) != 1) return "ma moi da duoc su dung hoac het han";
        if (residents.ganUserIdNeuTrong(r.getId(), userId) != 1) {
            invites.traMa(code);
            return "ho so trong ma moi da co tai khoan";
        }
        Resident daGan = residents.findById(r.getId()).orElseThrow();
        // billing mirror cu dan theo userId — can biet ho so nay vua co tai khoan.
        outbox.record(ResidentEvent.updated(daGan));
        if (chuHoUserId != null) {
            notifications.save(new ResidentNotification("PERSONAL", chuHoUserId, null,
                    "Thành viên đã tạo tài khoản",
                    ten + " (căn " + can + ") đã tạo tài khoản bằng mã mời. Nếu đây không phải người nhà, hãy liên hệ ban quản lý.",
                    "HO_GIA_DINH"));
        }
        log.info("Tai khoan {} lien ket ho so {} qua ma moi", userId, r.getId());
        return null;
    }

    private static String sinhMa() {
        StringBuilder sb = new StringBuilder(DO_DAI_MA);
        for (int i = 0; i < DO_DAI_MA; i++) {
            sb.append(CODE_ALPHABET.charAt(RANDOM.nextInt(CODE_ALPHABET.length())));
        }
        return sb.toString();
    }
}
