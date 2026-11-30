package vn.edu.srp.residence.controller;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import vn.edu.srp.common.web.PageResponse;
import vn.edu.srp.residence.dto.CreateEmergencyRequest;
import vn.edu.srp.residence.dto.EmergencyResponse;
import vn.edu.srp.residence.dto.ResolveEmergencyRequest;

import java.util.List;
import java.util.UUID;
import vn.edu.srp.residence.service.EmergencyService;
import vn.edu.srp.residence.entity.EmergencyStatus;

/**
 * Ca khan cap (spec 2026-10-05 muc 5). Hai nhom duong dan, phan quyen o gateway:
 * {@code /resident/emergencies/**} cho cu dan, {@code /emergencies/**} cho bao ve (ghi) va
 * bao ve + quan ly (doc).
 */
@RestController
public class EmergencyController {

    private final EmergencyService service;

    EmergencyController(EmergencyService service) {
        this.service = service;
    }

    @PostMapping("/resident/emergencies")
    @ResponseStatus(HttpStatus.CREATED)
    EmergencyResponse raise(@RequestHeader("X-User-Id") UUID userId,
                            @Valid @RequestBody CreateEmergencyRequest req) {
        return service.raise(userId, req);
    }

    @GetMapping("/resident/emergencies/active")
    ResponseEntity<EmergencyResponse> current(@RequestHeader("X-User-Id") UUID userId) {
        return service.current(userId).map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PostMapping("/resident/emergencies/{id}/cancel")
    EmergencyResponse cancel(@PathVariable UUID id, @RequestHeader("X-User-Id") UUID userId) {
        return service.cancel(id, userId);
    }

    @GetMapping("/emergencies/active")
    List<EmergencyResponse> active() {
        return service.active();
    }

    @GetMapping("/emergencies")
    PageResponse<EmergencyResponse> history(@RequestParam(required = false) EmergencyStatus status,
                                            @RequestParam(required = false) Integer page,
                                            @RequestParam(required = false) Integer size) {
        return service.history(status, page, size);
    }

    @PostMapping("/emergencies/{id}/acknowledge")
    EmergencyResponse acknowledge(@PathVariable UUID id, @RequestHeader("X-User-Id") UUID userId) {
        return service.acknowledge(id, userId);
    }

    @PostMapping("/emergencies/{id}/resolve")
    EmergencyResponse resolve(@PathVariable UUID id, @RequestHeader("X-User-Id") UUID userId,
                              @Valid @RequestBody(required = false) ResolveEmergencyRequest req) {
        return service.resolve(id, userId, req == null ? null : req.note());
    }
}
