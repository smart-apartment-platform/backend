package vn.edu.srp.access;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

@Service
public class AccessSecurityService {
    private static final Set<String> DECISIONS = Set.of("ALLOWED", "DENIED");
    private static final Set<String> DIRECTIONS = Set.of("IN", "OUT");
    private static final Set<String> INCIDENT_STATUSES = Set.of("OPEN", "INVESTIGATING", "RESOLVED", "DISMISSED");

    private final AccessEventRepository events;
    private final SecurityIncidentRepository incidents;

    AccessSecurityService(AccessEventRepository events, SecurityIncidentRepository incidents) {
        this.events = events;
        this.incidents = incidents;
    }

    @Transactional(readOnly = true)
    public AccessDto.Dashboard dashboard() {
        List<AccessEvent> recent = events.findTop100ByOrderByOccurredAtDesc();
        long allowed = recent.stream().filter(e -> "ALLOWED".equals(e.getDecision())).count();
        long denied = recent.stream().filter(e -> "DENIED".equals(e.getDecision())).count();
        long activePeople = recent.stream().filter(e -> "ALLOWED".equals(e.getDecision()) && "IN".equals(e.getDirection())).count()
                - recent.stream().filter(e -> "ALLOWED".equals(e.getDecision()) && "OUT".equals(e.getDirection())).count();
        return new AccessDto.Dashboard(recent.size(), allowed, denied,
                incidents.countByStatusIn(List.of("OPEN", "INVESTIGATING")), Math.max(activePeople, 0));
    }

    @Transactional(readOnly = true)
    public List<AccessDto.AccessEventResponse> events(String query) {
        String normalized = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        return events.findTop100ByOrderByOccurredAtDesc().stream()
                .filter(event -> normalized.isBlank()
                        || event.getSubjectName().toLowerCase(Locale.ROOT).contains(normalized)
                        || event.getIdentifier().toLowerCase(Locale.ROOT).contains(normalized)
                        || (event.getApartmentCode() != null && event.getApartmentCode().toLowerCase(Locale.ROOT).contains(normalized)))
                .map(this::eventDto).toList();
    }

    @Transactional
    public AccessDto.AccessEventResponse verify(AccessDto.VerifyRequest request, UUID operatorId) {
        String decision = upper(request.decision());
        String direction = upper(request.direction());
        if (!DECISIONS.contains(decision)) throw new AccessApiException(HttpStatus.BAD_REQUEST, "quyết định truy cập không hợp lệ");
        if (!DIRECTIONS.contains(direction)) throw new AccessApiException(HttpStatus.BAD_REQUEST, "chiều ra vào không hợp lệ");
        AccessEvent saved = events.save(new AccessEvent(upper(request.subjectType()), request.subjectName().trim(),
                request.identifier().trim(), clean(request.apartmentCode()), upper(request.accessMethod()), direction,
                decision, clean(request.note()), operatorId));
        return eventDto(saved);
    }

    @Transactional(readOnly = true)
    public List<AccessDto.IncidentResponse> incidents() {
        return incidents.findTop100ByOrderByCreatedAtDesc().stream().map(this::incidentDto).toList();
    }

    @Transactional
    public AccessDto.IncidentResponse createIncident(AccessDto.CreateIncidentRequest request, UUID reporterId) {
        SecurityIncident saved = incidents.save(new SecurityIncident(request.title().trim(), upper(request.incidentType()),
                upper(request.severity()), request.location().trim(), request.description().trim(), reporterId));
        return incidentDto(saved);
    }

    @Transactional
    public AccessDto.IncidentResponse updateIncident(UUID id, AccessDto.UpdateIncidentRequest request) {
        String status = upper(request.status());
        if (!INCIDENT_STATUSES.contains(status)) throw new AccessApiException(HttpStatus.BAD_REQUEST, "trạng thái sự cố không hợp lệ");
        SecurityIncident incident = incidents.findById(id)
                .orElseThrow(() -> new AccessApiException(HttpStatus.NOT_FOUND, "không tìm thấy sự cố"));
        incident.updateStatus(status);
        return incidentDto(incidents.save(incident));
    }

    private AccessDto.AccessEventResponse eventDto(AccessEvent event) {
        return new AccessDto.AccessEventResponse(event.getId(), event.getSubjectType(), event.getSubjectName(),
                event.getIdentifier(), event.getApartmentCode(), event.getAccessMethod(), event.getDirection(),
                event.getDecision(), event.getNote(), event.getOccurredAt());
    }

    private AccessDto.IncidentResponse incidentDto(SecurityIncident incident) {
        return new AccessDto.IncidentResponse(incident.getId(), incident.getTitle(), incident.getIncidentType(),
                incident.getSeverity(), incident.getLocation(), incident.getDescription(), incident.getStatus(),
                incident.getCreatedAt(), incident.getUpdatedAt());
    }

    private String upper(String value) { return value.trim().toUpperCase(Locale.ROOT); }
    private String clean(String value) { return value == null || value.isBlank() ? null : value.trim(); }
}
