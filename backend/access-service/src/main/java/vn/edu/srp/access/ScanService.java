package vn.edu.srp.access;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import vn.edu.srp.access.dto.ScanResult;

import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

/**
 * Logic quet cong (spec muc 4.3): chuan hoa ma, kiem dung THU TU bang 4.3, bao ly do cu the
 * DAU TIEN gap. Moi lan tu choi (tru truong hop thua cuoc trong race, xem duoi) deu ghi lai
 * mot access_event — ma bi thu nhieu lan la tin hieu an ninh, khong duoc vut.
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

    ScanService(VisitorReadRepository visitors, AccessEventRepository events) {
        this.visitors = visitors;
        this.events = events;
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
        if ("DA_HUY".equals(visitor.getStatus())) {
            return refuseAndRecord(code, visitor, direction, gate, guardId, "luot tham da bi huy");
        }

        Instant now = Instant.now();
        if (now.isBefore(visitor.getValidFrom())) {
            return refuseAndRecord(code, visitor, direction, gate, guardId, "chua toi gio hen");
        }
        if (now.isAfter(visitor.getValidTo())) {
            return refuseAndRecord(code, visitor, direction, gate, guardId, "ma da het han");
        }

        // Kiem phong thu theo TUNG HUONG rieng, dung khop voi hai index rieng cua V5 (mot cho
        // IN, mot cho OUT): mot ma vao mot lan VA ra mot lan, khong phai chi "dung mot lan"
        // chung cho ca hai chieu.
        if (events.existsByIdentifierAndDirectionAndDecisionAndAccessMethod(
                code, direction, AccessEvent.DECISION_ALLOWED, AccessEvent.ACCESS_METHOD_GATE_SCAN)) {
            return refuseAndRecord(code, visitor, direction, gate, guardId, "ma da duoc su dung");
        }

        try {
            events.saveAndFlush(AccessEvent.allow(code, visitor.getFullName(), visitor.getApartmentCode(),
                    direction, gate, guardId));
            return ScanResult.allow();
        } catch (DataIntegrityViolationException e) {
            // Luong kia vua thang cuoc giua hai lan kiem cua ta. Khong phai loi he thong —
            // day dung la dieu index sinh ra de chan. KHONG ghi them access_event tu choi o
            // day: INSERT vua that bai lam transaction hien tai (neu co) bi Postgres coi la
            // aborted, ghi tiep trong cung transaction chi nem tiep loi khac. Ban ghi ALLOWED
            // cua luong thang van la dau vet duy nhat can co cho lan quet nay.
            return ScanResult.refuse("ma da duoc su dung");
        }
    }

    private ScanResult refuseAndRecord(String code, VisitorRead visitor, String direction, String gate,
                                       UUID guardId, String reason) {
        events.saveAndFlush(AccessEvent.refuse(code,
                visitor == null ? null : visitor.getFullName(),
                visitor == null ? null : visitor.getApartmentCode(),
                direction, gate, guardId, reason));
        return ScanResult.refuse(reason);
    }

    /** Bao ve go dung thu nhin thay tren man hinh khach (co dau gach) ma khong chuan hoa
     *  thi nhan "khong tim thay ma" va khong bao gio doan ra vi sao. */
    private static String normalize(String code) {
        return code == null ? "" : code.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
    }
}
