package vn.edu.srp.residence.controller;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;
import vn.edu.srp.residence.dto.MaintenanceScheduleDto;
import vn.edu.srp.residence.service.MaintenanceScheduleService;

@RestController
@RequestMapping("/resident")
class MaintenanceScheduleController {
    private final MaintenanceScheduleService service;

    MaintenanceScheduleController(MaintenanceScheduleService service) { this.service = service; }

    @PostMapping("/admin/schedules")
    @ResponseStatus(HttpStatus.CREATED)
    MaintenanceScheduleDto.Schedule create(@RequestHeader("X-User-Id") UUID managerId,
                                           @Valid @RequestBody MaintenanceScheduleDto.Create req) {
        return service.create(managerId, req);
    }

    @GetMapping("/admin/schedules")
    List<MaintenanceScheduleDto.Schedule> adminList() { return service.adminList(); }

    @PostMapping("/admin/schedules/{id}/cancel")
    MaintenanceScheduleDto.Schedule cancel(@PathVariable UUID id) { return service.cancel(id); }

    @GetMapping("/schedules")
    List<MaintenanceScheduleDto.Schedule> mine(@RequestHeader("X-User-Id") UUID userId) { return service.forResident(userId); }
}
