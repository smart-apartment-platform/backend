package vn.edu.srp.residence.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;
import vn.edu.srp.common.outbox.OutboxRecorder;
import vn.edu.srp.residence.dto.FaceEnrollResult;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import vn.edu.srp.residence.exception.ApiException;
import vn.edu.srp.residence.entity.Household;
import vn.edu.srp.residence.entity.HouseholdMember;
import vn.edu.srp.residence.dto.HouseholdPortalDto;
import vn.edu.srp.residence.repository.HouseholdRepository;
import vn.edu.srp.residence.entity.Resident;
import vn.edu.srp.residence.event.ResidentEvent;
import vn.edu.srp.residence.repository.ResidentRepository;

/**
 * So ho phia cu dan. "Chu ho" = cu dan dang dang nhap co is_head trong household APPROVED
 * moi nhat cua can minh (cung cach ResidentPortalService.apartment() chon household).
 *
 * <p>Thanh vien dich ngoai household do -> 404 (khong tiet lo co ton tai hay khong).
 */
@Service
public class HouseholdPortalService {

    private static final Logger log = LoggerFactory.getLogger(HouseholdPortalService.class);
    private static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");
    static final Set<String> QUAN_HE_HOP_LE = Set.of(
            "SPOUSE", "CHILD", "PARENT", "SIBLING", "GRANDPARENT", "GRANDCHILD", "RELATIVE", "TENANT", "OTHER");

    private final ResidentRepository residents;
    private final HouseholdRepository households;
    private final FaceEnrollService faces;
    private final OutboxRecorder outbox;
    private final TransactionTemplate docNhanh;

    HouseholdPortalService(ResidentRepository residents, HouseholdRepository households, FaceEnrollService faces,
                           OutboxRecorder outbox, PlatformTransactionManager tx) {
        this.residents = residents;
        this.households = households;
        this.faces = faces;
        this.outbox = outbox;
        this.docNhanh = new TransactionTemplate(tx);
        this.docNhanh.setReadOnly(true);
    }

    record NguCanh(Resident toi, Household ho, boolean laChuHo) {}

    private NguCanh nguCanh(UUID userId) {
        return nguCanh(residents, households, userId);
    }

    /** Dung chung voi HouseholdInviteService. Can chay trong transaction (members lazy). */
    static NguCanh nguCanh(ResidentRepository residents, HouseholdRepository households, UUID userId) {
        Resident toi = residents.findByUserId(userId).orElseThrow(() -> new ApiException(
                HttpStatus.NOT_FOUND, "Chua co ho so cu dan lien ket voi tai khoan nay"));
        // Da chuyen di thi mat moi quyen voi so ho, ke ca khi dong household chua duoc sua.
        if (!"ACTIVE".equals(toi.getStatus())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "ho so cu dan khong con hoat dong");
        }
        Household ho = households.findFirstByApartmentCodeAndStatusOrderByCreatedAtDesc(toi.getApartmentCode(), "APPROVED")
                .orElse(null);
        boolean laChuHo = ho != null && ho.getMembers().stream()
                .anyMatch(m -> m.isHead() && toi.getId().equals(m.getResidentId()));
        return new NguCanh(toi, ho, laChuHo);
    }

    private static void canChuHo(NguCanh c) {
        if (!c.laChuHo()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "chi chu ho moi duoc thuc hien thao tac nay");
        }
    }

    static HouseholdMember thanhVien(NguCanh c, UUID memberId) {
        if (c.ho() == null) throw new ApiException(HttpStatus.NOT_FOUND, "khong tim thay thanh vien");
        return c.ho().getMembers().stream().filter(m -> m.getId().equals(memberId)).findFirst()
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay thanh vien"));
    }

    private Resident hoSoCua(HouseholdMember m) {
        if (m.getResidentId() == null) {
            throw new ApiException(HttpStatus.CONFLICT, "thanh vien chua co ho so cu dan, lien he ban quan ly");
        }
        return residents.findById(m.getResidentId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay thanh vien"));
    }

    @Transactional(readOnly = true)
    public HouseholdPortalDto.View xem(UUID userId) {
        NguCanh c = nguCanh(userId);
        if (c.ho() == null) return new HouseholdPortalDto.View(c.toi().getApartmentCode(), false, List.of());
        List<UUID> ids = c.ho().getMembers().stream().map(HouseholdMember::getResidentId).filter(Objects::nonNull).toList();
        Map<UUID, Resident> hoSo = residents.findAllById(ids).stream()
                .collect(Collectors.toMap(Resident::getId, Function.identity()));
        List<HouseholdPortalDto.Member> members = c.ho().getMembers().stream()
                .map(m -> toMember(m, hoSo.get(m.getResidentId()), c.toi())).toList();
        return new HouseholdPortalDto.View(c.toi().getApartmentCode(), c.laChuHo(), members);
    }

    private static HouseholdPortalDto.Member toMember(HouseholdMember m, Resident r, Resident toi) {
        return new HouseholdPortalDto.Member(m.getId(), m.getResidentId(), m.getFullName(), m.getRelation(), m.getDob(),
                m.isHead(), toi.getId().equals(m.getResidentId()),
                r != null && r.getUserId() != null, r == null ? 0 : r.getFaceEnrolledCount());
    }

    @Transactional
    public HouseholdPortalDto.Member themThanhVien(UUID userId, HouseholdPortalDto.AddMemberRequest req) {
        NguCanh c = nguCanh(userId);
        canChuHo(c);
        if (!QUAN_HE_HOP_LE.contains(req.relation())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "quan he khong hop le: " + req.relation());
        }
        if (!Set.of("MALE", "FEMALE").contains(req.gender())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "gioi tinh khong hop le: " + req.gender());
        }
        String idCard = trongThanhNull(req.idCard());
        if (idCard != null && residents.existsByIdCard(idCard)) {
            throw new ApiException(HttpStatus.CONFLICT, "CCCD nay da co trong danh ba");
        }
        String phone = trongThanhNull(req.phone());
        Resident toi = c.toi();
        Resident r = new Resident(req.fullName().trim(), toi.getBlock(), toi.getApartmentCode(), phone, null,
                idCard, req.gender(), "ACTIVE", LocalDate.now(VN), null);
        r.setDateOfBirth(req.dob());
        try {
            r = residents.saveAndFlush(r);
        } catch (org.springframework.dao.DataIntegrityViolationException e) {
            // Hai request cung CCCD cung luc: existsByIdCard o tren deu qua, partial unique chan.
            throw new ApiException(HttpStatus.CONFLICT, "CCCD nay da co trong danh ba");
        }
        outbox.record(ResidentEvent.created(r));

        HouseholdMember m = new HouseholdMember(r.getFullName(), false, req.relation(), req.dob(), phone, null);
        m.setResidentId(r.getId());
        c.ho().addMember(m);
        households.save(c.ho());
        return toMember(m, r, toi);
    }

    /**
     * Thu tu co y: xoa vector o ai-service TRUOC. ai-service loi -> 503, DB chua doi gi
     * (transaction rollback). Neu doi DB truoc ma ai-service loi thi nguoi da bi loai van
     * mo cua duoc bang khuon mat — access chi dua vao vector.
     */
    @Transactional
    public void xoaThanhVien(UUID userId, UUID memberId) {
        NguCanh c = nguCanh(userId);
        canChuHo(c);
        HouseholdMember m = thanhVien(c, memberId);
        if (m.isHead() || c.toi().getId().equals(m.getResidentId())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "khong the xoa chu ho khoi so ho");
        }
        Resident r = m.getResidentId() == null ? null : residents.findById(m.getResidentId()).orElse(null);
        if (r != null && r.getUserId() != null) {
            throw new ApiException(HttpStatus.CONFLICT, "thanh vien co tai khoan, lien he ban quan ly");
        }
        if (r != null) loaiKhoiSoHo(r);
        c.ho().getMembers().remove(m);
        households.save(c.ho());
        log.info("Chu ho {} loai thanh vien {} (ho so {})", userId, memberId, m.getResidentId());
    }

    /**
     * Ho so khong tai khoan bi loai khoi so ho (chu ho xoa, hoac ban quan ly sua so ho):
     * xoa vector truoc (loi -> 503), roi MOVED_OUT + bo co khuon mat. Ben goi o trong
     * transaction de loi ai-service khong de lai thay doi nao.
     */
    public void loaiKhoiSoHo(Resident r) {
        if (r.getFaceEnrolledCount() > 0) {
            faces.xoaEmbedding(r.getId());
        } else {
            // DB ghi chua dang ky mat: van don vector phong khi lech (ai-service luu xong ma DB
            // rollback), nhung ai-service chet thi KHONG duoc chan viec xoa nguoi khoi so ho.
            try {
                faces.xoaEmbedding(r.getId());
            } catch (ApiException e) {
                log.warn("Bo qua xoa vector ho so {} (chua dang ky mat): {}", r.getId(), e.getMessage());
            }
        }
        boolean dangO = !"MOVED_OUT".equals(r.getStatus());
        r.setStatus("MOVED_OUT");
        r.setFaceEnrolled(0, null);
        residents.save(r);
        if (dangO) outbox.record(ResidentEvent.deactivated(r));
    }

    // --- khuon mat thanh vien -------------------------------------------------
    // Xac minh quyen trong mot transaction ngan, goi ai-service NGOAI transaction
    // (cung ly do FaceEnrollService.dangKy khong @Transactional).

    /** Chu ho, hoac chinh thanh vien (resident.userId = X-User-Id). */
    private Resident hoSoDuocQuyen(UUID userId, UUID memberId) {
        return docNhanh.execute(s -> {
            NguCanh c = nguCanh(userId);
            Resident r = hoSoCua(thanhVien(c, memberId));
            if (!c.laChuHo() && !userId.equals(r.getUserId())) {
                throw new ApiException(HttpStatus.FORBIDDEN, "chi chu ho hoac chinh thanh vien moi duoc thao tac");
            }
            return r;
        });
    }

    public FaceEnrollResult demKhuonMat(UUID userId, UUID memberId) {
        return faces.dem(hoSoDuocQuyen(userId, memberId));
    }

    public FaceEnrollResult dangKyKhuonMat(UUID userId, UUID memberId, List<MultipartFile> anh, Boolean dongY) {
        return dangKyKhuonMatPolicy(userId, memberId, anh, dongY, false);
    }

    public FaceEnrollResult dangKyKhuonMatStrict(UUID userId, UUID memberId, List<MultipartFile> anh, Boolean dongY) {
        return dangKyKhuonMatPolicy(userId, memberId, anh, dongY, true);
    }

    private FaceEnrollResult dangKyKhuonMatPolicy(UUID userId, UUID memberId, List<MultipartFile> anh, Boolean dongY, boolean strict) {
        if (!Boolean.TRUE.equals(dongY)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "can xac nhan da duoc thanh vien dong y (dongY=true)");
        }
        Resident r = hoSoDuocQuyen(userId, memberId);
        // Ghi cung lan save cua dangKy: ai-service tu choi thi khong luu dong y.
        r.setFaceConsentAt(Instant.now());
        return strict ? faces.dangKyStrict(r, anh, userId) : faces.dangKy(r, anh, userId);
    }

    public int xoaKhuonMat(UUID userId, UUID memberId) {
        return faces.xoa(hoSoDuocQuyen(userId, memberId));
    }

    public Map<String, Object> kiemTraAnh(UUID userId, UUID memberId, MultipartFile anh) {
        hoSoDuocQuyen(userId, memberId);
        return faces.kiemTraAnh(anh);
    }

    public Map<String, Object> kiemTraAnhStrict(UUID userId, UUID memberId, MultipartFile anh) {
        hoSoDuocQuyen(userId, memberId);
        return faces.kiemTraAnhStrict(anh);
    }

    private static String trongThanhNull(String v) {
        return v == null || v.isBlank() ? null : v.trim();
    }
}
