package vn.edu.srp.access;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

interface SecurityCameraRepository extends JpaRepository<SecurityCamera, UUID> {
    List<SecurityCamera> findAllByOrderByCreatedAtDesc();
    boolean existsByIpAddress(String ipAddress);
    boolean existsByNameIgnoreCase(String name);
    /** Camera da ghep cua cua mot loi di — DoorService tra cua can mo tu day. */
    List<SecurityCamera> findByGateAndDirectionAndDoorIdIsNotNull(String gate, String direction);
    List<SecurityCamera> findByDoorId(UUID doorId);
}
