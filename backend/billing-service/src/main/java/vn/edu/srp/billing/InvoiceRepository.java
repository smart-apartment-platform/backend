package vn.edu.srp.billing;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
import java.util.UUID;
public interface InvoiceRepository extends JpaRepository<Invoice, UUID> {
    Page<Invoice> findAllBy(Pageable pageable);
    boolean existsByApartmentCodeAndPeriod(String apartmentCode, String period);
    Optional<Invoice> findByCode(String code);
    java.util.List<Invoice> findByStatusAndDueDateBefore(String status, java.time.LocalDate ngay);
}
