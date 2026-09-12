package vn.edu.srp.access;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface AccessEventRepository extends JpaRepository<AccessEvent, UUID> {

    /** Kiem phong thu o ScanService (spec 4.3, buoc 5) — chot that la partial unique index. */
    boolean existsByVisitorCodeAndDirectionAndResult(String visitorCode, String direction, String result);

    /** Dung de tra vet: mot ma bi tu choi nhieu lan van phai xem lai duoc lich su. */
    List<AccessEvent> findByVisitorCode(String visitorCode);
}
