package vn.edu.srp.residence;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ResidentRepository extends JpaRepository<Resident, UUID> {

    Page<Resident> findAllBy(Pageable pageable);

    /** Khong phan trang — dung de suy ra nguoi o cua can ho, luon can toan bo. */
    List<Resident> findAllByStatus(String status);

    long countByApartmentCodeAndStatus(String apartmentCode, String status);

    List<Resident> findAllByApartmentCodeAndStatus(String apartmentCode, String status);

    Optional<Resident> findByIdCard(String idCard);

    boolean existsByIdCard(String idCard);

    /** Tim ban ghi cu dan theo tai khoan dang nhap (lien ket qua V5__resident_user_link.sql). */
    Optional<Resident> findByUserId(UUID userId);
}
