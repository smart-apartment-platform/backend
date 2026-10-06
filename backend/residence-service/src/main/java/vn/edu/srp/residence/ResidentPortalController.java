package vn.edu.srp.residence;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/resident")
public class ResidentPortalController {
    private final ResidentPortalService service;

    ResidentPortalController(ResidentPortalService service) { this.service = service; }

    @GetMapping("/overview")
    ResidentPortalDto.Overview overview(@RequestHeader("X-User-Id") UUID userId) { return service.overview(userId); }

    @GetMapping("/apartment")
    ResidentPortalDto.ApartmentView apartment(@RequestHeader("X-User-Id") UUID userId) { return service.apartment(userId); }

    @PostMapping("/vehicles")
    @ResponseStatus(HttpStatus.CREATED)
    ResidentPortalDto.Vehicle createVehicle(@RequestHeader("X-User-Id") UUID userId,
                                             @Valid @RequestBody ResidentVehicleDto.CreateRequest req) { return service.createVehicle(userId, req); }

    @PatchMapping("/vehicles/{id}")
    ResidentPortalDto.Vehicle updateVehicle(@RequestHeader("X-User-Id") UUID userId, @PathVariable UUID id,
                                             @Valid @RequestBody ResidentVehicleDto.CreateRequest req) {
        return service.updateVehicle(userId, id, req);
    }

    @DeleteMapping("/vehicles/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteVehicle(@RequestHeader("X-User-Id") UUID userId, @PathVariable UUID id) { service.deleteVehicle(userId, id); }

    @GetMapping("/admin/vehicles")
    List<ResidentPortalDto.AdminVehicle> adminVehicles() { return service.adminVehicles(); }

    @PostMapping("/admin/vehicles")
    @ResponseStatus(HttpStatus.CREATED)
    ResidentPortalDto.AdminVehicle createAdminVehicle(@Valid @RequestBody ResidentPortalDto.CreateAdminVehicleRequest req) {
        return service.createAdminVehicle(req);
    }

    @PatchMapping("/admin/vehicles/{id}")
    ResidentPortalDto.AdminVehicle updateAdminVehicle(@PathVariable UUID id,
                                                       @Valid @RequestBody ResidentPortalDto.UpdateAdminVehicleRequest req) {
        return service.updateAdminVehicle(id, req);
    }

    @PatchMapping("/admin/vehicles/{id}/status")
    ResidentPortalDto.AdminVehicle updateAdminVehicleStatus(@PathVariable UUID id,
                                                             @Valid @RequestBody ResidentPortalDto.UpdateAdminVehicleStatusRequest req) {
        return service.updateAdminVehicleStatus(id, req);
    }

    @DeleteMapping("/admin/vehicles/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteAdminVehicle(@PathVariable UUID id) { service.deleteAdminVehicle(id); }

    @GetMapping("/visitors")
    List<ResidentPortalDto.Visitor> visitors(@RequestHeader("X-User-Id") UUID userId) { return service.visitors(userId); }

    @PostMapping("/visitors")
    @ResponseStatus(HttpStatus.CREATED)
    ResidentPortalDto.Visitor createVisitor(@RequestHeader("X-User-Id") UUID userId,
                                             @Valid @RequestBody ResidentPortalDto.CreateVisitorRequest req) { return service.createVisitor(userId, req); }

    @DeleteMapping("/visitors/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void cancelVisitor(@RequestHeader("X-User-Id") UUID userId, @PathVariable UUID id) { service.cancelVisitor(userId, id); }

    @PatchMapping("/visitors/{id}/decision")
    ResidentPortalDto.Visitor decideVisitor(@RequestHeader("X-User-Id") UUID userId, @PathVariable UUID id,
                                             @Valid @RequestBody ResidentPortalDto.DeliveryDecisionRequest request) {
        return service.decideDelivery(userId, id, request);
    }

    @GetMapping("/requests")
    List<ResidentPortalDto.ServiceRequest> requests(@RequestHeader("X-User-Id") UUID userId) { return service.requests(userId); }

    @PostMapping("/requests")
    @ResponseStatus(HttpStatus.CREATED)
    ResidentPortalDto.ServiceRequest createRequest(@RequestHeader("X-User-Id") UUID userId,
                                                   @Valid @RequestBody ResidentPortalDto.CreateServiceRequest req) { return service.createRequest(userId, req); }

    @DeleteMapping("/requests/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void cancelRequest(@RequestHeader("X-User-Id") UUID userId, @PathVariable UUID id) { service.cancelRequest(userId, id); }

    @GetMapping("/notifications")
    List<ResidentPortalDto.Notification> notifications(@RequestHeader("X-User-Id") UUID userId) { return service.notifications(userId); }

    @PostMapping("/notifications/{id}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void readNotification(@RequestHeader("X-User-Id") UUID userId, @PathVariable UUID id) { service.markNotificationRead(userId, id); }

    @PostMapping("/notifications/read-all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void readAllNotifications(@RequestHeader("X-User-Id") UUID userId) { service.markAllNotificationsRead(userId); }

    @GetMapping("/facilities")
    List<ResidentPortalDto.Facility> facilities() { return service.facilities(); }

    @GetMapping("/admin/facilities")
    List<ResidentPortalDto.Facility> adminFacilities() { return service.adminFacilities(); }

    @GetMapping("/bookings")
    List<ResidentPortalDto.Booking> bookings(@RequestHeader("X-User-Id") UUID userId) { return service.bookings(userId); }

    @PostMapping("/facilities/{facilityId}/book")
    @ResponseStatus(HttpStatus.CREATED)
    ResidentPortalDto.Booking createBooking(@RequestHeader("X-User-Id") UUID userId, @PathVariable UUID facilityId,
                                             @Valid @RequestBody ResidentPortalDto.CreateBookingRequest req) { return service.createBooking(userId, facilityId, req); }

    @DeleteMapping("/bookings/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void cancelBooking(@RequestHeader("X-User-Id") UUID userId, @PathVariable UUID id) { service.cancelBooking(userId, id); }

    @GetMapping("/admin/bookings")
    List<ResidentPortalDto.AdminBooking> adminBookings() { return service.adminBookings(); }

    @PatchMapping("/admin/bookings/{id}")
    ResidentPortalDto.AdminBooking updateBookingStatus(@PathVariable UUID id,
                                                        @Valid @RequestBody ResidentPortalDto.UpdateBookingStatusRequest req) {
        return service.updateBookingStatus(id, req);
    }

    @PostMapping("/assistant")
    ResidentPortalDto.AssistantResponse assistant(@RequestHeader("X-User-Id") UUID userId,
                                                   @Valid @RequestBody ResidentPortalDto.AssistantRequest req) { return service.answer(userId, req); }

    // Chỉ access-service gọi qua mạng Docker; gateway không expose đường dẫn nội bộ này.
    @GetMapping("/internal/visitors/verify")
    ResidentPortalDto.AccessVerification verifyVisitorAccess(@RequestParam String accessCode,
                                                              @RequestParam String direction) {
        return service.verifyVisitorAccess(accessCode, direction);
    }

    /**
     * Read model tối thiểu cho access-service tra cứu tại chốt.
     * Hai endpoint này chỉ được gọi trực tiếp giữa các service; gateway chặn
     * toàn bộ đường dẫn /resident/internal/**.
     */
    @GetMapping("/internal/security/residents")
    List<ResidentPortalDto.SecurityResident> securityResidents(@RequestParam(defaultValue = "") String query) {
        return service.securityResidents(query);
    }

    /**
     * Tra cuu MOT cu dan theo id. Luong quet mat chi co resident_id nen khong dung
     * duoc endpoint tim theo ten/CCCD/can ho o tren. Tra ca cu dan da chuyen di —
     * xem chu thich tai ResidentPortalService.securityResidentById.
     */
    @GetMapping("/internal/security/residents/{id}")
    ResidentPortalDto.SecurityResident securityResidentById(@PathVariable UUID id) {
        return service.securityResidentById(id);
    }

    @GetMapping("/internal/security/vehicles")
    List<ResidentPortalDto.SecurityVehicle> securityVehicles(@RequestParam(defaultValue = "") String query) {
        return service.securityVehicles(query);
    }

    @GetMapping("/internal/security/visitors")
    List<ResidentPortalDto.SecurityVisitor> securityVisitors(@RequestParam(defaultValue = "") String query,
                                                              @RequestParam(defaultValue = "ALL") String kind) {
        return service.securityVisitors(query, kind);
    }

    @PostMapping("/internal/security/deliveries")
    @ResponseStatus(HttpStatus.CREATED)
    ResidentPortalDto.SecurityVisitor createSecurityDelivery(@Valid @RequestBody ResidentPortalDto.CreateSecurityDeliveryRequest request) {
        return service.createSecurityDelivery(request);
    }

    @GetMapping("/internal/security/deliveries")
    List<ResidentPortalDto.SecurityVisitor> securityDeliveries() { return service.securityDeliveries(); }

    @PatchMapping("/internal/security/deliveries/{id}")
    ResidentPortalDto.SecurityVisitor updateSecurityDelivery(@PathVariable UUID id,
                                                               @Valid @RequestBody ResidentPortalDto.SecurityDeliveryActionRequest request) {
        return service.updateSecurityDelivery(id, request);
    }

    @GetMapping("/internal/shippers/verify")
    ResidentPortalDto.AccessVerification verifyShipperAccess(@RequestParam String accessCode,
                                                              @RequestParam String direction) {
        return service.verifyShipperAccess(accessCode, direction);
    }

    // Các endpoint dưới đây là nguồn tạo dữ liệu cho portal, chỉ gateway ADMIN/MANAGER được gọi.
    @PostMapping("/admin/notifications")
    @ResponseStatus(HttpStatus.CREATED)
    ResidentPortalDto.Notification createNotification(@Valid @RequestBody ResidentPortalDto.CreateNotificationRequest req) { return service.createNotification(req); }

    @GetMapping("/admin/notifications")
    List<ResidentPortalDto.AdminNotification> adminNotifications() { return service.adminNotifications(); }

    @GetMapping("/admin/overview")
    ResidentPortalDto.AdminOverview adminOverview() { return service.adminOverview(); }

    @PostMapping("/admin/assistant")
    ResidentPortalDto.AssistantResponse adminAssistant(@Valid @RequestBody ResidentPortalDto.AssistantRequest req) {
        return service.adminAnswer(req);
    }

    @GetMapping("/admin/visitors")
    List<ResidentPortalDto.AdminVisitor> adminVisitors() { return service.adminVisitors(); }

    @PatchMapping("/admin/visitors/{id}")
    ResidentPortalDto.AdminVisitor updateVisitorStatus(@PathVariable UUID id,
                                                        @Valid @RequestBody ResidentPortalDto.UpdateVisitorStatusRequest req) {
        return service.updateVisitorStatus(id, req);
    }

    @GetMapping("/admin/requests")
    List<ResidentPortalDto.AdminServiceRequest> adminRequests() { return service.adminRequests(); }

    @PatchMapping("/admin/requests/{id}")
    ResidentPortalDto.AdminServiceRequest updateRequestStatus(@PathVariable UUID id,
                                                               @Valid @RequestBody ResidentPortalDto.UpdateServiceRequestStatus req) {
        return service.updateRequestStatus(id, req);
    }

    @PostMapping("/admin/facilities")
    @ResponseStatus(HttpStatus.CREATED)
    ResidentPortalDto.Facility createFacility(@Valid @RequestBody ResidentPortalDto.CreateFacilityRequest req) {
        return service.createFacility(req.name(), req.description(), req.location(), req.openTime(), req.closeTime(), req.bookingRequired(), req.imageUrl());
    }

    @PutMapping("/admin/facilities/{facilityId}")
    ResidentPortalDto.Facility updateFacility(@PathVariable UUID facilityId,
                                               @Valid @RequestBody ResidentPortalDto.UpdateFacilityRequest req) {
        return service.updateFacility(facilityId, req);
    }

    @DeleteMapping("/admin/facilities/{facilityId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deactivateFacility(@PathVariable UUID facilityId) { service.deactivateFacility(facilityId); }

    @PostMapping("/admin/facilities/{facilityId}/activate")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void activateFacility(@PathVariable UUID facilityId) { service.activateFacility(facilityId); }
}
