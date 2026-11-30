package vn.edu.srp.access.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import vn.edu.srp.access.entity.BillingOverdueRead;

public interface BillingOverdueReadRepository extends JpaRepository<BillingOverdueRead, String> {

    boolean existsByApartmentCode(String apartmentCode);
}
