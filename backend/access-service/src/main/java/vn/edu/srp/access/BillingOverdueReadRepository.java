package vn.edu.srp.access;

import org.springframework.data.jpa.repository.JpaRepository;

public interface BillingOverdueReadRepository extends JpaRepository<BillingOverdueRead, String> {

    boolean existsByApartmentCode(String apartmentCode);
}
