package vn.edu.srp.residence.controller;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import vn.edu.srp.residence.dto.FaceEnrollResult;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import vn.edu.srp.residence.service.HouseholdInviteService;
import vn.edu.srp.residence.dto.HouseholdPortalDto;
import vn.edu.srp.residence.service.HouseholdPortalService;

/** So ho phia cu dan. Danh tinh luon tu X-User-Id; quyen chu ho kiem o service. */
@RestController
@RequestMapping("/resident/household")
public class HouseholdPortalController {

    private final HouseholdPortalService service;
    private final HouseholdInviteService invites;

    HouseholdPortalController(HouseholdPortalService service, HouseholdInviteService invites) {
        this.service = service;
        this.invites = invites;
    }

    @GetMapping
    HouseholdPortalDto.View xem(@RequestHeader("X-User-Id") UUID userId) { return service.xem(userId); }

    @PostMapping("/members")
    @ResponseStatus(HttpStatus.CREATED)
    HouseholdPortalDto.Member them(@RequestHeader("X-User-Id") UUID userId,
                                   @Valid @RequestBody HouseholdPortalDto.AddMemberRequest req) {
        return service.themThanhVien(userId, req);
    }

    @DeleteMapping("/members/{memberId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void xoa(@RequestHeader("X-User-Id") UUID userId, @PathVariable UUID memberId) {
        service.xoaThanhVien(userId, memberId);
    }

    @GetMapping("/members/{memberId}/faces")
    FaceEnrollResult demKhuonMat(@RequestHeader("X-User-Id") UUID userId, @PathVariable UUID memberId) {
        return service.demKhuonMat(userId, memberId);
    }

    @PostMapping(value = "/members/{memberId}/faces", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    FaceEnrollResult dangKyKhuonMat(@RequestHeader("X-User-Id") UUID userId, @PathVariable UUID memberId,
                                    @RequestPart("images") List<MultipartFile> images,
                                    @RequestParam(value = "dongY", required = false) Boolean dongY,
                                    @RequestParam(defaultValue = "false") boolean strictRegistration) {
        return strictRegistration ? service.dangKyKhuonMatStrict(userId, memberId, images, dongY)
                : service.dangKyKhuonMat(userId, memberId, images, dongY);
    }

    @PostMapping(value = "/members/{memberId}/faces/check", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    Map<String, Object> kiemTraAnh(@RequestHeader("X-User-Id") UUID userId, @PathVariable UUID memberId,
                                   @RequestPart("image") MultipartFile image,
                                   @RequestParam(defaultValue = "false") boolean strictRegistration) {
        return strictRegistration ? service.kiemTraAnhStrict(userId, memberId, image) : service.kiemTraAnh(userId, memberId, image);
    }

    @DeleteMapping("/members/{memberId}/faces")
    Map<String, Integer> xoaKhuonMat(@RequestHeader("X-User-Id") UUID userId, @PathVariable UUID memberId) {
        return Map.of("deleted", service.xoaKhuonMat(userId, memberId));
    }

    @PostMapping("/members/{memberId}/invite")
    @ResponseStatus(HttpStatus.CREATED)
    HouseholdPortalDto.Invite moi(@RequestHeader("X-User-Id") UUID userId, @PathVariable UUID memberId) {
        return invites.taoMa(userId, memberId);
    }
}
