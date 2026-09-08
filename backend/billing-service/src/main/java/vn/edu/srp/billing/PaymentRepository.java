package vn.edu.srp.billing;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
public interface PaymentRepository extends JpaRepository<Payment, UUID> {
    Optional<Payment> findByOurOrderId(String ourOrderId);
    List<Payment> findByInvoiceIdAndStatus(UUID invoiceId, String status);

    @org.springframework.data.jpa.repository.Query(
            "select p from Payment p where p.invoiceId = :invoiceId "
          + "and p.status = 'PENDING' and p.method = 'MOMO'")
    Optional<Payment> findPendingMoMo(@org.springframework.data.repository.query.Param("invoiceId") UUID invoiceId);
}
