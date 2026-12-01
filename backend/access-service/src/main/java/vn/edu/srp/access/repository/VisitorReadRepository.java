package vn.edu.srp.access.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import vn.edu.srp.access.entity.VisitorRead;

public interface VisitorReadRepository extends JpaRepository<VisitorRead, String> {

    /**
     * Doc co KHOA HANG cho ScanService: hai bao ve quet cung mot ma cung luc phai xep hang,
     * luong sau thay ket qua luong truoc da ghi. Thay cho hai partial unique index "mot ma mot
     * lan" cu (V5) — ma khach gio vao/ra nhieu lan nen index khong con dien ta duoc luat.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select v from VisitorRead v where v.code = :ma")
    Optional<VisitorRead> findByIdForUpdate(@Param("ma") String code);
}
