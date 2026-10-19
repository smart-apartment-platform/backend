package vn.edu.srp.access;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

interface GateCameraRepository extends JpaRepository<GateCamera, UUID> {
    List<GateCamera> findByGateIdOrderByTaoLucAsc(UUID gateId);
    List<GateCamera> findByGateIdIn(Collection<UUID> gateIds);
    /** Danh sach camera ai-service phai doc (contract C1): loai RTSP. */
    List<GateCamera> findByLoai(String loai);
}
