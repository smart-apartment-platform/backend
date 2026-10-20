package vn.edu.srp.access.patrol;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface BanGiaoRepository extends JpaRepository<BanGiao, UUID> {
    Optional<BanGiao> findByPhanCongGiaoId(UUID phanCongGiaoId);
    boolean existsByPhanCongGiaoId(UUID phanCongGiaoId);
    List<BanGiao> findByPhanCongGiaoIdIn(Collection<UUID> phanCongGiaoIds);
    List<BanGiao> findByPhanCongNhanIdIsNullAndKhuVucIdIn(Collection<UUID> khuVucIds);
}
