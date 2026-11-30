package vn.edu.srp.access.controller;

import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import vn.edu.srp.access.dto.PatrolDto;
import vn.edu.srp.access.service.PatrolGuardService;
import vn.edu.srp.access.dto.TuanTraDto;

/**
 * Tuan tra cua bao ve. Qua gateway la /api/v1/access/security/patrol/me/** — chi SECURITY
 * (luat /api/v1/access/** san co). Bao ve LUON la X-User-Id, khong lay tu body.
 */
@RestController
@RequestMapping("/security/patrol/me")
public class PatrolGuardController {

    private final PatrolGuardService service;

    PatrolGuardController(PatrolGuardService service) {
        this.service = service;
    }

    @GetMapping("/current")
    TuanTraDto.CaHienTai current(@RequestHeader("X-User-Id") UUID userId) {
        return service.hienTai(userId);
    }

    @GetMapping("/assignments")
    List<PatrolDto.PhanCongResponse> myAssignments(
            @RequestHeader("X-User-Id") UUID userId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return service.lichCuaToi(userId, from, to);
    }

    @PutMapping("/assignments/{id}/checkpoints/{cpId}")
    TuanTraDto.DiemChecklist mark(@RequestHeader("X-User-Id") UUID userId, @PathVariable UUID id,
                                  @PathVariable UUID cpId, @Valid @RequestBody TuanTraDto.DanhDauRequest req) {
        return service.danhDau(userId, id, cpId, req);
    }
}
