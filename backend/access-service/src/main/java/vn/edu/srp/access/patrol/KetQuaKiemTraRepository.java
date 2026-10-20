package vn.edu.srp.access.patrol;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface KetQuaKiemTraRepository extends JpaRepository<KetQuaKiemTra, UUID> {
    List<KetQuaKiemTra> findByPhanCongId(UUID phanCongId);
    Optional<KetQuaKiemTra> findByPhanCongIdAndDiemKiemTraId(UUID phanCongId, UUID diemKiemTraId);
    boolean existsByPhanCongId(UUID phanCongId);
    List<KetQuaKiemTra> findByPhanCongIdIn(Collection<UUID> phanCongIds);
}
