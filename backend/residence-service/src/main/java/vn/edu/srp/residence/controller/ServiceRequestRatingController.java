package vn.edu.srp.residence.controller;

import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;
import vn.edu.srp.residence.dto.ResidentPortalDto;
import vn.edu.srp.residence.service.ServiceRequestDetailService;

@RestController
@RequestMapping("/resident/requests")
class ServiceRequestRatingController {
    private final ServiceRequestDetailService details;

    ServiceRequestRatingController(ServiceRequestDetailService details) { this.details = details; }

    @PostMapping("/{id}/rating")
    ResidentPortalDto.ServiceRequest rate(@RequestHeader("X-User-Id") UUID userId, @PathVariable UUID id,
                                          @Valid @RequestBody ResidentPortalDto.RateServiceRequest req) {
        return details.rate(userId, id, req);
    }
}
