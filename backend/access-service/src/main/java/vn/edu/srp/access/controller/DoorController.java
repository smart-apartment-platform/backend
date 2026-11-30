package vn.edu.srp.access.controller;

import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;
import vn.edu.srp.access.dto.AccessDto;
import vn.edu.srp.access.service.DoorService;

/** Cua tu dong (spec 2026-10-18 muc 5.3). Qua gateway: /api/v1/access/security/doors/**, chi SECURITY. */
@RestController
@RequestMapping("/security/doors")
class DoorController {

    private final DoorService service;

    DoorController(DoorService service) { this.service = service; }

    @GetMapping
    List<AccessDto.DoorResponse> danhSach() {
        return service.danhSach();
    }

    /** Dat ten + duyet (HOAT_DONG) / vo hieu (VO_HIEU). */
    @PatchMapping("/{id}")
    AccessDto.DoorResponse capNhat(@PathVariable UUID id, @Valid @RequestBody AccessDto.DoorUpdateRequest req) {
        return service.capNhat(id, req);
    }

    /** Mo tu xa. Response chi nghia la lenh da gui — trang thai that den qua WS door.state. */
    @PostMapping("/{id}/open")
    AccessDto.DoorResponse mo(@PathVariable UUID id, @RequestHeader("X-User-Id") UUID operatorId,
                              @Valid @RequestBody(required = false) AccessDto.DoorOpenRequest req) {
        return service.moTay(id, req == null ? null : req.lyDo(), operatorId);
    }
}
