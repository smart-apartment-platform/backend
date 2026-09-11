package vn.edu.srp.access;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface AccessEventRepository extends JpaRepository<AccessEvent, UUID> {
}
