package vn.edu.srp.access.controller;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import vn.edu.srp.access.exception.AccessApiException;
import vn.edu.srp.access.dto.AccessDto;
import vn.edu.srp.access.entity.Gate;
import vn.edu.srp.access.entity.GateCamera;
import vn.edu.srp.access.repository.GateCameraRepository;
import vn.edu.srp.access.repository.GateRepository;

/**
 * Endpoint NOI BO cho ai-service (contract C1, C2 plan 2026-10-19 lat 2). ai-service goi
 * thang http://access-service:8083; gateway chan /api/v1/access/internal/** (C4) vi danh
 * sach o day mang URL RTSP DAY DU, co ca mat khau camera.
 */
@RestController
@RequestMapping("/internal/cameras")
class InternalCameraController {

    private final GateCameraRepository cameras;
    private final GateRepository gates;

    InternalCameraController(GateCameraRepository cameras, GateRepository gates) {
        this.cameras = cameras;
        this.gates = gates;
    }

    /**
     * Camera quet mat loai RTSP cua moi cong; gate = ma cong. type khac RTSP -> rong: ai-service
     * chi doc duoc RTSP.
     */
    @GetMapping
    List<AccessDto.InternalCamera> danhSach(@RequestParam(required = false) String type) {
        if (type != null && !GateCamera.RTSP.equalsIgnoreCase(type)) {
            return List.of();
        }
        List<GateCamera> ds = cameras.findByLoai(GateCamera.RTSP);
        if (ds.isEmpty()) return List.of();
        Map<UUID, String> ma = gates.findAllById(ds.stream().map(GateCamera::getGateId).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(Gate::getId, Gate::getMa));
        return ds.stream().filter(c -> ma.containsKey(c.getGateId()))
                .map(c -> new AccessDto.InternalCamera(c.getId(), c.getRtspUrl(), ma.get(c.getGateId()), c.getDirection()))
                .toList();
    }

    @PatchMapping("/{id}/ket-noi")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void ketNoi(@PathVariable UUID id, @Valid @RequestBody AccessDto.CameraKetNoiRequest req) {
        GateCamera c = cameras.findById(id)
                .orElseThrow(() -> new AccessApiException(HttpStatus.NOT_FOUND, "không tìm thấy camera"));
        c.ghiKetNoi(req.online(), req.lastFrameAt());
        cameras.save(c);
    }
}
