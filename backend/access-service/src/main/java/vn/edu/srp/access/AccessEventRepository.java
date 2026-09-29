package vn.edu.srp.access;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface AccessEventRepository extends JpaRepository<AccessEvent, UUID> {

    /**
     * Kiem phong thu o ScanService (spec 4.3, buoc 5) — chot that la partial unique index.
     *
     * <p>Phai loc ca accessMethod: bang nay dung chung voi luong verify cua
     * AccessSecurityService, ma luong do cung ghi ALLOWED cho khach. Dieu kien o day phai
     * khop DUNG voi menh de WHERE cua index o V5__khach_vao_mot_lan.sql, neu khong thi
     * kiem mot dang va chan mot neo.
     */
    boolean existsByIdentifierAndDirectionAndDecisionAndAccessMethod(
            String identifier, String direction, String decision, String accessMethod);

    /** Dung de tra vet: mot ma bi tu choi nhieu lan van phai xem lai duoc lich su. */
    List<AccessEvent> findByIdentifier(String identifier);

    /** Bang dieu khien va danh sach su kien cua AccessSecurityService. */
    List<AccessEvent> findTop100ByOrderByOccurredAtDesc();

    /**
     * Da co dong FACE_SCAN giong het trong cua so chua?
     *
     * <p>Kiosk ban ~2 khung/giay nen mot nguoi dung 10 giay sinh khoang 20 dong
     * giong het nhau. Loc theo ca bon: ma, cong, chieu, va KET QUA — doi ket qua
     * (vd tu DENIED sang ALLOWED) la mot su kien that, phai ghi.
     *
     * <p>Chi dem dong FACE_SCAN: luong quet ma khach (GATE_SCAN) va luong verify
     * cua bao ve dung chung bang nay nhung co quy tac ghi rieng.
     */
    @Query("select count(e) > 0 from AccessEvent e "
         + "where e.accessMethod = 'FACE_SCAN' and e.identifier = :ma "
         + "and e.gate = :cong and e.direction = :chieu and e.decision = :ketQua "
         + "and e.occurredAt >= :tu")
    boolean daGhiGanDay(@Param("ma") String identifier, @Param("cong") String gate,
                        @Param("chieu") String direction, @Param("ketQua") String decision,
                        @Param("tu") Instant tu);
}
