package vn.edu.srp.residence.controller;

import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.edu.srp.residence.dto.RegisterTemporaryResidenceRequest;
import vn.edu.srp.residence.dto.TemporaryResidenceReadinessResponse;
import vn.edu.srp.residence.dto.TemporaryResidenceRegistrationResponse;

import java.util.List;
import java.util.UUID;
import vn.edu.srp.residence.service.TemporaryResidenceService;

/** Các thao tác kiểm tra hồ sơ và đăng ký tạm trú dành cho ADMIN/MANAGER. */
@RestController
@RequestMapping("/residents")
public class TemporaryResidenceController {

    private final TemporaryResidenceService service;

    TemporaryResidenceController(TemporaryResidenceService service) {
        this.service = service;
    }

    @GetMapping("/admin/temporary-residence/readiness")
    List<TemporaryResidenceReadinessResponse> readiness(@RequestHeader("X-Roles") String roles) {
        return service.readiness(roles);
    }

    @PostMapping("/{residentId}/temporary-residence")
    TemporaryResidenceRegistrationResponse register(
            @RequestHeader("X-Roles") String roles,
            @PathVariable UUID residentId,
            @Valid @RequestBody RegisterTemporaryResidenceRequest request) {
        return service.register(roles, residentId, request);
    }
}
