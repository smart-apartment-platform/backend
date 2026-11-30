package vn.edu.srp.residence.controller;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;
import vn.edu.srp.residence.dto.ResidentChangeRequestDto;
import vn.edu.srp.residence.service.ResidentChangeRequestService;

/** P0-6: cu dan de nghi doi thong tin, ban quan ly duyet. */
@RestController
@RequestMapping("/resident")
class ResidentChangeRequestController {
    private final ResidentChangeRequestService service;

    ResidentChangeRequestController(ResidentChangeRequestService service) { this.service = service; }

    @GetMapping("/change-requests")
    List<ResidentChangeRequestDto.ChangeRequest> mine(@RequestHeader("X-User-Id") UUID userId) {
        return service.mine(userId);
    }

    @PostMapping("/change-requests")
    @ResponseStatus(HttpStatus.CREATED)
    ResidentChangeRequestDto.ChangeRequest create(@RequestHeader("X-User-Id") UUID userId,
                                                  @Valid @RequestBody ResidentChangeRequestDto.Create req) {
        return service.create(userId, req);
    }

    @DeleteMapping("/change-requests/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void cancel(@RequestHeader("X-User-Id") UUID userId, @PathVariable UUID id) { service.cancel(userId, id); }

    @GetMapping("/admin/change-requests")
    List<ResidentChangeRequestDto.ChangeRequest> adminList(@RequestHeader(value = "X-Roles", required = false) String roles,
                                                           @RequestParam(required = false) String status) {
        return service.adminList(roles, status);
    }

    @PostMapping("/admin/change-requests/{id}/approve")
    ResidentChangeRequestDto.ChangeRequest approve(@RequestHeader("X-User-Id") UUID reviewerId,
                                                   @RequestHeader(value = "X-Roles", required = false) String roles,
                                                   @PathVariable UUID id,
                                                   @Valid @RequestBody(required = false) ResidentChangeRequestDto.Approve req) {
        return service.approve(id, req == null ? null : req.note(), reviewerId, roles);
    }

    @PostMapping("/admin/change-requests/{id}/reject")
    ResidentChangeRequestDto.ChangeRequest reject(@RequestHeader("X-User-Id") UUID reviewerId,
                                                  @RequestHeader(value = "X-Roles", required = false) String roles,
                                                  @PathVariable UUID id,
                                                  @Valid @RequestBody ResidentChangeRequestDto.Reject req) {
        return service.reject(id, req.note().trim(), reviewerId, roles);
    }
}
