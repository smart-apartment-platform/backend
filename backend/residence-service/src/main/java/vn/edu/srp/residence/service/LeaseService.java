package vn.edu.srp.residence.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import vn.edu.srp.residence.entity.Apartment;
import vn.edu.srp.residence.repository.ApartmentRepository;
import vn.edu.srp.residence.exception.ApiException;
import vn.edu.srp.residence.entity.Lease;
import vn.edu.srp.residence.dto.LeaseDto;
import vn.edu.srp.residence.repository.LeaseRepository;
import vn.edu.srp.residence.repository.ResidentRepository;

/**
 * Hop dong thue (P0-4). Chi ADMIN/MANAGER — gateway mo GET /residence/** cho RESIDENT nen phai kiem o day.
 *
 * <p>Trang thai luu khong tu chuyen sang ENDED: hop dong ACTIVE da qua end_date duoc HIEN THI la
 * ENDED khi doc (va loc theo trang thai hien thi). Van giu ACTIVE trong DB de con gia han duoc qua PUT.
 */
@Service
public class LeaseService {
    private static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final Set<String> TRANG_THAI = Set.of("ACTIVE", "ENDED", "TERMINATED");
    private static final int SAP_HET_HAN_NGAY = 30;

    private final LeaseRepository leases;
    private final ApartmentRepository apartments;
    private final ResidentRepository residents;

    LeaseService(LeaseRepository leases, ApartmentRepository apartments, ResidentRepository residents) {
        this.leases = leases; this.apartments = apartments; this.residents = residents;
    }

    @Transactional(readOnly = true)
    public List<LeaseDto.Lease> list(String roles, String status, String apartmentCode,
                                     Integer expiringWithinDays, String q) {
        kiemTraQuyen(roles);
        String st = blankToNull(status) == null ? null : status.trim().toUpperCase(Locale.ROOT);
        if (st != null && !TRANG_THAI.contains(st)) throw new ApiException(HttpStatus.BAD_REQUEST, "trang thai hop dong khong hop le");
        String code = blankToNull(apartmentCode);
        String kw = blankToNull(q) == null ? null : q.trim().toLowerCase(Locale.ROOT);
        LocalDate today = LocalDate.now(VN);
        return leases.findAllByOrderByEndDateAsc().stream()
                .map(l -> toDto(l, today))
                .filter(l -> st == null || st.equals(l.status()))
                .filter(l -> code == null || code.trim().equalsIgnoreCase(l.apartmentCode()))
                .filter(l -> expiringWithinDays == null
                        || ("ACTIVE".equals(l.status()) && l.daysLeft() >= 0 && l.daysLeft() <= expiringWithinDays))
                .filter(l -> kw == null || chua(l.tenantName(), kw) || chua(l.tenantPhone(), kw) || chua(l.apartmentCode(), kw))
                .toList();
    }

    @Transactional(readOnly = true)
    public LeaseDto.Lease get(String roles, UUID id) {
        kiemTraQuyen(roles);
        return toDto(find(id), LocalDate.now(VN));
    }

    @Transactional
    public LeaseDto.Lease create(String roles, LeaseDto.Upsert req) {
        kiemTraQuyen(roles);
        String code = kiemTra(req, null);
        Lease l = new Lease(code, req.tenantResidentId(), req.tenantName().trim(), blankToNull(req.tenantPhone()),
                req.startDate(), req.endDate(), req.monthlyRent(), req.deposit() == null ? 0 : req.deposit(),
                blankToNull(req.note()));
        return toDto(leases.save(l), LocalDate.now(VN));
    }

    @Transactional
    public LeaseDto.Lease update(String roles, UUID id, LeaseDto.Upsert req) {
        kiemTraQuyen(roles);
        Lease l = find(id);
        if (!"ACTIVE".equals(l.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "hop dong da ket thuc hoac da cham dut, khong sua duoc");
        }
        String code = kiemTra(req, id);
        l.update(code, req.tenantResidentId(), req.tenantName().trim(), blankToNull(req.tenantPhone()),
                req.startDate(), req.endDate(), req.monthlyRent(), req.deposit() == null ? 0 : req.deposit(),
                blankToNull(req.note()));
        return toDto(l, LocalDate.now(VN));
    }

    @Transactional
    public LeaseDto.Lease terminate(String roles, UUID id, LeaseDto.Terminate req) {
        kiemTraQuyen(roles);
        Lease l = find(id);
        if (!"ACTIVE".equals(l.getStatus())) throw new ApiException(HttpStatus.CONFLICT, "hop dong khong con hieu luc");
        if (req.terminatedAt().isBefore(l.getStartDate())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "ngay cham dut khong duoc truoc ngay bat dau");
        }
        l.terminate(req.terminatedAt(), req.note());
        return toDto(l, LocalDate.now(VN));
    }

    /** Kiem tra du lieu + chong thoi gian; tra ma can chuan. Khoa dong can ho de hai request dong thoi xep hang. */
    private String kiemTra(LeaseDto.Upsert req, UUID excludeId) {
        if (req.endDate().isBefore(req.startDate())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "ngay ket thuc phai tu ngay bat dau tro di");
        }
        if (req.tenantResidentId() != null && !residents.existsById(req.tenantResidentId())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "khong tim thay cu dan lien ket");
        }
        String code = apartments.findByCodeForUpdate(req.apartmentCode().trim())
                .map(Apartment::getCode)
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST,
                        "can ho " + req.apartmentCode().trim() + " khong co trong danh muc"));
        if (leases.existsActiveOverlap(code, req.startDate(), req.endDate(), excludeId)) {
            throw new ApiException(HttpStatus.CONFLICT, "can ho da co hop dong dang hieu luc trong khoang thoi gian nay");
        }
        return code;
    }

    private Lease find(UUID id) {
        return leases.findById(id).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay hop dong"));
    }

    static LeaseDto.Lease toDto(Lease l, LocalDate today) {
        long daysLeft = ChronoUnit.DAYS.between(today, l.getEndDate());
        String status = "ACTIVE".equals(l.getStatus()) && daysLeft < 0 ? "ENDED" : l.getStatus();
        boolean expiringSoon = "ACTIVE".equals(status) && daysLeft >= 0 && daysLeft <= SAP_HET_HAN_NGAY;
        return new LeaseDto.Lease(l.getId(), l.getApartmentCode(), l.getTenantResidentId(), l.getTenantName(),
                l.getTenantPhone(), l.getStartDate(), l.getEndDate(), l.getMonthlyRent(), l.getDeposit(), status,
                l.getTerminatedAt(), l.getNote(), daysLeft, expiringSoon);
    }

    private static void kiemTraQuyen(String xRoles) {
        if (xRoles != null) {
            for (String r : xRoles.split(",")) {
                String v = r.trim().toUpperCase(Locale.ROOT);
                if (v.equals("ADMIN") || v.equals("MANAGER")) return;
            }
        }
        throw new ApiException(HttpStatus.FORBIDDEN, "khong du quyen quan ly hop dong thue");
    }

    private static boolean chua(String v, String kw) { return v != null && v.toLowerCase(Locale.ROOT).contains(kw); }

    private static String blankToNull(String v) { return v == null || v.isBlank() ? null : v.trim(); }
}
