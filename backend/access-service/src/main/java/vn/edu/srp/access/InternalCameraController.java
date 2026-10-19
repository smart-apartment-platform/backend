package vn.edu.srp.access;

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
import java.util.UUID;

/**
 * Endpoint NOI BO cho ai-service (contract C1, C2 plan 2026-10-19 lat 2). ai-service goi
 * thang http://access-service:8083; gateway chan /api/v1/access/internal/** (C4) vi danh
 * sach o day mang URL RTSP DAY DU, co ca mat khau camera.
 */
@RestController
@RequestMapping("/internal/cameras")
class InternalCameraController {

    private static final String BAO_TRI = "MAINTENANCE";

    private final SecurityCameraRepository cameras;

    InternalCameraController(SecurityCameraRepository cameras) { this.cameras = cameras; }

    /** Chi camera RTSP khong bao tri. type khac RTSP -> rong: ai-service chi doc duoc RTSP. */
    @GetMapping
    List<AccessDto.InternalCamera> danhSach(@RequestParam(required = false) String type) {
        if (type != null && !SecurityCamera.TYPE_RTSP.equalsIgnoreCase(type)) {
            return List.of();
        }
        return cameras.findByTypeAndStatusNot(SecurityCamera.TYPE_RTSP, BAO_TRI).stream()
                .map(c -> new AccessDto.InternalCamera(c.getId(), c.getRtspUrl(), c.getGate(), c.getDirection()))
                .toList();
    }

    @PatchMapping("/{id}/ket-noi")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void ketNoi(@PathVariable UUID id, @Valid @RequestBody AccessDto.CameraKetNoiRequest req) {
        SecurityCamera c = cameras.findById(id)
                .orElseThrow(() -> new AccessApiException(HttpStatus.NOT_FOUND, "không tìm thấy camera"));
        c.ghiKetNoi(req.online(), req.lastFrameAt());
        cameras.save(c);
    }
}
