package vn.edu.srp.billing;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface FeeTypeRepository extends JpaRepository<FeeType, String> {
    boolean existsByCodeAndActiveTrue(String code);
    List<FeeType> findByActiveTrue();
}
