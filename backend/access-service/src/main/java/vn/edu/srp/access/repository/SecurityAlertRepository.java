package vn.edu.srp.access.repository;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import vn.edu.srp.access.entity.SecurityAlert;

public interface SecurityAlertRepository extends JpaRepository<SecurityAlert, UUID> {

    /**
     * Ung vien de gop: cung loai + dinh danh + cong (null khop null), con MOI, lan_cuoi trong
     * cua so. JPQL chu khong native: native khong an default_schema cua Hibernate trong test.
     */
    @Query("""
            select a from SecurityAlert a
            where a.loai = :loai and a.dinhDanh = :dinhDanh
              and ((:cong is null and a.cong is null) or a.cong = :cong)
              and a.trangThai = 'MOI' and a.lanCuoi >= :tu
            order by a.lanCuoi desc""")
    List<SecurityAlert> timDeGop(@Param("loai") String loai, @Param("dinhDanh") String dinhDanh,
                                 @Param("cong") String cong, @Param("tu") Instant tu);

    List<SecurityAlert> findByTrangThaiOrderByLanCuoiDesc(String trangThai, Pageable pageable);

    long countByTrangThai(String trangThai);

    /**
     * Chot canh bao CHI KHI con MOI. Hai bao ve bam cung luc thi dung mot nguoi duoc 1, nguoi
     * kia duoc 0 — service doi 0 thanh 409. clearAutomatically de lan doc sau thay gia tri moi.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update SecurityAlert a set a.trangThai = :trangThaiMoi, a.nguoiXuLy = :nguoi,
              a.xuLyLuc = :luc, a.ghiChu = :ghiChu, a.incidentId = :incidentId
            where a.id = :id and a.trangThai = 'MOI'""")
    int chotTuMoi(@Param("id") UUID id, @Param("trangThaiMoi") String trangThaiMoi,
                  @Param("nguoi") UUID nguoi, @Param("luc") Instant luc,
                  @Param("ghiChu") String ghiChu, @Param("incidentId") UUID incidentId);

    /** Gop lan lap: tang dem nguyen tu, CHI KHI con MOI — khong ghi de trang thai bao ve vua chot. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update SecurityAlert a set a.soLan = a.soLan + 1, a.lanCuoi = :now where a.id = :id and a.trangThai = 'MOI'")
    int tangLapLai(@Param("id") UUID id, @Param("now") Instant now);

    @Modifying
    @Query("delete from SecurityAlert a where a.lanCuoi < :moc")
    int xoaCuHon(@Param("moc") Instant moc);
}
