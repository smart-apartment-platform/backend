package vn.edu.srp.billing;

import org.springframework.data.jpa.repository.JpaRepository;

public interface FeeTypeRepository extends JpaRepository<FeeType, String> {
    boolean existsByCodeAndActiveTrue(String code);
}
