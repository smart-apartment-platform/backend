package vn.edu.srp.residence.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;
import vn.edu.srp.residence.entity.IdentityEventDlq;

public interface IdentityEventDlqRepository extends JpaRepository<IdentityEventDlq, UUID> {
}
