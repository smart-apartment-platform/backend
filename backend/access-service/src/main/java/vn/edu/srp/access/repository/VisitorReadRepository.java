package vn.edu.srp.access.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import vn.edu.srp.access.entity.VisitorRead;

public interface VisitorReadRepository extends JpaRepository<VisitorRead, String> {
}
