package vn.edu.srp.access.patrol;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

interface CaTrucRepository extends JpaRepository<CaTruc, UUID> {
    List<CaTruc> findAllByOrderByGioBatDauAsc();
    boolean existsByTenIgnoreCase(String ten);
    boolean existsByTenIgnoreCaseAndIdNot(String ten, UUID id);
}
