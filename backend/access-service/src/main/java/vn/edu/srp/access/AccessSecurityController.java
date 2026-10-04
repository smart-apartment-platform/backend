package vn.edu.srp.access;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/security")
public class AccessSecurityController {
    private final AccessSecurityService service;

    AccessSecurityController(AccessSecurityService service) { this.service = service; }

    @GetMapping("/dashboard")
    AccessDto.Dashboard dashboard() { return service.dashboard(); }

    @PostMapping("/assistant")
    AccessDto.AssistantResponse assistant(@Valid @RequestBody AccessDto.AssistantRequest request) {
        return service.assistant(request);
    }

    @GetMapping("/access-events")
    List<AccessDto.AccessEventResponse> events(@RequestParam(required = false) String query) { return service.events(query); }

    @GetMapping("/residents")
    List<AccessDto.ResidentLookup> residents(@RequestParam(required = false) String query) {
        return service.residentLookup(query);
    }

    @GetMapping("/vehicles")
    List<AccessDto.VehicleLookup> vehicles(@RequestParam(required = false) String query) {
        return service.vehicleLookup(query);
    }

    @GetMapping("/visitors")
    List<AccessDto.VisitorLookup> visitors(@RequestParam(required = false) String query,
                                           @RequestParam(defaultValue = "ALL") String kind) {
        return service.visitorLookup(query, kind);
    }

    @PostMapping("/deliveries")
    @ResponseStatus(HttpStatus.CREATED)
    AccessDto.VisitorLookup createDelivery(@Valid @RequestBody AccessDto.CreateDeliveryRequest request) {
        return service.createDelivery(request);
    }

    @GetMapping("/deliveries")
    List<AccessDto.VisitorLookup> deliveries() { return service.deliveries(); }

    @PatchMapping("/deliveries/{id}")
    AccessDto.VisitorLookup updateDelivery(@PathVariable UUID id,
                                            @Valid @RequestBody AccessDto.DeliveryActionRequest request) {
        return service.updateDelivery(id, request);
    }

    @PostMapping("/access-events/verify")
    @ResponseStatus(HttpStatus.CREATED)
    AccessDto.AccessEventResponse verify(@RequestHeader("X-User-Id") UUID operatorId,
                                         @Valid @RequestBody AccessDto.VerifyRequest request) {
        return service.verify(request, operatorId);
    }

    @GetMapping("/incidents")
    List<AccessDto.IncidentResponse> incidents() { return service.incidents(); }

    @PostMapping("/incidents")
    @ResponseStatus(HttpStatus.CREATED)
    AccessDto.IncidentResponse createIncident(@RequestHeader("X-User-Id") UUID reporterId,
                                              @Valid @RequestBody AccessDto.CreateIncidentRequest request) {
        return service.createIncident(request, reporterId);
    }

    @PatchMapping("/incidents/{id}")
    AccessDto.IncidentResponse updateIncident(@PathVariable UUID id,
                                              @Valid @RequestBody AccessDto.UpdateIncidentRequest request) {
        return service.updateIncident(id, request);
    }

    @GetMapping("/cameras")
    List<AccessDto.CameraResponse> cameras() { return service.cameras(); }

    @PostMapping("/cameras")
    @ResponseStatus(HttpStatus.CREATED)
    AccessDto.CameraResponse createCamera(@Valid @RequestBody AccessDto.CameraRequest request) {
        return service.createCamera(request);
    }

    @PatchMapping("/cameras/{id}")
    AccessDto.CameraResponse updateCamera(@PathVariable UUID id,
                                          @Valid @RequestBody AccessDto.CameraRequest request) {
        return service.updateCamera(id, request);
    }

    @DeleteMapping("/cameras/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteCamera(@PathVariable UUID id) { service.deleteCamera(id); }
}
