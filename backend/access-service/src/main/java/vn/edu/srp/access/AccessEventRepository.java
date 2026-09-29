package vn.edu.srp.access;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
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

    /**
     * Luot di qua nay DA DUOC DINH DOAT chua, va dinh doat ra sao?
     *
     * <p>Dung cho nhanh HOI_BAO_VE: da dinh doat roi thi thoi dung the hoi bao ve nua,
     * cu tra lai chinh quyet dinh do. Khong co buoc nay thi bao ve bam "Cho vao" xong,
     * cac khung hinh tiep theo cua dung nguoi do (kiosk ban ~2 khung/giay) lai dung the
     * moi — duyet xong the lai hien, khong bao gio dut.
     *
     * <p>DINH DOAT nghia la mot trong hai, va CHI hai:
     * <ul>
     *   <li>{@code decision = 'ALLOWED'} — da cho vao roi, du tu dong hay bao ve chot.</li>
     *   <li>{@code operatorId is not null} — bao ve da DICH THAN quyet, ke ca khi quyet
     *       la tu choi.</li>
     * </ul>
     *
     * <p>DENIED TU DONG (operatorId null) CO Y khong tinh. No chi co nghia "khoanh khac
     * nay may khong nhan ra", khong co nghia luot di qua da xong. Cu dan buoc toi, khung
     * dau nhoe vi dang di cho 0.12 -> DENIED tu dong; ho dung yen lai, cac khung sau cho
     * 0.47 va xung dang duoc hoi bao ve. Neu dong DENIED tu dong do chan luon thi nguoi
     * that bi chan cung 30 giay vi dung mot khung hinh xau, ma bao ve khong he duoc hoi.
     * operatorId chinh la thu phan biet may quyet voi nguoi quyet.
     *
     * <p>Viec nay khong mo lai lo ngap the: DENIED tu dong von khong dung the nao, con
     * viec ghi lap dong DENIED da co daGhiGanDay chan.
     *
     * <p>Tra QUYET DINH chu khong phai boolean: da co roi thi tra lai dung quyet dinh do
     * cho kiosk, khoi ghi them dong nao.
     *
     * <p>Van chi dem dong FACE_SCAN, cung ly do voi daGhiGanDay: bang nay dung chung voi
     * luong quet ma khach va luong verify cua bao ve, hai luong do co quy tac ghi rieng.
     *
     * <p>order by occurredAt desc limit 1: trong cua so co the co nhieu dong da dinh doat
     * (vd bao ve tu choi roi sau do cho vao), cai dung la cai MOI NHAT.
     */
    @Query("select e.decision from AccessEvent e "
         + "where e.accessMethod = 'FACE_SCAN' and e.identifier = :ma "
         + "and e.gate = :cong and e.direction = :chieu "
         + "and e.occurredAt >= :tu "
         + "and (e.decision = 'ALLOWED' or e.operatorId is not null) "
         + "order by e.occurredAt desc limit 1")
    Optional<String> ketQuaDaDinhDoat(@Param("ma") String identifier, @Param("cong") String gate,
                                      @Param("chieu") String direction, @Param("tu") Instant tu);
}
