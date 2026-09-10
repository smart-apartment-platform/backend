package vn.edu.srp.residence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface IdentityEventDlqRepository extends JpaRepository<IdentityEventDlq, UUID> {
}
