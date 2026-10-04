package vn.edu.srp.access;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

@Service
public class AccessSecurityService {
    private static final Set<String> DECISIONS = Set.of("ALLOWED", "DENIED");
    private static final Set<String> DIRECTIONS = Set.of("IN", "OUT");

    /**
     * Phuong thuc do MAY ghi — client khong duoc gui len. Moi phuong thuc o day co
     * mot factory rieng trong AccessEvent dat kem cac cot rang buoc cua no:
     * GATE_SCAN chiem mot o trong index "mot ma mot lan" cua ma khach, con FACE_SCAN
     * mang match_score. Constructor 9 tham so cua AccessEvent la public nen neu
     * khong chan o day, client tu khai accessMethod="FACE_SCAN" la ghi duoc dong
     * FACE_SCAN voi match_score NULL — lam hong chinh du lieu FAR/FRR ma V6 sinh ra
     * de bao ve.
     */
    private static final Set<String> PHUONG_THUC_MAY_GHI = Set.of("GATE_SCAN", "FACE_SCAN");
    private static final Set<String> INCIDENT_STATUSES = Set.of("OPEN", "INVESTIGATING", "RESOLVED", "DISMISSED");
    private static final Set<String> CAMERA_STATUSES = Set.of("ONLINE", "OFFLINE", "MAINTENANCE");
    private static final Set<String> CAMERA_RESOLUTIONS = Set.of("720P", "1080P", "2K", "4K");
    private static final ParameterizedTypeReference<List<AccessDto.ResidentLookup>> RESIDENT_LOOKUP_TYPE =
            new ParameterizedTypeReference<>() { };
    private static final ParameterizedTypeReference<List<AccessDto.VehicleLookup>> VEHICLE_LOOKUP_TYPE =
            new ParameterizedTypeReference<>() { };
    private static final ParameterizedTypeReference<List<AccessDto.VisitorLookup>> VISITOR_LOOKUP_TYPE =
            new ParameterizedTypeReference<>() { };

    private final AccessEventRepository events;
    private final SecurityIncidentRepository incidents;
    private final SecurityCameraRepository cameras;
    private final RestClient residenceClient = RestClient.create();

    @Value("${services.residence-uri:http://localhost:8082}")
    private String residenceServiceUri;

    AccessSecurityService(AccessEventRepository events, SecurityIncidentRepository incidents,
                          SecurityCameraRepository cameras) {
        this.events = events;
        this.incidents = incidents;
        this.cameras = cameras;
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

    /** Trợ lý nghiệp vụ cho bảo vệ, chỉ tổng hợp nhật ký/sự cố đã lưu trong access-service. */
    @Transactional(readOnly = true)
    public AccessDto.AssistantResponse assistant(AccessDto.AssistantRequest request) {
        String question = Normalizer.normalize(request.question(), Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT);
        List<AccessEvent> recent = events.findTop100ByOrderByOccurredAtDesc();
        if (question.contains("su co") || question.contains("canh bao") || question.contains("incident")) {
            long open = incidents.countByStatusIn(List.of("OPEN", "INVESTIGATING"));
            return new AccessDto.AssistantResponse("Hiện có " + open + " sự cố đang mở hoặc đang xử lý."
                    + " Vào mục Ghi nhận sự cố để xem chi tiết và cập nhật trạng thái.");
        }
        if (question.contains("tu choi") || question.contains("bi chan") || question.contains("denied")) {
            long denied = recent.stream().filter(event -> "DENIED".equals(event.getDecision())).count();
            return new AccessDto.AssistantResponse("Trong 100 lượt kiểm tra gần nhất có " + denied
                    + " lượt bị từ chối. Hãy xem Lịch sử ra/vào để lọc theo đối tượng và lý do.");
        }
        if (question.contains("dang co mat") || question.contains("hien co mat") || question.contains("active")) {
            long active = recent.stream().filter(event -> "ALLOWED".equals(event.getDecision()) && "IN".equals(event.getDirection())).count()
                    - recent.stream().filter(event -> "ALLOWED".equals(event.getDecision()) && "OUT".equals(event.getDirection())).count();
            return new AccessDto.AssistantResponse("Theo 100 lượt gần nhất, số lượt vào chưa có lượt ra tương ứng là "
                    + Math.max(active, 0) + ". Đây là số ước tính từ nhật ký, cần đối chiếu thực tế tại chốt.");
        }
        long allowed = recent.stream().filter(event -> "ALLOWED".equals(event.getDecision())).count();
        long denied = recent.stream().filter(event -> "DENIED".equals(event.getDecision())).count();
        return new AccessDto.AssistantResponse("Trong 100 lượt kiểm tra gần nhất: " + allowed
                + " lượt được phép, " + denied + " lượt bị từ chối và "
                + incidents.countByStatusIn(List.of("OPEN", "INVESTIGATING")) + " sự cố đang mở."
                + " Bạn có thể hỏi về sự cố, lượt bị từ chối hoặc số người đang có mặt.");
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

    @Transactional(readOnly = true)
    public List<AccessDto.ResidentLookup> residentLookup(String query) {
        return getResidenceLookup("/resident/internal/security/residents", query, RESIDENT_LOOKUP_TYPE);
    }

    @Transactional(readOnly = true)
    public List<AccessDto.VehicleLookup> vehicleLookup(String query) {
        return getResidenceLookup("/resident/internal/security/vehicles", query, VEHICLE_LOOKUP_TYPE);
    }

    @Transactional(readOnly = true)
    public List<AccessDto.VisitorLookup> visitorLookup(String query, String kind) {
        String normalizedKind = kind == null ? "ALL" : kind.trim().toUpperCase(Locale.ROOT);
        if (!Set.of("ALL", "VISITOR", "SHIPPER").contains(normalizedKind)) {
            throw new AccessApiException(HttpStatus.BAD_REQUEST, "loại khách tra cứu không hợp lệ");
        }
        return getResidenceLookup("/resident/internal/security/visitors?kind=" + normalizedKind,
                query, VISITOR_LOOKUP_TYPE);
    }

    @Transactional
    public AccessDto.VisitorLookup createDelivery(AccessDto.CreateDeliveryRequest request) {
        try {
            AccessDto.VisitorLookup result = residenceClient.post()
                    .uri(residenceServiceUri + "/resident/internal/security/deliveries")
                    .body(request)
                    .retrieve()
                    .body(AccessDto.VisitorLookup.class);
            if (result == null) throw new AccessApiException(HttpStatus.BAD_GATEWAY, "Dịch vụ cư dân không trả về phiếu giao hàng.");
            return result;
        } catch (RestClientException error) {
            throw new AccessApiException(HttpStatus.SERVICE_UNAVAILABLE, "Không thể kết nối dịch vụ cư dân để tạo phiếu giao hàng.");
        }
    }

    @Transactional(readOnly = true)
    public List<AccessDto.VisitorLookup> deliveries() {
        try {
            List<AccessDto.VisitorLookup> result = residenceClient.get()
                    .uri(residenceServiceUri + "/resident/internal/security/deliveries")
                    .retrieve()
                    .body(VISITOR_LOOKUP_TYPE);
            return result == null ? List.of() : result;
        } catch (RestClientException error) {
            throw new AccessApiException(HttpStatus.SERVICE_UNAVAILABLE, "Không thể kết nối dịch vụ cư dân để tải phiếu giao hàng.");
        }
    }

    @Transactional
    public AccessDto.VisitorLookup updateDelivery(UUID deliveryId, AccessDto.DeliveryActionRequest request) {
        try {
            AccessDto.VisitorLookup result = residenceClient.patch()
                    .uri(residenceServiceUri + "/resident/internal/security/deliveries/{id}", deliveryId)
                    .body(request)
                    .retrieve()
                    .body(AccessDto.VisitorLookup.class);
            if (result == null) throw new AccessApiException(HttpStatus.BAD_GATEWAY, "Dịch vụ cư dân không trả về phiếu giao hàng.");
            return result;
        } catch (RestClientException error) {
            throw new AccessApiException(HttpStatus.SERVICE_UNAVAILABLE, "Không thể kết nối dịch vụ cư dân để cập nhật phiếu giao hàng.");
        }
    }

    @Transactional
    public AccessDto.AccessEventResponse verify(AccessDto.VerifyRequest request, UUID operatorId) {
        String subjectType = upper(request.subjectType());
        String decision = upper(request.decision());
        String direction = upper(request.direction());
        String accessMethod = upper(request.accessMethod());
        if (!DECISIONS.contains(decision)) throw new AccessApiException(HttpStatus.BAD_REQUEST, "quyết định truy cập không hợp lệ");
        if (!DIRECTIONS.contains(direction)) throw new AccessApiException(HttpStatus.BAD_REQUEST, "chiều ra vào không hợp lệ");
        if (PHUONG_THUC_MAY_GHI.contains(accessMethod)) throw new AccessApiException(HttpStatus.BAD_REQUEST, "phương thức ra vào này chỉ hệ thống được ghi");
        String subjectName = clean(request.subjectName());
        String apartmentCode = clean(request.apartmentCode());
        String note = clean(request.note());
        if ("VISITOR".equals(subjectType)) {
            VisitorVerification verification = verifyVisitor(request.identifier(), direction);
            decision = verification.allowed() ? "ALLOWED" : "DENIED";
            subjectName = verification.subjectName() == null ? "Khách chưa xác minh" : verification.subjectName();
            apartmentCode = verification.apartmentCode() == null ? apartmentCode : verification.apartmentCode();
            note = appendNote(note, verification.reason());
        } else if ("RESIDENT".equals(subjectType)) {
            SubjectVerification verification = verifyResident(request.identifier());
            decision = verification.allowed() ? "ALLOWED" : "DENIED";
            subjectName = verification.subjectName() == null ? "Cư dân chưa xác minh" : verification.subjectName();
            apartmentCode = verification.apartmentCode() == null ? apartmentCode : verification.apartmentCode();
            note = appendNote(note, verification.reason());
        } else if ("VEHICLE".equals(subjectType)) {
            SubjectVerification verification = verifyVehicle(request.identifier());
            decision = verification.allowed() ? "ALLOWED" : "DENIED";
            subjectName = verification.subjectName() == null ? "Phương tiện chưa xác minh" : verification.subjectName();
            apartmentCode = verification.apartmentCode() == null ? apartmentCode : verification.apartmentCode();
            note = appendNote(note, verification.reason());
        } else if ("SHIPPER".equals(subjectType)) {
            VisitorVerification verification = verifyShipper(request.identifier(), direction);
            decision = verification.allowed() ? "ALLOWED" : "DENIED";
            subjectName = verification.subjectName() == null ? "Shipper chưa xác minh" : verification.subjectName();
            apartmentCode = verification.apartmentCode() == null ? apartmentCode : verification.apartmentCode();
            note = appendNote(note, verification.reason());
        } else if (subjectName == null) {
            throw new AccessApiException(HttpStatus.BAD_REQUEST, "họ tên đối tượng không được để trống");
        }
        AccessEvent saved = events.save(new AccessEvent(subjectType, subjectName,
                request.identifier().trim(), apartmentCode, accessMethod, direction,
                decision, note, operatorId));
        return eventDto(saved);
    }

    private VisitorVerification verifyVisitor(String accessCode, String direction) {
        try {
            VisitorVerification result = residenceClient.get()
                .uri(residenceServiceUri + "/resident/internal/visitors/verify?accessCode={accessCode}&direction={direction}", accessCode, direction)
                    .retrieve().body(VisitorVerification.class);
            return result == null ? VisitorVerification.denied("Không nhận được kết quả xác minh mã ra vào.") : result;
        } catch (RestClientException error) {
            return VisitorVerification.denied("Không thể kết nối dịch vụ cư dân để xác minh mã ra vào.");
        }
    }

    private VisitorVerification verifyShipper(String accessCode, String direction) {
        try {
            VisitorVerification result = residenceClient.get()
                    .uri(residenceServiceUri + "/resident/internal/shippers/verify?accessCode={accessCode}&direction={direction}", accessCode, direction)
                    .retrieve().body(VisitorVerification.class);
            return result == null ? VisitorVerification.denied("Không nhận được kết quả xác minh shipper.") : result;
        } catch (RestClientException error) {
            return VisitorVerification.denied("Không thể kết nối dịch vụ cư dân để xác minh shipper.");
        }
    }

    private String appendNote(String current, String extra) {
        if (extra == null || extra.isBlank()) return current;
        return current == null || current.isBlank() ? extra : current + " · " + extra;
    }

    private record VisitorVerification(boolean allowed, String subjectName, String apartmentCode, String reason) {
        private static VisitorVerification denied(String reason) { return new VisitorVerification(false, null, null, reason); }
    }

    private SubjectVerification verifyResident(String idCard) {
        String normalized = clean(idCard);
        if (normalized == null) return SubjectVerification.denied("Chưa nhập số CCCD của cư dân.");
        AccessDto.ResidentLookup resident = residentLookup(normalized).stream()
                .filter(item -> normalized.equalsIgnoreCase(item.idCard()))
                .findFirst().orElse(null);
        if (resident == null) return SubjectVerification.denied("Không tìm thấy cư dân đang cư trú với số CCCD này.");
        if (!"ACTIVE".equalsIgnoreCase(resident.status())) {
            return new SubjectVerification(false, resident.fullName(), resident.apartmentCode(), "Cư dân đã chuyển đi.");
        }
        return new SubjectVerification(true, resident.fullName(), resident.apartmentCode(), "CCCD khớp cư dân đang cư trú.");
    }

    private SubjectVerification verifyVehicle(String licensePlate) {
        String normalized = clean(licensePlate);
        if (normalized == null) return SubjectVerification.denied("Chưa nhập biển số phương tiện.");
        AccessDto.VehicleLookup vehicle = vehicleLookup(normalized).stream()
                .filter(item -> normalized.equalsIgnoreCase(item.licensePlate()))
                .findFirst().orElse(null);
        if (vehicle == null) return SubjectVerification.denied("Không tìm thấy phương tiện đăng ký với biển số này.");
        if (!"APPROVED".equalsIgnoreCase(vehicle.status())) {
            return new SubjectVerification(false, vehicle.ownerName(), vehicle.apartmentCode(), "Phương tiện chưa được duyệt.");
        }
        return new SubjectVerification(true, vehicle.ownerName(), vehicle.apartmentCode(), "Biển số khớp phương tiện đã được duyệt.");
    }

    private <T> List<T> getResidenceLookup(String path, String query, ParameterizedTypeReference<List<T>> responseType) {
        String normalized = query == null ? "" : query.trim();
        if (normalized.length() < 2) return List.of();
        try {
            List<T> response = residenceClient.get()
                    .uri(residenceServiceUri + path + (path.contains("?") ? "&" : "?") + "query={query}", normalized)
                    .retrieve()
                    .body(responseType);
            return response == null ? List.of() : response;
        } catch (RestClientException error) {
            throw new AccessApiException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Không thể kết nối dữ liệu cư dân để tra cứu.");
        }
    }

    private record SubjectVerification(boolean allowed, String subjectName, String apartmentCode, String reason) {
        private static SubjectVerification denied(String reason) {
            return new SubjectVerification(false, null, null, reason);
        }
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

    @Transactional(readOnly = true)
    public List<AccessDto.CameraResponse> cameras() {
        return cameras.findAllByOrderByCreatedAtDesc().stream().map(this::cameraDto).toList();
    }

    @Transactional
    public AccessDto.CameraResponse createCamera(AccessDto.CameraRequest request) {
        CameraValues values = normalizeCamera(request);
        ensureCameraAvailable(values.name(), values.ipAddress(), null);
        return cameraDto(cameras.save(new SecurityCamera(values.name(), values.location(), values.status(),
                values.ipAddress(), values.resolution(), values.brand())));
    }

    @Transactional
    public AccessDto.CameraResponse updateCamera(UUID id, AccessDto.CameraRequest request) {
        SecurityCamera camera = cameras.findById(id)
                .orElseThrow(() -> new AccessApiException(HttpStatus.NOT_FOUND, "không tìm thấy camera"));
        CameraValues values = normalizeCamera(request);
        ensureCameraAvailable(values.name(), values.ipAddress(), id);
        camera.update(values.name(), values.location(), values.status(), values.ipAddress(),
                values.resolution(), values.brand());
        return cameraDto(cameras.save(camera));
    }

    @Transactional
    public void deleteCamera(UUID id) {
        if (!cameras.existsById(id)) {
            throw new AccessApiException(HttpStatus.NOT_FOUND, "không tìm thấy camera");
        }
        cameras.deleteById(id);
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

    private AccessDto.CameraResponse cameraDto(SecurityCamera camera) {
        return new AccessDto.CameraResponse(camera.getId(), camera.getName(), camera.getLocation(), camera.getStatus(),
                camera.getIpAddress(), camera.getResolution(), camera.getBrand(), camera.getCreatedAt(), camera.getUpdatedAt());
    }

    private CameraValues normalizeCamera(AccessDto.CameraRequest request) {
        String name = required(request.name(), "tên camera");
        String location = required(request.location(), "vị trí camera");
        String status = upper(request.status());
        String ipAddress = required(request.ipAddress(), "địa chỉ IP camera");
        String resolution = upper(request.resolution());
        String brand = required(request.brand(), "hãng camera");
        if (!CAMERA_STATUSES.contains(status)) {
            throw new AccessApiException(HttpStatus.BAD_REQUEST, "trạng thái camera không hợp lệ");
        }
        if (!CAMERA_RESOLUTIONS.contains(resolution)) {
            throw new AccessApiException(HttpStatus.BAD_REQUEST, "độ phân giải camera không hợp lệ");
        }
        return new CameraValues(name, location, status, ipAddress, resolution, brand);
    }

    private void ensureCameraAvailable(String name, String ipAddress, UUID currentId) {
        if (cameras.existsByNameIgnoreCase(name) && (currentId == null || cameras.findById(currentId)
                .map(existing -> !existing.getName().equalsIgnoreCase(name)).orElse(true))) {
            throw new AccessApiException(HttpStatus.CONFLICT, "tên camera đã tồn tại");
        }
        if (cameras.existsByIpAddress(ipAddress) && (currentId == null || cameras.findById(currentId)
                .map(existing -> !existing.getIpAddress().equalsIgnoreCase(ipAddress)).orElse(true))) {
            throw new AccessApiException(HttpStatus.CONFLICT, "địa chỉ IP camera đã tồn tại");
        }
    }

    private String required(String value, String field) {
        String normalized = clean(value);
        if (normalized == null) throw new AccessApiException(HttpStatus.BAD_REQUEST, field + " không được để trống");
        return normalized;
    }

    private record CameraValues(String name, String location, String status, String ipAddress,
                                String resolution, String brand) { }

    private String upper(String value) { return value.trim().toUpperCase(Locale.ROOT); }
    private String clean(String value) { return value == null || value.isBlank() ? null : value.trim(); }
}
