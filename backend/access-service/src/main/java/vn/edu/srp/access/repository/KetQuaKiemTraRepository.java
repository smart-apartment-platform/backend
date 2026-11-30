package vn.edu.srp.access.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import vn.edu.srp.access.entity.KetQuaKiemTra;

public interface KetQuaKiemTraRepository extends JpaRepository<KetQuaKiemTra, UUID> {
    List<KetQuaKiemTra> findByPhanCongId(UUID phanCongId);
    Optional<KetQuaKiemTra> findByPhanCongIdAndDiemKiemTraId(UUID phanCongId, UUID diemKiemTraId);
    boolean existsByPhanCongId(UUID phanCongId);
    List<KetQuaKiemTra> findByPhanCongIdIn(Collection<UUID> phanCongIds);
}
