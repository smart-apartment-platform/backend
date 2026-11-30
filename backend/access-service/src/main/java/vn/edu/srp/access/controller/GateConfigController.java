package vn.edu.srp.access.controller;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;
import vn.edu.srp.access.dto.AccessDto;
import vn.edu.srp.access.service.GateService;

/**
 * Cau hinh cong ra vao (plan 2026-10-19 cong-ra-vao). Qua gateway: /api/v1/access/security/gates/**,
 * chi SECURITY. Khac GateController (/security/gate) — do la quet ma QR khach tai cong.
 */
@RestController
@RequestMapping("/security/gates")
class GateConfigController {

    private final GateService service;

    GateConfigController(GateService service) { this.service = service; }

    @GetMapping
    List<AccessDto.GateResponse> danhSach() {
        return service.danhSach();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    AccessDto.GateResponse tao(@Valid @RequestBody AccessDto.GateRequest req) {
        return service.tao(req);
    }

    @PutMapping("/{id}")
    AccessDto.GateResponse capNhat(@PathVariable UUID id, @Valid @RequestBody AccessDto.GateRequest req) {
        return service.capNhat(id, req);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void xoa(@PathVariable UUID id) {
        service.xoa(id);
    }
}
