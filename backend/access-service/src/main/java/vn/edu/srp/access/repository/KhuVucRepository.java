package vn.edu.srp.access.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;
import vn.edu.srp.access.entity.KhuVuc;

public interface KhuVucRepository extends JpaRepository<KhuVuc, UUID> {
    List<KhuVuc> findAllByOrderByTenAsc();
    boolean existsByTenIgnoreCase(String ten);
    boolean existsByTenIgnoreCaseAndIdNot(String ten, UUID id);
}
