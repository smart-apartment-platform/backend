package vn.edu.srp.access.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.access.dto.InsideVisitor;
import vn.edu.srp.access.dto.ScanResult;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import vn.edu.srp.access.entity.AccessEvent;
import vn.edu.srp.access.repository.AccessEventRepository;
import vn.edu.srp.access.entity.VisitorRead;
import vn.edu.srp.access.repository.VisitorReadRepository;

/**
 * Logic quet cong (spec 2026-10-02 muc 4.4): chuan hoa ma, kiem dung THU TU bang 4.3, bao ly do cu the
 * DAU TIEN gap. Moi lan tu choi deu ghi lai mot access_event — ma bi thu nhieu lan la tin hieu an
 * ninh, khong duoc vut.
 *
 * <p>Ma khach VAO/RA LUAN PHIEN bao nhieu lan cung duoc trong thoi han cu dan dang ky: dang o
 * ngoai thi chi quet VAO duoc, dang trong toa thi chi quet RA duoc. Het han, bi huy hay bi tu
 * choi thi khong vao nua; nhung khach DANG trong toa van luon ghi RA duoc, neu khong danh sach
 * "dang trong toa" ket vinh vien.
 *
 * <p>Trang thai "trong/ngoai" doc tu lan quet duoc phep gan nhat. Doc-roi-ghi nay chay SAU khi
 * khoa hang visitor_read cua ma ({@link VisitorReadRepository#findByIdForUpdate}), nen hai bao
 * ve quet cung ma cung luc phai xep hang: luong sau thay lan ghi cua luong truoc va bi tu choi.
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

    @Transactional
    public ScanResult scan(String rawCode, String direction, String gate, UUID guardId) {
        String code = normalize(rawCode);

        if (code.isEmpty()) {
            return refuseAndRecord(code, null, direction, gate, guardId, "thieu ma");
        }

        VisitorRead visitor = visitors.findByIdForUpdate(code).orElse(null);
        if (visitor == null) {
            return refuseAndRecord(code, null, direction, gate, guardId, "khong tim thay ma");
        }

        Optional<String> lanTruoc = events.chieuDuocPhepGanNhat(code);
        String refusal = "OUT".equals(direction) ? checkOut(lanTruoc) : checkIn(visitor, lanTruoc);
        if (refusal != null) {
            return refuseAndRecord(code, visitor, direction, gate, guardId, refusal);
        }

        events.saveAndFlush(AccessEvent.allow(code, visitor.getFullName(), visitor.getApartmentCode(),
                direction, gate, guardId));
        return ScanResult.allow(visitor.getFullName(), visitor.getApartmentCode());
    }

    /** Thu tu IN o spec 2026-10-02 muc 4.4 — ly do DAU TIEN gap la ly do tra ve. */
    private String checkIn(VisitorRead visitor, Optional<String> lanTruoc) {
        switch (visitor.getStatus()) {
            case "DA_HUY" -> { return "luot tham da bi huy"; }
            case "CHO_DUYET" -> { return "chua duoc duyet"; }
            case "TU_CHOI" -> { return "luot tham da bi tu choi"; }
            default -> { }
        }
        Instant now = Instant.now();
        if (now.isBefore(visitor.getValidFrom())) return "chua toi gio hen";
        if (now.isAfter(visitor.getValidTo())) return "ma da het han";
        if (lanTruoc.filter("IN"::equals).isPresent()) return "khach dang o trong toa";
        return null;
    }

    /**
     * Chieu OUT: chi can DANG TRONG TOA (lan duoc phep gan nhat la IN). Khong kiem huy, duyet hay
     * han — khach o qua gio, hoac luot bi huy khi khach dang trong toa, van phai ra duoc.
     */
    private static String checkOut(Optional<String> lanTruoc) {
        if (lanTruoc.isEmpty()) return "chua co luot vao";
        if ("OUT".equals(lanTruoc.get())) return "da ghi ra roi";
        return null;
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
