package vn.edu.srp.access.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import vn.edu.srp.access.entity.PhanCong;

public interface PhanCongRepository extends JpaRepository<PhanCong, UUID> {
    List<PhanCong> findByNgayBetweenOrderByNgayAsc(LocalDate from, LocalDate to);
    List<PhanCong> findByKhuVucIdAndNgayBetween(UUID khuVucId, LocalDate from, LocalDate to);
    List<PhanCong> findByBaoVeIdAndNgayBetweenOrderByNgayAsc(UUID baoVeId, LocalDate from, LocalDate to);
    boolean existsByNgayAndCaTrucIdAndKhuVucIdAndBaoVeId(LocalDate ngay, UUID caTrucId, UUID khuVucId, UUID baoVeId);
    boolean existsByNgayAndCaTrucIdAndBaoVeId(LocalDate ngay, UUID caTrucId, UUID baoVeId);
    boolean existsByCaTrucId(UUID caTrucId);
}
