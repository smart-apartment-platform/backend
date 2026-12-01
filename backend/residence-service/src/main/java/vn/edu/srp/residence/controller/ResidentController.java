package vn.edu.srp.residence.controller;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import vn.edu.srp.common.web.PageResponse;
import vn.edu.srp.residence.dto.CccdOcrResult;
import vn.edu.srp.residence.dto.ConfirmCccdRequest;
import vn.edu.srp.residence.dto.CreateResidentRequest;
import vn.edu.srp.residence.dto.FaceEnrollResult;
import vn.edu.srp.residence.dto.ResidentResponse;
import vn.edu.srp.residence.dto.UpdateResidentRequest;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import vn.edu.srp.residence.service.FaceEnrollService;
import vn.edu.srp.residence.service.ResidentService;

/**
 * Danh ba cu dan.
 *
 * <p>Duong dan noi bo {@code /residents}; qua gateway thanh
 * {@code /api/v1/residence/residents} va rot vao luat da co san:
 * GET cho ADMIN/MANAGER/RESIDENT, con POST/PATCH/DELETE chi ADMIN/MANAGER.
 * Khong phai them luat moi o gateway.
 *
 * <p>Cac endpoint /me yeu cau header {@code X-User-Id} do gateway chuyen xuong
 * sau khi xac thuc JWT. Cu dan chi thao tac duoc tren ban ghi cua chinh minh.
 */
@RestController
@RequestMapping("/residents")
public class ResidentController {

    private final ResidentService residentService;
    private final FaceEnrollService faces;
    private final vn.edu.srp.residence.service.ResidentAccountService taiKhoan;

    ResidentController(ResidentService residentService, FaceEnrollService faces,
                       vn.edu.srp.residence.service.ResidentAccountService taiKhoan) {
        this.residentService = residentService;
        this.faces = faces;
        this.taiKhoan = taiKhoan;
    }

    /**
     * Danh ba day du chua CCCD/dien thoai/email cua ca toa nha nen chi ADMIN va MANAGER
     * doc duoc — gateway moi chan toi muc duong dan, con muc ban ghi phai chan o day.
     */
    @GetMapping
    PageResponse<ResidentResponse> list(@RequestHeader("X-Roles") String role,
                                 @RequestParam(required = false) Integer page,
                                 @RequestParam(required = false) Integer size) {
        return residentService.list(role, page, size);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    ResidentResponse create(@Valid @RequestBody CreateResidentRequest req) {
        return residentService.create(req);
    }

    @PatchMapping("/{id}")
    ResidentResponse update(@PathVariable UUID id, @Valid @RequestBody UpdateResidentRequest req) {
        return residentService.update(id, req);
    }

    /**
     * Ban quan ly tao tai khoan dang nhap cho ho so chua co tai khoan. Gateway: ghi vao
     * /residence/** chi ADMIN, MANAGER.
     */
    @PostMapping("/{id}/account")
    @ResponseStatus(HttpStatus.CREATED)
    ResidentResponse taoTaiKhoan(@PathVariable UUID id,
                                 @Valid @RequestBody vn.edu.srp.residence.dto.TaoTaiKhoanRequest req) {
        return taiKhoan.taoTaiKhoan(id, req);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable UUID id) {
        residentService.delete(id);
    }

    // -------------------------------------------------------------------------
    // /me — cu dan xem va xac thuc ho so cua chinh minh
    // -------------------------------------------------------------------------

    /**
     * Cu dan xem ho so cua chinh minh.
     * Header {@code X-User-Id} do gateway chuyen xuong sau khi verify JWT.
     */
    @GetMapping("/me")
    ResidentResponse getMe(@RequestHeader("X-User-Id") UUID userId) {
        return residentService.getMe(userId);
    }

    @PatchMapping("/me")
    ResidentResponse updateMe(@RequestHeader("X-User-Id") UUID userId,
                              @Valid @RequestBody UpdateResidentRequest req) {
        return residentService.updateMe(userId, req);
    }

    /**
     * Buoc 1 xac thuc CCCD: cu dan upload du anh mat truoc va mat sau CCCD.
     * Backend OCR tung mat, gop ket qua va tra ve de Frontend hien thi cho cu dan kiem tra.
     * KHONG luu du lieu o buoc nay.
     *
     * @param userId Header {@code X-User-Id} tu gateway
     * @param frontImage File anh mat truoc CCCD (jpg/png/webp, toi da 5 MB)
     * @param backImage  File anh mat sau CCCD (jpg/png/webp, toi da 5 MB)
     */
    @PostMapping(value = "/me/verify-cccd", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    CccdOcrResult verifyCccd(
            @RequestHeader("X-User-Id") UUID userId,
            @RequestPart("frontImage") MultipartFile frontImage,
            @RequestPart("backImage") MultipartFile backImage) {
        return residentService.ocrCccd(userId, frontImage, backImage);
    }

    /**
     * Buoc 2 xac thuc CCCD: cu dan xac nhan thong tin da kiem tra.
     * Backend luu chinh thuc vao DB va chuyen verificationStatus = VERIFIED.
     *
     * @param userId Header {@code X-User-Id} tu gateway
     * @param req    Du lieu CCCD cu dan da xac nhan
     */
    @PostMapping("/me/confirm-cccd")
    ResidentResponse confirmCccd(
            @RequestHeader("X-User-Id") UUID userId,
            @Valid @RequestBody ConfirmCccdRequest req) {
        return residentService.confirmCccd(userId, req);
    }

    /**
     * Dang ky khuon mat: 3-5 anh. resident_id KHONG nhan tu client — lay tu
     * X-User-Id qua FaceEnrollService (xem chu thich bat bien an ninh o do).
     */
    @PostMapping(value = "/me/faces", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    FaceEnrollResult dangKyKhuonMat(@RequestHeader("X-User-Id") UUID userId,
                                    @RequestPart("images") List<MultipartFile> images,
                                    @RequestParam(defaultValue = "false") boolean strictRegistration) {
        return strictRegistration ? faces.dangKyStrict(userId, images) : faces.dangKy(userId, images);
    }

    /**
     * Kiem tra nhanh mot anh truoc khi dang ky. Chuyen thang sang ai-service va tra nguyen
     * than cua no, khong luu gi. Cung nhu /me/faces, khong nhan resident_id tu client.
     */
    @PostMapping(value = "/me/faces/check", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    Map<String, Object> kiemTraAnhKhuonMat(@RequestHeader("X-User-Id") UUID userId,
                                           @RequestPart("image") MultipartFile image,
                                           @RequestParam(defaultValue = "false") boolean strictRegistration) {
        return strictRegistration ? faces.kiemTraAnhStrict(userId, image) : faces.kiemTraAnh(userId, image);
    }

    @GetMapping("/me/faces")
    FaceEnrollResult demKhuonMat(@RequestHeader("X-User-Id") UUID userId) {
        return faces.dem(userId);
    }

    @DeleteMapping("/me/faces")
    Map<String, Integer> xoaKhuonMat(@RequestHeader("X-User-Id") UUID userId) {
        return Map.of("deleted", faces.xoa(userId));
    }
}
