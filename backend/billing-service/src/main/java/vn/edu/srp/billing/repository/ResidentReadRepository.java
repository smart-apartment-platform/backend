package vn.edu.srp.billing.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;
import vn.edu.srp.billing.entity.ResidentRead;

public interface ResidentReadRepository extends JpaRepository<ResidentRead, UUID> {
}
