package vn.edu.srp.access.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import vn.edu.srp.access.dto.InsideRow;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import vn.edu.srp.access.entity.AccessEvent;
import vn.edu.srp.access.service.AccessRetentionService;
import vn.edu.srp.access.service.AccessSecurityService;
import vn.edu.srp.access.service.FaceScanService;
import vn.edu.srp.access.service.ScanService;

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

    /** Dem luot ra/vao theo chieu va quyet dinh, tu moc thoi gian (dau ngay) tro di. */
    long countByDirectionAndDecisionAndOccurredAtGreaterThanEqual(String direction, String decision, Instant from);

    /** Mo cua tay chi la thao tac thiet bi, khong phai mot nguoi da vao toa. */
    long countByDirectionAndDecisionAndAccessMethodNotAndOccurredAtGreaterThanEqual(
            String direction, String decision, String accessMethod, Instant from);

    /** Bang dieu khien va danh sach su kien cua AccessSecurityService. */
    List<AccessEvent> findTop100ByOrderByOccurredAtDesc();

    /**
     * Loc theo khoang thoi gian [tu, den] va chieu ('' = moi chieu) va mau LIKE da escape bang '!' ('%%' = moi dong), moi nhat truoc; nguoi goi
     * truyen Pageable.ofSize(100). Dung gia tri mac dinh thay vi tham so null de Postgres
     * khong phai doan kieu.
     */
    @Query("select e from AccessEvent e where e.occurredAt >= :tu and e.occurredAt <= :den "
         + "and (:chieu = '' or e.direction = :chieu) and (:qd = '' or e.decision = :qd) "
         + "and (:pt = '' or e.accessMethod = :pt) and (:cong = '' or e.gate = :cong) "
         + "and (lower(e.subjectName) like :mau escape '!' or lower(e.identifier) like :mau escape '!' "
         + "or replace(replace(replace(lower(e.identifier), ' ', ''), '.', ''), '-', '') like :bienSo escape '!' "
         + "or lower(coalesce(e.apartmentCode, '')) like :mau escape '!') order by e.occurredAt desc")
    List<AccessEvent> locTheoKhoang(@Param("tu") Instant tu, @Param("den") Instant den,
                                    @Param("chieu") String chieu, @Param("qd") String quyetDinh,
                                    @Param("pt") String phuongThuc, @Param("mau") String mau,
                                    @Param("bienSo") String bienSo, @Param("cong") String cong,
                                    org.springframework.data.domain.Pageable pageable);

    /**
     * Xoa nhat ky ra vao qua han luu tru. Tra ve so dong da xoa.
     *
     * <p>XOA MOI access_method: FACE_SCAN, GATE_SCAN, luong verify cua bao ve — han luu
     * tru la mot chinh sach cua ca bang, khong rieng luong nao.
     *
     * <p>{@code <} chu khong phai {@code <=}: dong dung bang moc van con trong han. Sai
     * dau o day la xoa mat du lieu con han, khong bao gio lay lai duoc.
     *
     * <p>Mot cau DELETE ... WHERE duy nhat, khong tai len roi xoa tung dong: sau vai thang
     * bang nay co the co hang tram nghin dong. Co san idx_access_event_occurred_at (V2).
     */
    @Modifying
    @Query("delete from AccessEvent e where e.occurredAt < :moc")
    int xoaCuHon(@Param("moc") Instant moc);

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
     * viec ghi lap dong DENIED da co cua so chong lap trong FaceScanService chan.
     *
     * <p>Tra QUYET DINH chu khong phai boolean: da co roi thi tra lai dung quyet dinh do
     * cho kiosk, khoi ghi them dong nao.
     *
     * <p>Chi dem dong FACE_SCAN: bang nay dung chung voi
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

    /**
     * Khach DANG TRONG TOA: co IN ALLOWED qua cong, chua co OUT ALLOWED. Chi dem GATE_SCAN —
     * luong verify va FACE_SCAN co quy tac ghi rieng tren cung bang.
     *
     * <p>Han che da biet: AccessRetentionService xoa access_event qua 30 ngay, nen mot luot
     * quen ghi ra lau hon the se roi khoi danh sach nay.
     */
    @Query("""
            select new vn.edu.srp.access.dto.InsideRow(e.identifier, e.subjectName, e.apartmentCode,
                   e.occurredAt, v.validTo, coalesce(v.overnight, false))
            from AccessEvent e left join VisitorRead v on v.code = e.identifier
            where e.accessMethod = 'GATE_SCAN' and e.direction = 'IN' and e.decision = 'ALLOWED'
              and not exists (select 1 from AccessEvent o
                              where o.identifier = e.identifier and o.accessMethod = 'GATE_SCAN'
                                and o.direction = 'OUT' and o.decision = 'ALLOWED')
            order by e.occurredAt
            """)
    List<InsideRow> findInside();
}
