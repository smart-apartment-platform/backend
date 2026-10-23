package vn.edu.srp.residence;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.common.outbox.OutboxRecorder;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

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
    private final OutboxRecorder outbox;

    HouseholdInviteService(HouseholdInviteRepository invites, ResidentRepository residents,
                           HouseholdRepository households, OutboxRecorder outbox) {
        this.invites = invites;
        this.residents = residents;
        this.households = households;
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
     */
    @Transactional
    public String lienKet(String maTho, UUID userId) {
        String code = maTho == null ? "" : maTho.trim().toUpperCase(Locale.ROOT);
        HouseholdInvite moi = invites.findById(code).orElse(null);
        if (moi == null) return "ma moi khong ton tai";
        if (moi.getUsedAt() != null) return "ma moi da duoc su dung";
        if (!moi.getExpiresAt().isAfter(Instant.now())) return "ma moi da het han";
        Resident r = residents.findById(moi.getResidentId()).orElse(null);
        if (r == null || !"ACTIVE".equals(r.getStatus())) return "ho so trong ma moi khong con hoat dong";
        if (r.getUserId() != null) return "ho so trong ma moi da co tai khoan";
        if (residents.findByUserId(userId).isPresent()) return "tai khoan da lien ket ho so khac";

        r.setUserId(userId);
        residents.save(r);
        moi.markUsed(Instant.now());
        invites.save(moi);
        // billing mirror cu dan theo userId — can biet ho so nay vua co tai khoan.
        outbox.record(ResidentEvent.updated(r));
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
