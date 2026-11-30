package vn.edu.srp.access.service;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import vn.edu.srp.access.dto.InsideVisitor;
import vn.edu.srp.access.dto.ScanResult;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import vn.edu.srp.access.entity.AccessEvent;
import vn.edu.srp.access.repository.AccessEventRepository;
import vn.edu.srp.access.entity.VisitorRead;
import vn.edu.srp.access.repository.VisitorReadRepository;

/**
 * Logic quet cong (spec 2026-10-02 muc 4.4): chuan hoa ma, kiem dung THU TU bang 4.3, bao ly do cu the
 * DAU TIEN gap. Moi lan tu choi (tru truong hop thua cuoc trong race, xem duoi) deu ghi lai
 * mot access_event — ma bi thu nhieu lan la tin hieu an ninh, khong duoc vut.
 * Chieu OUT KHONG kiem huy/duyet/han: khach da o trong toa thi luon phai ra duoc.
 *
 * <p>Buoc kiem "da dung chua" (thu tu 5) o day CHI de tra thong diep tieng Viet tu te. Chot
 * that la partial unique index o V5__khach_vao_mot_lan.sql: kiem-roi-ghi la mot cua so
 * doc-roi-ghi, hai bao ve quet cung ma cung luc van co the cung lot qua kiem tra nay truoc
 * khi ai kip ghi. Luc do INSERT thua se bi Postgres chan bang DataIntegrityViolationException,
 * bat lai ben duoi va doi thanh cung mot ket qua tu choi thay vi loi 500.
 */
@Service
public class ScanService {

    private final VisitorReadRepository visitors;
    private final AccessEventRepository events;
    private final AlertService alerts;

    ScanService(VisitorReadRepository visitors, AccessEventRepository events, AlertService alerts) {
        this.visitors = visitors;
        this.events = events;
        this.alerts = alerts;
    }

    /** GET /security/gate/inside — overdue suy ra luc doc, khong luu. */
    public List<InsideVisitor> inside() {
        Instant now = Instant.now();
        return events.findInside().stream()
                .map(r -> new InsideVisitor(r.code(), r.fullName(), r.apartmentCode(), r.enteredAt(),
                        r.validTo(), r.validTo() != null && now.isAfter(r.validTo()), r.quaDem()))
                .toList();
    }

    public ScanResult scan(String rawCode, String direction, String gate, UUID guardId) {
        String code = normalize(rawCode);

        if (code.isEmpty()) {
            return refuseAndRecord(code, null, direction, gate, guardId, "thieu ma");
        }

        VisitorRead visitor = visitors.findById(code).orElse(null);
        if (visitor == null) {
            return refuseAndRecord(code, null, direction, gate, guardId, "khong tim thay ma");
        }

        String refusal = "OUT".equals(direction) ? checkOut(code) : checkIn(code, visitor);
        if (refusal != null) {
            return refuseAndRecord(code, visitor, direction, gate, guardId, refusal);
        }

        try {
            events.saveAndFlush(AccessEvent.allow(code, visitor.getFullName(), visitor.getApartmentCode(),
                    direction, gate, guardId));
            return ScanResult.allow(visitor.getFullName(), visitor.getApartmentCode());
        } catch (DataIntegrityViolationException e) {
            // Luong kia vua thang cuoc giua hai lan kiem cua ta. Khong phai loi he thong —
            // day dung la dieu index sinh ra de chan. KHONG ghi them access_event tu choi o
            // day: INSERT vua that bai lam transaction hien tai (neu co) bi Postgres coi la
            // aborted, ghi tiep trong cung transaction chi nem tiep loi khac. Ban ghi ALLOWED
            // cua luong thang van la dau vet duy nhat can co cho lan quet nay.
            return ScanResult.refuse(alreadyDoneReason(direction), visitor.getFullName(), visitor.getApartmentCode());
        }
    }

    /** Thu tu IN o spec 2026-10-02 muc 4.4 — ly do DAU TIEN gap la ly do tra ve. */
    private String checkIn(String code, VisitorRead visitor) {
        switch (visitor.getStatus()) {
            case "DA_HUY" -> { return "luot tham da bi huy"; }
            case "CHO_DUYET" -> { return "chua duoc duyet"; }
            case "TU_CHOI" -> { return "luot tham da bi tu choi"; }
            default -> { }
        }
        Instant now = Instant.now();
        if (now.isBefore(visitor.getValidFrom())) return "chua toi gio hen";
        if (now.isAfter(visitor.getValidTo())) return "ma da het han";
        // Kiem phong thu; chot that la partial unique index access_khach_vao_mot_lan (V5).
        if (alreadyAllowed(code, "IN")) return alreadyDoneReason("IN");
        return null;
    }

    /**
     * Chieu OUT: chi can DA VAO va CHUA RA. Khong kiem huy, duyet hay han — khach o qua gio,
     * hoac luot bi huy khi khach dang trong toa, van phai ra duoc; neu khong danh sach "dang
     * trong toa" ket vinh vien.
     */
    private String checkOut(String code) {
        if (!alreadyAllowed(code, "IN")) return "chua co luot vao";
        // Kiem phong thu; chot that la partial unique index access_khach_ra_mot_lan (V5).
        if (alreadyAllowed(code, "OUT")) return alreadyDoneReason("OUT");
        return null;
    }

    private boolean alreadyAllowed(String code, String direction) {
        return events.existsByIdentifierAndDirectionAndDecisionAndAccessMethod(
                code, direction, AccessEvent.DECISION_ALLOWED, AccessEvent.ACCESS_METHOD_GATE_SCAN);
    }

    private static String alreadyDoneReason(String direction) {
        return "OUT".equals(direction) ? "da ghi ra roi" : "ma da duoc su dung";
    }

    private ScanResult refuseAndRecord(String code, VisitorRead visitor, String direction, String gate,
                                       UUID guardId, String reason) {
        String fullName = visitor == null ? null : visitor.getFullName();
        String apartmentCode = visitor == null ? null : visitor.getApartmentCode();
        AccessEvent saved = events.saveAndFlush(AccessEvent.refuse(code, fullName, apartmentCode, direction, gate, guardId, reason));
        alerts.tuEventAnToan(saved);
        return ScanResult.refuse(reason, fullName, apartmentCode);
    }

    /** Bao ve go dung thu nhin thay tren man hinh khach (co dau gach) ma khong chuan hoa
     *  thi nhan "khong tim thay ma" va khong bao gio doan ra vi sao. */
    private static String normalize(String code) {
        return code == null ? "" : code.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
    }
}
