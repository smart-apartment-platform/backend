package vn.edu.srp.access;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

interface SecurityCameraRepository extends JpaRepository<SecurityCamera, UUID> {
    List<SecurityCamera> findAllByOrderByCreatedAtDesc();
    boolean existsByIpAddress(String ipAddress);
    boolean existsByNameIgnoreCase(String name);
}
