package vn.edu.srp.access.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import vn.edu.srp.access.entity.BanGiao;

public interface BanGiaoRepository extends JpaRepository<BanGiao, UUID> {
    Optional<BanGiao> findByPhanCongGiaoId(UUID phanCongGiaoId);
    boolean existsByPhanCongGiaoId(UUID phanCongGiaoId);
    boolean existsByPhanCongGiaoIdOrPhanCongNhanId(UUID giao, UUID nhan);
    List<BanGiao> findByPhanCongGiaoIdIn(Collection<UUID> phanCongGiaoIds);
    List<BanGiao> findByPhanCongNhanIdIsNullAndKhuVucIdIn(Collection<UUID> khuVucIds);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update BanGiao b set b.phanCongNhanId = :phanCongNhanId, b.nguoiNhanTen = :ten, b.nhanLuc = :luc "
            + "where b.id = :id and b.phanCongNhanId is null")
    int nhanNeuChuaNhan(@Param("id") UUID id, @Param("phanCongNhanId") UUID phanCongNhanId,
                        @Param("ten") String ten, @Param("luc") Instant luc);
}
