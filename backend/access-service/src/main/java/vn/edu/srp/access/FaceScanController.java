package vn.edu.srp.access;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

/**
 * Hai endpoint quet mat cho kiosk o sanh. Gateway da khoa /api/v1/access/**
 * cho vai tro SECURITY nen o day khong tu xac thuc lai (muc 9.1).
 */
@RestController
@RequestMapping("/security/face")
public class FaceScanController {

    private final FaceScanService service;

    FaceScanController(FaceScanService service) { this.service = service; }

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
}
