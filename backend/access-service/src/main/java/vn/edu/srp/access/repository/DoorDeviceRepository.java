package vn.edu.srp.access.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import vn.edu.srp.access.entity.DoorDevice;

public interface DoorDeviceRepository extends JpaRepository<DoorDevice, UUID> {
    Optional<DoorDevice> findByDeviceId(String deviceId);
    List<DoorDevice> findAllByOrderByTaoLucAsc();
}
