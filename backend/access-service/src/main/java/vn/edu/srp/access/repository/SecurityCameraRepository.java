package vn.edu.srp.access.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;
import vn.edu.srp.access.entity.SecurityCamera;

public interface SecurityCameraRepository extends JpaRepository<SecurityCamera, UUID> {
    List<SecurityCamera> findAllByOrderByCreatedAtDesc();
    boolean existsByIpAddress(String ipAddress);
    boolean existsByNameIgnoreCase(String name);
}
