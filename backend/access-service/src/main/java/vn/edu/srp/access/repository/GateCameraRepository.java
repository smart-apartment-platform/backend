package vn.edu.srp.access.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import vn.edu.srp.access.entity.GateCamera;

public interface GateCameraRepository extends JpaRepository<GateCamera, UUID> {
    List<GateCamera> findByGateIdOrderByTaoLucAsc(UUID gateId);
    /** Moi cong toi da mot camera (ux_gate_camera_gate, V11). */
    Optional<GateCamera> findByGateId(UUID gateId);
    List<GateCamera> findByGateIdIn(Collection<UUID> gateIds);
    /** Danh sach camera ai-service phai doc (contract C1): loai RTSP. */
    List<GateCamera> findByLoai(String loai);
}
