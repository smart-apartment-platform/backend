package vn.edu.srp.residence.controller;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;
import vn.edu.srp.residence.entity.Lease;
import vn.edu.srp.residence.dto.LeaseDto;
import vn.edu.srp.residence.service.LeaseService;

/** P0-4 hop dong thue. Gateway cho RESIDENT GET /residence/** nen LeaseService tu kiem X-Roles. */
@RestController
@RequestMapping("/leases")
class LeaseController {
    private final LeaseService service;

    LeaseController(LeaseService service) { this.service = service; }

    @GetMapping
    List<LeaseDto.Lease> list(@RequestHeader(value = "X-Roles", required = false) String roles,
                              @RequestParam(required = false) String status,
                              @RequestParam(required = false) String apartmentCode,
                              @RequestParam(required = false) Integer expiringWithinDays,
                              @RequestParam(required = false) String q) {
        return service.list(roles, status, apartmentCode, expiringWithinDays, q);
    }

    @GetMapping("/{id}")
    LeaseDto.Lease get(@RequestHeader(value = "X-Roles", required = false) String roles, @PathVariable UUID id) {
        return service.get(roles, id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    LeaseDto.Lease create(@RequestHeader(value = "X-Roles", required = false) String roles,
                          @Valid @RequestBody LeaseDto.Upsert req) {
        return service.create(roles, req);
    }

    @PutMapping("/{id}")
    LeaseDto.Lease update(@RequestHeader(value = "X-Roles", required = false) String roles, @PathVariable UUID id,
                          @Valid @RequestBody LeaseDto.Upsert req) {
        return service.update(roles, id, req);
    }

    @PostMapping("/{id}/terminate")
    LeaseDto.Lease terminate(@RequestHeader(value = "X-Roles", required = false) String roles, @PathVariable UUID id,
                             @Valid @RequestBody LeaseDto.Terminate req) {
        return service.terminate(roles, id, req);
    }
}
