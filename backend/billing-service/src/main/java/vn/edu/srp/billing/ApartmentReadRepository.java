package vn.edu.srp.billing;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
public interface ApartmentReadRepository extends JpaRepository<ApartmentRead, String> {
    List<ApartmentRead> findByStatus(String status);
}
