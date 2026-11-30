package vn.edu.srp.access.controller;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import vn.edu.srp.access.exception.AccessApiException;
import vn.edu.srp.access.dto.AccessDto;
import vn.edu.srp.access.service.FaceScanService;
import vn.edu.srp.access.entity.GateCamera;
import vn.edu.srp.access.repository.GateCameraRepository;

/**
 * Hai endpoint quet mat cho kiosk o sanh. Gateway da khoa /api/v1/access/**
 * cho vai tro SECURITY nen o day khong tu xac thuc lai (muc 9.1).
 */
@RestController
@RequestMapping("/security/face")
public class FaceScanController {

    private final FaceScanService service;
    private final GateCameraRepository cameras;

    FaceScanController(FaceScanService service, GateCameraRepository cameras) {
        this.service = service;
        this.cameras = cameras;
    }

    /** Kiosk ban ~2 khung/giay len day va ve lai bbox + quyet dinh cho tung mat. */
    @PostMapping(value = "/identify", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    List<AccessDto.FaceResult> identify(@RequestParam("image") MultipartFile image,
                                        @RequestParam String gate,
                                        @RequestParam String direction) {
        if (image.isEmpty()) {
            throw new AccessApiException(HttpStatus.BAD_REQUEST, "Thieu khung hinh");
        }
        byte[] anh;
        try {
            anh = image.getBytes();
        } catch (IOException e) {
            throw new AccessApiException(HttpStatus.BAD_REQUEST, "Khong doc duoc khung hinh");
        }
        return service.nhanDang(anh, image.getOriginalFilename(), gate, direction);
    }

    /**
     * Bao ve chot mot luot quet vung giua. Chi nhan pendingId va allow — diem
     * doi chieu lay tu trang thai da luu phia may chu, khong tu than yeu cau.
     */
    @PostMapping("/confirm")
    AccessDto.FaceResult confirm(@RequestHeader("X-User-Id") UUID operatorId,
                                 @Valid @RequestBody AccessDto.FaceConfirmRequest request) {
        return service.xacNhan(request.pendingId(), request.allow(), operatorId);
    }

    /**
     * Cac luot cho tu camera RTSP con han (cung dang WS face.pending) — man hinh bao ve mo
     * sau van thay luot dang cho. Luot cua kiosk khong co o day.
     */
    @GetMapping("/pending")
    List<AccessDto.FacePendingResponse> pending() {
        List<FaceScanService.LuotChoCamera> ds = service.dangChoTuCamera();
        if (ds.isEmpty()) return List.of();
        Map<UUID, String> ten = cameras.findAllById(ds.stream().map(FaceScanService.LuotChoCamera::cameraId)
                        .collect(Collectors.toSet())).stream()
                .collect(Collectors.toMap(GateCamera::getId, GateCamera::getTen));
        return ds.stream().map(l -> l.voiTenCamera(ten.get(l.cameraId()))).toList();
    }
}
