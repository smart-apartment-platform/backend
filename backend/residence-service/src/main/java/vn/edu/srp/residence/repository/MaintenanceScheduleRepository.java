package vn.edu.srp.residence.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import vn.edu.srp.residence.entity.MaintenanceSchedule;

public interface MaintenanceScheduleRepository extends JpaRepository<MaintenanceSchedule, UUID> {
    List<MaintenanceSchedule> findAllByOrderByBatDauDesc();

    @Query("""
        select s from MaintenanceSchedule s
        where s.huyLuc is null and s.ketThuc >= :now
          and (s.phamVi = 'TOAN_TOA'
               or (s.phamVi = 'TOA' and upper(trim(s.toa)) = upper(trim(:toa)))
               or (s.phamVi = 'CAN_HO' and s.apartmentCode = :apartmentCode))
        order by s.batDau asc
        """)
    List<MaintenanceSchedule> findUpcomingFor(@Param("now") Instant now, @Param("toa") String toa,
                                              @Param("apartmentCode") String apartmentCode);

    @Query("select distinct a.block from Apartment a where upper(trim(a.block)) = upper(trim(:block))")
    List<String> canonicalBlocks(@Param("block") String block);

    @Query("select a.code from Apartment a where a.block = :block order by a.code")
    List<String> apartmentCodesOfBlock(@Param("block") String block);

    @Query("select count(a) > 0 from Apartment a where a.code = :code")
    boolean apartmentExists(@Param("code") String code);
}
