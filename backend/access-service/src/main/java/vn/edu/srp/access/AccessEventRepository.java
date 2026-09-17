package vn.edu.srp.access;

import org.springframework.data.jpa.repository.JpaRepository;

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
}
