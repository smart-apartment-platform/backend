package vn.edu.srp.billing;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;
public interface InvoiceItemRepository extends JpaRepository<InvoiceItem, UUID> { }
