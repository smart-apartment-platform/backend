package vn.edu.srp.access.controller;

import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import vn.edu.srp.access.service.PatrolAdminService;
import vn.edu.srp.access.dto.PatrolDto;

/**
 * Quan tri tuan tra. Qua gateway la /api/v1/access/security/patrol/admin/** — ADMIN ghi,
 * MANAGER chi GET (luat dat TRUOC /api/v1/access/** trong SecurityConfig).
 */
@RestController
@RequestMapping("/security/patrol/admin")
public class PatrolAdminController {

    private final PatrolAdminService service;

    PatrolAdminController(PatrolAdminService service) {
        this.service = service;
    }

    @GetMapping("/zones")
    List<PatrolDto.KhuVucResponse> zones() { return service.danhSachKhuVuc(); }

    @PostMapping("/zones")
    @ResponseStatus(HttpStatus.CREATED)
    PatrolDto.KhuVucResponse createZone(@Valid @RequestBody PatrolDto.KhuVucRequest req) { return service.taoKhuVuc(req); }

    @PutMapping("/zones/{id}")
    PatrolDto.KhuVucResponse updateZone(@PathVariable UUID id, @Valid @RequestBody PatrolDto.KhuVucRequest req) {
        return service.suaKhuVuc(id, req);
    }

    @DeleteMapping("/zones/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void disableZone(@PathVariable UUID id) { service.tatKhuVuc(id); }

    @GetMapping("/zones/{id}/checkpoints")
    List<PatrolDto.DiemResponse> checkpoints(@PathVariable UUID id) { return service.danhSachDiem(id); }

    @PostMapping("/zones/{id}/checkpoints")
    @ResponseStatus(HttpStatus.CREATED)
    PatrolDto.DiemResponse createCheckpoint(@PathVariable UUID id, @Valid @RequestBody PatrolDto.DiemRequest req) {
        return service.taoDiem(id, req);
    }

    @PutMapping("/checkpoints/{id}")
    PatrolDto.DiemResponse updateCheckpoint(@PathVariable UUID id, @Valid @RequestBody PatrolDto.DiemRequest req) {
        return service.suaDiem(id, req);
    }

    @DeleteMapping("/checkpoints/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void disableCheckpoint(@PathVariable UUID id) { service.tatDiem(id); }

    @GetMapping("/shifts")
    List<PatrolDto.CaTrucResponse> shifts() { return service.danhSachCa(); }

    @PostMapping("/shifts")
    @ResponseStatus(HttpStatus.CREATED)
    PatrolDto.CaTrucResponse createShift(@Valid @RequestBody PatrolDto.CaTrucRequest req) { return service.taoCa(req); }

    @PutMapping("/shifts/{id}")
    PatrolDto.CaTrucResponse updateShift(@PathVariable UUID id, @Valid @RequestBody PatrolDto.CaTrucRequest req) {
        return service.suaCa(id, req);
    }

    @DeleteMapping("/shifts/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void disableShift(@PathVariable UUID id) { service.tatCa(id); }

    @GetMapping("/assignments")
    List<PatrolDto.PhanCongResponse> assignments(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return service.lichPhanCong(from, to);
    }

    @PostMapping("/assignments")
    @ResponseStatus(HttpStatus.CREATED)
    PatrolDto.PhanCongResponse assign(@Valid @RequestBody PatrolDto.PhanCongRequest req) { return service.phanCong(req); }

    @DeleteMapping("/assignments/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void unassign(@PathVariable UUID id) { service.xoaPhanCong(id); }
}
