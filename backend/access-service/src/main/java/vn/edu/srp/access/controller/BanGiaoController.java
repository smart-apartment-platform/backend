package vn.edu.srp.access.controller;

import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import vn.edu.srp.access.dto.BanGiaoDto;
import vn.edu.srp.access.service.BanGiaoService;

/**
 * Ban giao ca. /me/** qua gateway chi SECURITY (luat /api/v1/access/** san co); /reports/handovers
 * la GET cho ADMIN, MANAGER, SECURITY (luat reports cua sprint 2) — pham vi theo X-Roles.
 */
@RestController
@RequestMapping("/security/patrol")
public class BanGiaoController {

    private final BanGiaoService service;

    BanGiaoController(BanGiaoService service) {
        this.service = service;
    }

    @PostMapping("/me/assignments/{id}/handover")
    @ResponseStatus(HttpStatus.CREATED)
    BanGiaoDto.BanGiaoView handover(@RequestHeader("X-User-Id") UUID userId, @PathVariable UUID id,
                                    @Valid @RequestBody BanGiaoDto.GiaoRequest req) {
        return service.giao(userId, id, req.ghiChu());
    }

    @GetMapping("/me/handovers")
    BanGiaoDto.CuaToi myHandovers(@RequestHeader("X-User-Id") UUID userId) {
        return service.cuaToi(userId);
    }

    @PostMapping("/me/handovers/{id}/receive")
    BanGiaoDto.BanGiaoView receive(@RequestHeader("X-User-Id") UUID userId, @PathVariable UUID id) {
        return service.nhan(userId, id);
    }

    @GetMapping("/reports/handovers")
    List<BanGiaoDto.BanGiaoView> report(@RequestHeader("X-User-Id") UUID userId, @RequestHeader("X-Roles") String roles,
                                        @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                        @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return service.danhSach(from, to, PatrolReportController.chiCuaToi(userId, roles));
    }
}
