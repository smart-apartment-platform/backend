package vn.edu.srp.access.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;
import vn.edu.srp.access.entity.CaTruc;

public interface CaTrucRepository extends JpaRepository<CaTruc, UUID> {
    List<CaTruc> findAllByOrderByGioBatDauAsc();
    boolean existsByTenIgnoreCase(String ten);
    boolean existsByTenIgnoreCaseAndIdNot(String ten, UUID id);
}
