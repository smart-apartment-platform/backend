package vn.edu.srp.billing.repository;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import vn.edu.srp.billing.entity.ApartmentRead;
public interface ApartmentReadRepository extends JpaRepository<ApartmentRead, String> {
    List<ApartmentRead> findByStatus(String status);
}
