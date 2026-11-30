package vn.edu.srp.residence.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import vn.edu.srp.residence.entity.Apartment;

public interface ApartmentRepository extends JpaRepository<Apartment, UUID> {

    Page<Apartment> findAllBy(Pageable pageable);

    boolean existsByCode(String code);

    Optional<Apartment> findByCode(String code);

    /**
     * Doc co KHOA HANG, dung cho syncStatus. Duoi READ COMMITTED, doc-roi-dem khong
     * khoa co the chay xen voi mot giao dich khac dang doi cu dan cua CUNG can ho, khien ca
     * hai deu thay snapshot cu va cung ket luan sai "khong doi" — mat mot lan dong bo. Khoa
     * phai lay TRUOC khi dem, khong phai sau.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Apartment a where a.code = :code")
    Optional<Apartment> findByCodeForUpdate(@Param("code") String code);
}
