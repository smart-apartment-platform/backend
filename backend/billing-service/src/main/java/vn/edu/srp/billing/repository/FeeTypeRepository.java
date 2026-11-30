package vn.edu.srp.billing.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import vn.edu.srp.billing.entity.FeeType;

public interface FeeTypeRepository extends JpaRepository<FeeType, String> {
    boolean existsByCodeAndActiveTrue(String code);
    List<FeeType> findByActiveTrue();
}
