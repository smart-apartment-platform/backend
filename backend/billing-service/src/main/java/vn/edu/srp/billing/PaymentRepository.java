package vn.edu.srp.billing;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
public interface PaymentRepository extends JpaRepository<Payment, UUID> {
    Optional<Payment> findByOurOrderId(String ourOrderId);
    List<Payment> findByInvoiceIdAndStatus(UUID invoiceId, String status);
}
