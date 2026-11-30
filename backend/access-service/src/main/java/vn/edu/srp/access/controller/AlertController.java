package vn.edu.srp.access.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vn.edu.srp.access.dto.AlertResponse;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import vn.edu.srp.access.service.AlertService;

/** Canh bao tu dong (spec 2026-10-06 muc 6). Gateway: /api/v1/access/** chi SECURITY. */
@RestController
@RequestMapping("/security/alerts")
public class AlertController {

    /** Body tuy chon cua hai lenh chot. */
    record GhiChuRequest(String ghiChu) { }

    private final AlertService service;

    AlertController(AlertService service) { this.service = service; }

    @GetMapping
    List<AlertResponse> danhSach(@RequestParam(defaultValue = "MOI") String trangThai,
                                 @RequestParam(defaultValue = "0") int page,
                                 @RequestParam(defaultValue = "50") int size) {
        return service.danhSach(trangThai, page, size);
    }

    @GetMapping("/dem-moi")
    Map<String, Long> demMoi() { return Map.of("soLuong", service.demMoi()); }

    @PatchMapping("/{id}/xu-ly")
    AlertResponse xuLy(@PathVariable UUID id, @RequestHeader("X-User-Id") UUID nguoi,
                       @RequestBody(required = false) GhiChuRequest body) {
        return service.xuLy(id, body == null ? null : body.ghiChu(), nguoi);
    }

    @PostMapping("/{id}/chuyen-su-co")
    AlertResponse chuyenSuCo(@PathVariable UUID id, @RequestHeader("X-User-Id") UUID nguoi,
                             @RequestBody(required = false) GhiChuRequest body) {
        return service.chuyenSuCo(id, body == null ? null : body.ghiChu(), nguoi);
    }
}
