package vn.edu.srp.access.service;

import org.springframework.stereotype.Component;

import java.util.Optional;
import vn.edu.srp.access.entity.AccessEvent;

/**
 * Event DENIED nao thanh canh bao, loai gi (spec 2026-10-06 muc 3). Ham thuan, khong cham DB.
 *
 * <p>Chi nhanh xac nhan khuon mat (/face/confirm) la BAO VE TU QUYET — event FACE_SCAN co
 * operator_id. Xac minh tay (/access-events/verify) cung co operator_id nhung DENIED o do
 * do he thong tra cuu ra, nen van canh bao.
 */
@Component
public class AlertClassifier {

    public record PhanLoai(String loai, String mucDo) { }

    static final PhanLoai NGUOI_LA = new PhanLoai("NGUOI_LA", "CAO");
    /** Gio anh/man hinh truoc camera: co y gia mao, du la mat cu dan that. */
    static final PhanLoai ANH_GIA = new PhanLoai("ANH_GIA", "CAO");
    static final PhanLoai XE_CHUA_DANG_KY = new PhanLoai("XE_CHUA_DANG_KY", "TRUNG_BINH");
    static final PhanLoai KHONG_DU_QUYEN = new PhanLoai("KHONG_DU_QUYEN", "TRUNG_BINH");

    public Optional<PhanLoai> phanLoai(AccessEvent e) {
        if (!AccessEvent.DECISION_DENIED.equals(e.getDecision())) return Optional.empty();

        if (AccessEvent.ACCESS_METHOD_FACE_SCAN.equals(e.getAccessMethod())) {
            if (e.getOperatorId() != null) return Optional.empty();
            if (e.getNote() != null && e.getNote().startsWith(FaceDecision.LY_DO_NGHI_NGO_ANH_GIA)) {
                return Optional.of(ANH_GIA);
            }
            return Optional.of(AccessEvent.IDENTIFIER_UNKNOWN.equals(e.getIdentifier()) ? NGUOI_LA : KHONG_DU_QUYEN);
        }
        if (AccessEvent.ACCESS_METHOD_GATE_SCAN.equals(e.getAccessMethod())) return Optional.of(KHONG_DU_QUYEN);
        if ("VEHICLE".equals(e.getSubjectType())) return Optional.of(XE_CHUA_DANG_KY);
        if ("RESIDENT".equals(e.getSubjectType())) return Optional.of(KHONG_DU_QUYEN);
        return Optional.empty();
    }
}
