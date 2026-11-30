package vn.edu.srp.access.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import vn.edu.srp.access.entity.DiemKiemTra;

public interface DiemKiemTraRepository extends JpaRepository<DiemKiemTra, UUID> {
    List<DiemKiemTra> findByKhuVucIdOrderByThuTuAscTenAsc(UUID khuVucId);
    List<DiemKiemTra> findByKhuVucIdIn(Collection<UUID> khuVucIds);
    long countByKhuVucIdAndDangDungTrue(UUID khuVucId);
    boolean existsByKhuVucIdAndTenIgnoreCase(UUID khuVucId, String ten);
    boolean existsByKhuVucIdAndTenIgnoreCaseAndIdNot(UUID khuVucId, String ten, UUID id);
}
