package vn.edu.srp.residence.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.text.Normalizer;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import vn.edu.srp.residence.entity.Apartment;
import vn.edu.srp.residence.repository.ApartmentRepository;
import vn.edu.srp.residence.exception.ApiException;
import vn.edu.srp.residence.entity.Facility;
import vn.edu.srp.residence.entity.FacilityBooking;
import vn.edu.srp.residence.repository.FacilityBookingRepository;
import vn.edu.srp.residence.repository.FacilityRepository;
import vn.edu.srp.residence.repository.HouseholdRepository;
import vn.edu.srp.residence.entity.NotificationRead;
import vn.edu.srp.residence.repository.NotificationReadRepository;
import vn.edu.srp.residence.entity.Resident;
import vn.edu.srp.residence.entity.ResidentNotification;
import vn.edu.srp.residence.repository.ResidentNotificationRepository;
import vn.edu.srp.residence.dto.ResidentPortalDto;
import vn.edu.srp.residence.repository.ResidentRepository;
import vn.edu.srp.residence.entity.ResidentServiceRequest;
import vn.edu.srp.residence.repository.ResidentServiceRequestRepository;
import vn.edu.srp.residence.entity.ResidentVehicle;
import vn.edu.srp.residence.dto.ResidentVehicleDto;
import vn.edu.srp.residence.repository.ResidentVehicleRepository;
import vn.edu.srp.residence.entity.Visitor;
import vn.edu.srp.residence.repository.VisitorRepository;

@Service
public class ResidentPortalService {
    // Ranh gioi "hom nay" theo gio Viet Nam, khong theo mui gio cua container.
    private static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final String QUY_DINH_CU_DAN = "Quy định chung: khách thăm cần được đăng ký trước và chỉ sử dụng mã ra vào đúng thời gian đã đăng ký; cư dân không chia sẻ mã ra vào cho người khác; tiện ích chỉ được đặt trong giờ hoạt động và phải hủy lịch nếu không sử dụng; yêu cầu dịch vụ cần ghi rõ vị trí và nội dung sự cố. Trường hợp khẩn cấp, hãy liên hệ trực tiếp ban quản lý hoặc bảo vệ.";

    private final ResidentRepository residents;
    private final ApartmentRepository apartments;
    private final HouseholdRepository households;
    private final ResidentVehicleRepository vehicles;
    private final ResidentServiceRequestRepository requests;
    private final ResidentNotificationRepository notifications;
    private final NotificationReadRepository notificationReads;
    private final FacilityRepository facilities;
    private final FacilityBookingRepository bookings;
    private final VisitorRepository visits;
    private final ServiceRequestDetailService requestDetails;

    public ResidentPortalService(ResidentRepository residents, ApartmentRepository apartments, HouseholdRepository households,
                          ResidentVehicleRepository vehicles,
                          ResidentServiceRequestRepository requests, ResidentNotificationRepository notifications,
                          NotificationReadRepository notificationReads, FacilityRepository facilities,
                          FacilityBookingRepository bookings, VisitorRepository visits,
                          ServiceRequestDetailService requestDetails) {
        this.residents = residents; this.apartments = apartments; this.households = households;
        this.vehicles = vehicles; this.requests = requests;
        this.notifications = notifications; this.notificationReads = notificationReads;
        this.facilities = facilities; this.bookings = bookings; this.visits = visits;
        this.requestDetails = requestDetails;
    }

    @Transactional(readOnly = true)
    public ResidentPortalDto.Overview overview(UUID userId) {
        Resident resident = residentOf(userId);
        // Dem luot khach he B cu dan nay thay duoc (cung quy tac VisitorService.myVisits) co
        // khoang hieu luc giao voi hom nay va con CHO_DUYET/HIEU_LUC.
        LocalDate today = LocalDate.now(VN);
        long visitorCount = visits.countVisibleInRange(resident.getId(), resident.getApartmentCode(),
                today.atStartOfDay(VN).toInstant(), today.plusDays(1).atStartOfDay(VN).toInstant(),
                List.of(Visitor.CHO_DUYET, Visitor.HIEU_LUC));
        long requestCount = requests.countByUserIdAndStatusIn(userId, List.of("NEW", "PROCESSING"));
        long unreadCount = notifications.findVisible(userId, resident.getApartmentCode()).stream()
                .filter(n -> !isRead(n.getId(), userId)).count();
        var household = households.findFirstByApartmentCodeAndStatusOrderByCreatedAtDesc(resident.getApartmentCode(), "APPROVED");
        return new ResidentPortalDto.Overview(resident.getApartmentCode(), visitorCount, requestCount, unreadCount,
                household.map(h -> h.getMembers().size()).orElse(0), vehicles.findAllByUserIdOrderByCreatedAtDesc(userId).size());
    }

    @Transactional(readOnly = true)
    public ResidentPortalDto.ApartmentView apartment(UUID userId) {
        Resident resident = residentOf(userId);
        Apartment apartment = apartments.findByCode(resident.getApartmentCode())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "can ho cua cu dan chua co trong danh muc"));
        var household = households.findFirstByApartmentCodeAndStatusOrderByCreatedAtDesc(resident.getApartmentCode(), "APPROVED");
        List<ResidentPortalDto.Member> members = household.map(h -> h.getMembers().stream()
                .map(m -> new ResidentPortalDto.Member(m.getId(), m.getFullName(), m.getRelation(), m.getDob(), m.getPhone(), m.getJob())).toList())
                .orElse(List.of());
        List<ResidentPortalDto.Vehicle> residentVehicles = vehicles.findAllByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(v -> new ResidentPortalDto.Vehicle(v.getId(), v.getVehicleType(), v.getBrand(), v.getLicensePlate(),
                        v.getStatus(), v.getColor(), v.getLicensePlateColor())).toList();
        String moveInDate = household.map(h -> h.getMoveInDate().toString()).orElse(null);
        String apartmentStatus = "MAINTENANCE".equals(apartment.getStatus()) ? "MAINTENANCE"
                : "ACTIVE".equals(resident.getStatus()) ? "OCCUPIED" : "VACANT";
        var detail = new ResidentPortalDto.Apartment(apartment.getId(), apartment.getCode(), apartment.getBlock(), apartment.getFloor(),
                apartment.getAreaSqm(), apartment.getBedrooms(), apartment.getBathrooms(), apartmentStatus,
                apartment.getMonthlyFee(), apartment.getNote(), moveInDate);
        return new ResidentPortalDto.ApartmentView(detail, members, residentVehicles);
    }

    @Transactional
    public ResidentPortalDto.Vehicle createVehicle(UUID userId, ResidentVehicleDto.CreateRequest req) {
        Resident resident = residentOf(userId);
        String vehicleType = normalizeVehicleType(req.vehicleType());
        String licensePlate = normalizeLicensePlate(req.licensePlate(), vehicleType);
        String licensePlateColor = normalizeLicensePlateColor(req.licensePlateColor(), vehicleType, licensePlate);
        ensureLicensePlateAvailable(licensePlate, null);
        ResidentVehicle vehicle = vehicles.save(new ResidentVehicle(userId, resident.getApartmentCode(), vehicleType,
                optionalText(req.brand()), optionalText(req.color()), licensePlate, licensePlateColor));
        return new ResidentPortalDto.Vehicle(vehicle.getId(), vehicle.getVehicleType(), vehicle.getBrand(), vehicle.getLicensePlate(),
                vehicle.getStatus(), vehicle.getColor(), vehicle.getLicensePlateColor());
    }

    @Transactional
    public ResidentPortalDto.Vehicle updateVehicle(UUID userId, UUID vehicleId, ResidentVehicleDto.CreateRequest req) {
        ResidentVehicle vehicle = vehicles.findById(vehicleId)
                .orElseThrow(() -> notFound("khong tim thay phuong tien"));
        own(vehicle.getUserId(), userId);
        if ("APPROVED".equals(vehicle.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "phuong tien da duoc duyet, vui long lien he ban quan ly de thay doi");
        }
        String vehicleType = normalizeVehicleType(req.vehicleType());
        String licensePlate = normalizeLicensePlate(req.licensePlate(), vehicleType);
        String licensePlateColor = normalizeLicensePlateColor(req.licensePlateColor(), vehicleType, licensePlate);
        ensureLicensePlateAvailable(licensePlate, vehicleId);
        vehicle.setVehicleType(vehicleType);
        vehicle.setBrand(optionalText(req.brand()));
        vehicle.setColor(optionalText(req.color()));
        vehicle.setLicensePlate(licensePlate);
        vehicle.setLicensePlateColor(licensePlateColor);
        vehicle.setStatus("PENDING");
        ResidentVehicle saved = vehicles.save(vehicle);
        return new ResidentPortalDto.Vehicle(saved.getId(), saved.getVehicleType(), saved.getBrand(), saved.getLicensePlate(),
                saved.getStatus(), saved.getColor(), saved.getLicensePlateColor());
    }

    @Transactional
    public void deleteVehicle(UUID userId, UUID vehicleId) {
        ResidentVehicle vehicle = vehicles.findById(vehicleId).orElseThrow(() -> notFound("khong tim thay phuong tien"));
        own(vehicle.getUserId(), userId);
        if (!"PENDING".equals(vehicle.getStatus())) throw new ApiException(HttpStatus.CONFLICT, "phuong tien da duoc xu ly, khong the xoa");
        vehicles.delete(vehicle);
    }

    /** Danh sach phương tiện cho màn hình quản lý, luôn lấy từ database và gắn chủ xe thật. */
    @Transactional(readOnly = true)
    public List<ResidentPortalDto.AdminVehicle> adminVehicles() {
        Map<UUID, Resident> owners = new HashMap<>();
        residents.findAll().forEach(resident -> {
            if (resident.getUserId() != null) owners.put(resident.getUserId(), resident);
        });
        return vehicles.findAllByOrderByCreatedAtDesc().stream()
                .map(vehicle -> adminVehicleDto(vehicle, owners.get(vehicle.getUserId())))
                .toList();
    }

    @Transactional
    public ResidentPortalDto.AdminVehicle createAdminVehicle(ResidentPortalDto.CreateAdminVehicleRequest req) {
        Resident owner = ownerForAdmin(req.userId());
        String vehicleType = normalizeVehicleType(req.vehicleType());
        String licensePlate = normalizeLicensePlate(req.licensePlate(), vehicleType);
        String licensePlateColor = normalizeLicensePlateColor(req.licensePlateColor(), vehicleType, licensePlate);
        ensureLicensePlateAvailable(licensePlate, null);
        if (!"PENDING".equals(normalizeVehicleStatus(req.status()))) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "phuong tien moi phai o trang thai cho duyet");
        }
        ResidentVehicle vehicle = new ResidentVehicle(owner.getUserId(), owner.getApartmentCode(),
                vehicleType, optionalText(req.brand()), optionalText(req.color()), licensePlate, licensePlateColor);
        return adminVehicleDto(vehicles.save(vehicle), owner);
    }

    @Transactional
    public ResidentPortalDto.AdminVehicle updateAdminVehicle(UUID vehicleId, ResidentPortalDto.UpdateAdminVehicleRequest req) {
        ResidentVehicle vehicle = vehicles.findById(vehicleId).orElseThrow(() -> notFound("khong tim thay phuong tien"));
        Resident owner = ownerForAdmin(req.userId());
        String vehicleType = normalizeVehicleType(req.vehicleType());
        String licensePlate = normalizeLicensePlate(req.licensePlate(), vehicleType);
        String licensePlateColor = normalizeLicensePlateColor(req.licensePlateColor(), vehicleType, licensePlate);
        ensureLicensePlateAvailable(licensePlate, vehicleId);
        String brand = optionalText(req.brand());
        String color = optionalText(req.color());
        boolean vehicleInfoChanged = !Objects.equals(vehicle.getUserId(), owner.getUserId())
                || !Objects.equals(vehicle.getVehicleType(), vehicleType)
                || !Objects.equals(vehicle.getBrand(), brand)
                || !Objects.equals(vehicle.getColor(), color)
                || !Objects.equals(vehicle.getLicensePlate(), licensePlate)
                || !Objects.equals(vehicle.getLicensePlateColor(), licensePlateColor);
        vehicle.setUserId(owner.getUserId());
        vehicle.setApartmentCode(owner.getApartmentCode());
        vehicle.setVehicleType(vehicleType);
        vehicle.setBrand(brand);
        vehicle.setColor(color);
        vehicle.setLicensePlate(licensePlate);
        vehicle.setLicensePlateColor(licensePlateColor);
        if (vehicleInfoChanged) vehicle.setStatus("PENDING");
        return adminVehicleDto(vehicles.save(vehicle), owner);
    }

    @Transactional
    public ResidentPortalDto.AdminVehicle updateAdminVehicleStatus(UUID vehicleId,
                                                                     ResidentPortalDto.UpdateAdminVehicleStatusRequest req) {
        ResidentVehicle vehicle = vehicles.findById(vehicleId).orElseThrow(() -> notFound("khong tim thay phuong tien"));
        String status = normalizeVehicleStatus(req.status());
        if (!Set.of("APPROVED", "REJECTED").contains(status)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "chi co the duyet hoac tu choi phuong tien");
        }
        String reason = optionalText(req.reason());
        if (!"PENDING".equals(vehicle.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "phuong tien da duoc xu ly, khong the cap nhat quyet dinh");
        }
        if ("REJECTED".equals(status) && reason == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "tu choi phuong tien phai co ly do");
        }
        vehicle.setStatus(status);
        Resident owner = residents.findByUserId(vehicle.getUserId()).orElse(null);
        String vehicleName = vehicle.getLicensePlate() == null ? "xe đạp không có biển số" : vehicle.getLicensePlate();
        String title = "APPROVED".equals(status) ? "Phương tiện đã được duyệt" : "Đăng ký phương tiện bị từ chối";
        String content = "Phương tiện " + vehicleName + " của căn hộ " + vehicle.getApartmentCode()
                + ("APPROVED".equals(status) ? " đã được ban quản lý duyệt." : " chưa được ban quản lý duyệt.");
        if (reason != null) content += " Lý do: " + reason;
        notifications.save(new ResidentNotification("PERSONAL", vehicle.getUserId(), vehicle.getApartmentCode(),
                title, content, "VEHICLE_DECISION"));
        return adminVehicleDto(vehicles.save(vehicle), owner);
    }

    @Transactional
    public void deleteAdminVehicle(UUID vehicleId) {
        ResidentVehicle vehicle = vehicles.findById(vehicleId).orElseThrow(() -> notFound("khong tim thay phuong tien"));
        vehicles.delete(vehicle);
    }

    /**
     * Tra cứu cho access-service. Chỉ trả cư dân đang cư trú và giới hạn kết quả
     * để một lần tìm kiếm ở chốt không phải tải toàn bộ danh bạ.
     */
    @Transactional(readOnly = true)
    public List<ResidentPortalDto.SecurityResident> securityResidents(String query) {
        String normalized = normalizeLookup(query);
        return residents.findAllByStatus("ACTIVE").stream()
                .filter(resident -> matchesResident(resident, normalized))
                .sorted((left, right) -> left.getFullName().compareToIgnoreCase(right.getFullName()))
                .limit(50)
                .map(resident -> new ResidentPortalDto.SecurityResident(
                        resident.getId(), resident.getFullName(), resident.getIdCard(), resident.getBlock(),
                        resident.getApartmentCode(), resident.getPhone(), resident.getStatus(),
                        resident.getVerificationStatus()))
                .toList();
    }

    /**
     * Tra MOT cu dan theo id, cho luong quet mat ben access-service.
     *
     * <p>Khac securityResidents(query) o hai diem, va ca hai deu co chu dich:
     * tim theo KHOA CHINH (quet mat chi co resident_id trong tay, khong co ten de
     * go vao o tim kiem), va KHONG loc theo status.
     *
     * <p>CO Y tra ca cu dan da MOVED_OUT: nguoi da chuyen di ma dang dung truoc cong
     * chinh la ca bao ve can biet nhat. Tra ten ma giau trang thai con te hon khong
     * tra gi — bao ve doc thay ten quen roi cho vao nhu cu dan binh thuong. Trang thai
     * di kem trong SecurityResident de man hinh to do no len.
     */
    @Transactional(readOnly = true)
    public ResidentPortalDto.SecurityResident securityResidentById(UUID id) {
        return residents.findById(id)
                .map(resident -> new ResidentPortalDto.SecurityResident(
                        resident.getId(), resident.getFullName(), resident.getIdCard(), resident.getBlock(),
                        resident.getApartmentCode(), resident.getPhone(), resident.getStatus(),
                        resident.getVerificationStatus()))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "khong tim thay cu dan voi ma nay"));
    }

    @Transactional(readOnly = true)
    public List<ResidentPortalDto.SecurityVehicle> securityVehicles(String query) {
        String normalized = normalizeLookup(query);
        Map<UUID, Resident> owners = new HashMap<>();
        residents.findAllByStatus("ACTIVE").forEach(resident -> {
            if (resident.getUserId() != null) owners.put(resident.getUserId(), resident);
        });
        return vehicles.findAllByOrderByCreatedAtDesc().stream()
                .map(vehicle -> new VehicleWithOwner(vehicle, owners.get(vehicle.getUserId())))
                .filter(value -> value.owner() != null && matchesVehicle(value.vehicle(), value.owner(), normalized))
                .limit(50)
                .map(value -> new ResidentPortalDto.SecurityVehicle(
                        value.vehicle().getId(), value.vehicle().getLicensePlate(), value.vehicle().getVehicleType(),
                        value.vehicle().getBrand(), value.vehicle().getColor(), value.owner().getFullName(),
                        value.owner().getApartmentCode(), value.vehicle().getStatus(), value.vehicle().getCreatedAt(),
                        value.vehicle().getLicensePlateColor()))
                .toList();
    }

    private boolean matchesResident(Resident resident, String query) {
        if (query.isBlank()) return true;
        return contains(resident.getFullName(), query)
                || contains(resident.getIdCard(), query)
                || contains(resident.getApartmentCode(), query)
                || contains(resident.getBlock(), query);
    }

    private boolean matchesVehicle(ResidentVehicle vehicle, Resident owner, String query) {
        if (query.isBlank()) return true;
        return contains(vehicle.getLicensePlate(), query)
                || contains(vehicle.getBrand(), query)
                || contains(owner.getFullName(), query)
                || contains(owner.getApartmentCode(), query);
    }

    private boolean contains(String value, String query) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(query);
    }

    private String normalizeLookup(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }

    private record VehicleWithOwner(ResidentVehicle vehicle, Resident owner) {}

    @Transactional(readOnly = true)
    public List<ResidentPortalDto.ServiceRequest> requests(UUID userId) {
        residentOf(userId);
        return requestDetails.toDtos(requests.findAllByUserIdOrderByCreatedAtDesc(userId));
    }

    @Transactional(readOnly = true)
    public ResidentPortalDto.AdminOverview adminOverview() {
        // Hang doi quan ly duyet: luot cu dan dang ky truoc (he B) dang CHO_DUYET.
        long pendingVisitors = visits.countByCreatedByAndStatus(Visitor.CU_DAN, Visitor.CHO_DUYET);
        return new ResidentPortalDto.AdminOverview(residents.count(), pendingVisitors,
                requests.countByStatusIn(List.of("NEW", "PROCESSING")), facilities.countByActiveTrue(),
                notifications.countByAudience("GENERAL"));
    }

    /** Trợ lý nghiệp vụ cho ADMIN/MANAGER, chỉ trả lời bằng dữ liệu residence-service thật. */
    @Transactional(readOnly = true)
    public ResidentPortalDto.AssistantResponse adminAnswer(ResidentPortalDto.AssistantRequest req) {
        String question = Normalizer.normalize(req.question(), Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT);
        if (question.contains("khach") || question.contains("visitor")) {
            long total = visits.count();
            long pending = visits.countByStatus(Visitor.CHO_DUYET);
            long approved = visits.countByStatus(Visitor.HIEU_LUC);
            return new ResidentPortalDto.AssistantResponse("Hiện có " + total
                    + " lượt đăng ký khách thăm; " + pending + " lượt chờ duyệt và " + approved + " lượt đã duyệt.");
        }
        if (question.contains("yeu cau") || question.contains("dich vu") || question.contains("xu ly")) {
            List<ResidentPortalDto.AdminServiceRequest> items = adminRequests();
            long open = items.stream().filter(item -> Set.of("NEW", "PROCESSING").contains(item.status())).count();
            long done = items.stream().filter(item -> "DONE".equals(item.status())).count();
            return new ResidentPortalDto.AssistantResponse("Có " + items.size()
                    + " yêu cầu dịch vụ; " + open + " yêu cầu đang mở và " + done + " yêu cầu đã hoàn tất.");
        }
        if (question.contains("tien ich") || question.contains("dat lich") || question.contains("booking")) {
            List<ResidentPortalDto.AdminBooking> items = adminBookings();
            long pending = items.stream().filter(item -> "PENDING".equals(item.status())).count();
            long confirmed = items.stream().filter(item -> "CONFIRMED".equals(item.status())).count();
            return new ResidentPortalDto.AssistantResponse("Có " + items.size()
                    + " lượt đặt tiện ích; " + pending + " lượt chờ duyệt và " + confirmed + " lượt đã xác nhận.");
        }
        if (question.contains("thong bao") || question.contains("notification")) {
            return new ResidentPortalDto.AssistantResponse("Lịch sử hiện có " + adminNotifications().size()
                    + " thông báo đã phát hành. Bạn có thể xem và gửi thêm tại mục Điều hành ban quản lý.");
        }
        ResidentPortalDto.AdminOverview overview = adminOverview();
        return new ResidentPortalDto.AssistantResponse("Tổng quan hiện tại: " + overview.residentCount()
                + " cư dân, " + overview.pendingVisitors() + " khách chờ duyệt, "
                + overview.openRequests() + " yêu cầu đang mở và " + overview.activeFacilities()
                + " tiện ích đang hoạt động. Bạn có thể hỏi cụ thể về khách thăm, yêu cầu dịch vụ,"
                + " đặt tiện ích hoặc thông báo.");
    }

    @Transactional(readOnly = true)
    public List<ResidentPortalDto.AdminServiceRequest> adminRequests() {
        return requestDetails.toAdminDtos(requests.findAllByOrderByCreatedAtDesc());
    }

    /** Yeu cau duoc phan cong cho chinh nhan vien nay (bao ve khong co quyen REQUEST_MANAGE van thay viec cua minh). */
    @Transactional(readOnly = true)
    public List<ResidentPortalDto.AdminServiceRequest> assignedRequests(UUID staffId) {
        return requestDetails.toAdminDtos(requests.findAllByAssigneeIdOrderByCreatedAtDesc(staffId));
    }

    /** Nguoi phu trach cap nhat trang thai yeu cau cua minh; yeu cau giao cho nguoi khac coi nhu khong ton tai. */
    @Transactional
    public ResidentPortalDto.AdminServiceRequest updateAssignedRequestStatus(UUID id, ResidentPortalDto.UpdateServiceRequestStatus req,
                                                                             UUID staffId, String actorRoles) {
        requests.findById(id).filter(r -> staffId.equals(r.getAssigneeId()))
                .orElseThrow(() -> notFound("khong tim thay yeu cau duoc giao"));
        return updateRequestStatus(id, req, staffId, actorRoles);
    }

    @Transactional
    public ResidentPortalDto.AdminServiceRequest updateRequestStatus(UUID id, ResidentPortalDto.UpdateServiceRequestStatus req,
                                                                         UUID actorUserId, String actorRoles) {
        String status = req.status().trim().toUpperCase();
        if (!Set.of("NEW", "PROCESSING", "DONE", "CANCELLED").contains(status)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "trang thai yeu cau khong hop le");
        }
        ResidentServiceRequest request = requests.findById(id).orElseThrow(() -> notFound("khong tim thay yeu cau dich vu"));
        String currentStatus = request.getStatus();
        if (!currentStatus.equals(status) && !isValidServiceRequestTransition(currentStatus, status)) {
            if ("DONE".equals(currentStatus) || "CANCELLED".equals(currentStatus)) {
                throw new ApiException(HttpStatus.CONFLICT, "yeu cau da ket thuc, khong the mo lai");
            }
            throw new ApiException(HttpStatus.CONFLICT, "khong the chuyen yeu cau tu " + currentStatus + " sang " + status);
        }
        if (currentStatus.equals(status) && req.note() != null && !req.note().isBlank()) {
            requestDetails.ghiLichSu(request.getId(), status, req.note(), actorUserId,
                    ServiceRequestDetailService.vaiTroQuanLy(actorRoles));
        }
        if (!currentStatus.equals(status)) {
            request.setStatus(status);
            requestDetails.ghiLichSu(request.getId(), status, req.note(), actorUserId,
                    ServiceRequestDetailService.vaiTroQuanLy(actorRoles));
            notifyRequestOwner(request);
        }
        return requestDetails.toAdminDtos(List.of(request)).get(0);
    }

    private static final Map<String, String> NHAN_UU_TIEN = Map.of(
            "LOW", "Thấp", "NORMAL", "Bình thường", "HIGH", "Cao", "URGENT", "Khẩn cấp");
    private static final DateTimeFormatter GIO_HAN = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(VN);

    /** P0-3: phan cong nguoi phu trach / uu tien / han. Gateway da chan /resident/admin/**, kiem lai X-Roles o day. */
    @Transactional
    public ResidentPortalDto.AdminServiceRequest assignRequest(UUID id, ResidentPortalDto.AssignServiceRequest req,
                                                               UUID actorUserId, String actorRoles) {
        if (!laQuanLy(actorRoles)) throw new ApiException(HttpStatus.FORBIDDEN, "khong du quyen phan cong yeu cau");
        String priority = req.priority() == null ? null : req.priority().trim().toUpperCase(Locale.ROOT);
        if (priority != null && !NHAN_UU_TIEN.containsKey(priority)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "muc uu tien khong hop le");
        }
        ResidentServiceRequest request = requests.findById(id).orElseThrow(() -> notFound("khong tim thay yeu cau dich vu"));
        if ("DONE".equals(request.getStatus()) || "CANCELLED".equals(request.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "yeu cau da ket thuc, khong the phan cong");
        }
        String name = req.assigneeName() == null || req.assigneeName().isBlank() ? null : req.assigneeName().trim();
        if (req.assigneeId() != null && name == null) name = req.assigneeId().toString();
        request.assign(req.assigneeId(), name, priority == null ? request.getPriority() : priority, req.dueAt());

        String note = "Phân công: " + (request.getAssigneeId() == null ? "bỏ phân công" : request.getAssigneeName())
                + " · Ưu tiên: " + NHAN_UU_TIEN.get(request.getPriority())
                + (request.getDueAt() == null ? "" : " · Hạn: " + GIO_HAN.format(request.getDueAt()));
        requestDetails.ghiLichSu(request.getId(), request.getStatus(), note, actorUserId,
                ServiceRequestDetailService.vaiTroQuanLy(actorRoles));
        return requestDetails.toAdminDtos(List.of(request)).get(0);
    }

    private static boolean laQuanLy(String xRoles) {
        if (xRoles == null) return false;
        for (String r : xRoles.split(",")) {
            String v = r.trim().toUpperCase(Locale.ROOT);
            if (v.equals("ADMIN") || v.equals("MANAGER")) return true;
        }
        return false;
    }

    // Bao rieng nguoi tao yeu cau (apartmentCode = null de nguoi khac cung can khong thay)
    private void notifyRequestOwner(ResidentServiceRequest request) {
        if (request.getUserId() == null) return;
        String title = switch (request.getStatus()) {
            case "PROCESSING" -> "Yêu cầu đang được xử lý";
            case "DONE" -> "Yêu cầu đã hoàn tất";
            case "CANCELLED" -> "Yêu cầu đã bị hủy";
            default -> null;
        };
        if (title == null) return;
        String content = switch (request.getStatus()) {
            case "PROCESSING" -> "Ban quản lý đã tiếp nhận yêu cầu \"" + request.getTitle() + "\".";
            case "DONE" -> "Ban quản lý đã hoàn tất yêu cầu \"" + request.getTitle() + "\".";
            default -> "Ban quản lý đã hủy yêu cầu \"" + request.getTitle() + "\".";
        };
        notifications.save(new ResidentNotification("PERSONAL", request.getUserId(), null, title, content, "SERVICE_REQUEST_STATUS"));
    }

    private boolean isValidServiceRequestTransition(String currentStatus, String nextStatus) {
        return switch (currentStatus) {
            case "NEW" -> Set.of("PROCESSING", "CANCELLED").contains(nextStatus);
            case "PROCESSING" -> Set.of("DONE", "CANCELLED").contains(nextStatus);
            default -> false;
        };
    }

    @Transactional
    public ResidentPortalDto.ServiceRequest createRequest(UUID userId, ResidentPortalDto.CreateServiceRequest req) {
        Resident resident = residentOf(userId);
        String category = requestDetails.kiemTraLoai(req.category());
        requestDetails.kiemTraDinhKem(req.attachments());
        ResidentServiceRequest request = requests.save(new ResidentServiceRequest(userId, resident.getApartmentCode(),
                req.title().trim(), category, req.detail() == null ? null : req.detail().trim()));
        requestDetails.luuDinhKem(request.getId(), req.attachments());
        requestDetails.ghiLichSu(request.getId(), "NEW", null, userId, "RESIDENT");
        return requestDetails.toDtos(List.of(request)).get(0);
    }

    @Transactional
    public void cancelRequest(UUID userId, UUID requestId) {
        ResidentServiceRequest request = requests.findById(requestId)
                .orElseThrow(() -> notFound("khong tim thay yeu cau dich vu"));
        own(request.getUserId(), userId);
        if (!"NEW".equals(request.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "chi co the huy yeu cau khi dang o trang thai moi tao");
        }
        request.setStatus("CANCELLED");
        requestDetails.ghiLichSu(request.getId(), "CANCELLED", null, userId, "RESIDENT");
    }

    @Transactional(readOnly = true)
    public List<ResidentPortalDto.Notification> notifications(UUID userId) {
        Resident resident = residentOf(userId);
        return notifications.findVisible(userId, resident.getApartmentCode()).stream()
                .map(n -> new ResidentPortalDto.Notification(n.getId(), n.getTitle(), n.getContent(), n.getCreatedAt(), n.getType(), isRead(n.getId(), userId))).toList();
    }

    @Transactional
    public void markNotificationRead(UUID userId, UUID notificationId) {
        Resident resident = residentOf(userId);
        ResidentNotification notification = notifications.findById(notificationId)
                .orElseThrow(() -> notFound("khong tim thay thong bao"));
        boolean visible = "GENERAL".equals(notification.getAudience()) || userId.equals(notification.getUserId())
                || ("PERSONAL".equals(notification.getAudience()) && resident.getApartmentCode().equals(notification.getApartmentCode()));
        if (!visible) throw new ApiException(HttpStatus.NOT_FOUND, "khong tim thay thong bao");
        notificationReads.save(new NotificationRead(notificationId, userId));
    }

    /**
     * Danh dau da doc moi thong bao cu dan nay dang thay. Chi ghi dong chua co de khong
     * dung khoa chinh (notification_id, user_id). Tra so thong bao vua danh dau.
     */
    @Transactional
    public int markAllNotificationsRead(UUID userId) {
        Resident resident = residentOf(userId);
        List<NotificationRead> unread = notifications.findVisible(userId, resident.getApartmentCode()).stream()
                .filter(n -> !isRead(n.getId(), userId))
                .map(n -> new NotificationRead(n.getId(), userId))
                .toList();
        if (!unread.isEmpty()) notificationReads.saveAll(unread);
        return unread.size();
    }

    @Transactional(readOnly = true)
    public List<ResidentPortalDto.Facility> facilities() {
        return facilities.findAllByActiveTrueOrderByNameAsc().stream().map(this::facilityDto).toList();
    }

    @Transactional(readOnly = true)
    public List<ResidentPortalDto.Facility> adminFacilities() {
        return facilities.findAllByOrderByActiveDescNameAsc().stream().map(this::facilityDto).toList();
    }

    @Transactional(readOnly = true)
    public List<ResidentPortalDto.Booking> bookings(UUID userId) {
        residentOf(userId);
        return bookings.findAllByUserIdOrderByBookingDateDescStartTimeDesc(userId).stream().map(this::bookingDto).toList();
    }

    @Transactional
    public ResidentPortalDto.Booking createBooking(UUID userId, UUID facilityId, ResidentPortalDto.CreateBookingRequest req) {
        Resident resident = residentOf(userId);
        Facility facility = facilities.findById(facilityId).filter(Facility::isActive)
                .orElseThrow(() -> notFound("tien ich khong ton tai hoac da ngung hoat dong"));
        LocalDate today = LocalDate.now(VN);
        if (req.date().isBefore(today)
                || (req.date().isEqual(today) && !req.endTime().isAfter(java.time.LocalTime.now(VN)))) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "khong the dat khung gio da qua");
        }
        if (req.startTime().isBefore(facility.getOpenTime()) || req.endTime().isAfter(facility.getCloseTime())
                || !req.startTime().isBefore(req.endTime())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "khung gio dat nam ngoai gio hoat dong cua tien ich");
        }
        if (bookings.hasOverlap(facilityId, req.date(), req.startTime(), req.endTime())) {
            throw new ApiException(HttpStatus.CONFLICT, "khung gio nay da co nguoi dat");
        }
        return bookingDto(bookings.save(new FacilityBooking(facility, userId, resident.getApartmentCode(), req.date(), req.startTime(), req.endTime())));
    }

    @Transactional
    public void cancelBooking(UUID userId, UUID bookingId) {
        FacilityBooking booking = bookings.findById(bookingId).orElseThrow(() -> notFound("khong tim thay lich dat"));
        own(booking.getUserId(), userId);
        if ("CANCELLED".equals(booking.getStatus())) return;
        booking.setStatus("CANCELLED");
    }

    @Transactional(readOnly = true)
    public List<ResidentPortalDto.AdminBooking> adminBookings() {
        return bookings.findAllByOrderByBookingDateAscStartTimeAscCreatedAtAsc().stream()
                .map(this::adminBookingDto)
                .toList();
    }

    @Transactional
    public ResidentPortalDto.AdminBooking updateBookingStatus(UUID bookingId,
                                                                ResidentPortalDto.UpdateBookingStatusRequest req) {
        String status = req.status().trim().toUpperCase(Locale.ROOT);
        if (!Set.of("PENDING", "CONFIRMED", "CANCELLED").contains(status)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "trang thai lich dat khong hop le");
        }
        FacilityBooking booking = bookings.findById(bookingId)
                .orElseThrow(() -> notFound("khong tim thay lich dat"));
        if ("CANCELLED".equals(booking.getStatus()) && !"CANCELLED".equals(status)) {
            throw new ApiException(HttpStatus.CONFLICT, "lich dat da huy khong the mo lai");
        }
        if ("CONFIRMED".equals(booking.getStatus()) && "PENDING".equals(status)) {
            throw new ApiException(HttpStatus.CONFLICT, "lich dat da duoc duyet khong the chuyen lai cho duyet");
        }
        if ("CONFIRMED".equals(status) && !booking.getFacility().isActive()) {
            throw new ApiException(HttpStatus.CONFLICT, "khong the duyet lich cua tien ich da ngung hoat dong");
        }
        if (!status.equals(booking.getStatus())) {
            booking.setStatus(status);
            notifyBookingOwner(booking);
        }
        return adminBookingDto(booking);
    }

    // Bao rieng nguoi dat lich khi duoc duyet hoac bi huy
    private void notifyBookingOwner(FacilityBooking booking) {
        if (booking.getUserId() == null) return;
        String action = switch (booking.getStatus()) {
            case "CONFIRMED" -> "đã được duyệt";
            case "CANCELLED" -> "đã bị hủy";
            default -> null;
        };
        if (action == null) return;
        String title = "Lịch đặt tiện ích " + action;
        String content = "Lịch đặt " + booking.getFacility().getName() + " ngày "
                + booking.getBookingDate().format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))
                + " từ " + booking.getStartTime() + " đến " + booking.getEndTime() + " " + action + ".";
        notifications.save(new ResidentNotification("PERSONAL", booking.getUserId(), null, title, content, "BOOKING_STATUS"));
    }

    @Transactional
    public ResidentPortalDto.AssistantResponse answer(UUID userId, ResidentPortalDto.AssistantRequest req) {
        Resident resident = residentOf(userId);
        String question = req.question().toLowerCase();
        if (isCreateRequestCommand(question)) {
            return createRequestFromAssistant(userId, question);
        }
        if (question.contains("quy định") || question.contains("quy dinh") || question.contains("nội quy") || question.contains("noi quy")) {
            return new ResidentPortalDto.AssistantResponse(QUY_DINH_CU_DAN);
        }
        if (question.contains("tiện ích") || question.contains("tien ich") || question.contains("gym") || question.contains("hồ bơi")) {
            String names = facilities().stream().map(ResidentPortalDto.Facility::name).reduce((a, b) -> a + ", " + b).orElse("chưa có tiện ích đang mở");
            return new ResidentPortalDto.AssistantResponse("Các tiện ích đang mở trong hệ thống: " + names + ". Bạn có thể đặt lịch trực tiếp ở mục Tiện ích.");
        }
        if (question.contains("khách") || question.contains("visitor")) {
            long count = visits.countVisible(resident.getId(), resident.getApartmentCode(),
                    List.of(Visitor.CHO_DUYET, Visitor.HIEU_LUC));
            return new ResidentPortalDto.AssistantResponse("Bạn đang có " + count + " lượt đăng ký khách trong hệ thống. Mã ra vào được tạo sau khi gửi đăng ký và chờ ban quản lý duyệt.");
        }
        if (question.contains("yêu cầu") || question.contains("sửa chữa") || question.contains("dich vu")) {
            long count = requests.countByUserIdAndStatusIn(userId, List.of("NEW", "PROCESSING"));
            return new ResidentPortalDto.AssistantResponse("Căn hộ " + resident.getApartmentCode() + " đang có " + count + " yêu cầu chưa hoàn tất. Bạn có thể tạo yêu cầu mới trong mục Yêu cầu dịch vụ.");
        }
        if (question.contains("thông báo") || question.contains("thong bao")) {
            long count = notifications(userId).stream().filter(n -> !n.read()).count();
            return new ResidentPortalDto.AssistantResponse("Bạn có " + count + " thông báo chưa đọc.");
        }
        return new ResidentPortalDto.AssistantResponse("Mình có thể tra cứu dữ liệu căn hộ, khách thăm, yêu cầu dịch vụ, thông báo, tiện ích, quy định và tạo yêu cầu mới cho bạn. Ví dụ: ‘tạo yêu cầu sửa chữa vòi nước bị rò rỉ’.");
    }

    private boolean isCreateRequestCommand(String question) {
        return question.contains("tạo yêu cầu") || question.contains("tao yeu cau")
                || question.contains("gửi yêu cầu") || question.contains("gui yeu cau")
                || question.contains("báo sự cố") || question.contains("bao su co");
    }

    private ResidentPortalDto.AssistantResponse createRequestFromAssistant(UUID userId, String question) {
        String detail = extractRequestDetail(question);
        if (detail.isBlank()) {
            return new ResidentPortalDto.AssistantResponse("Bạn hãy mô tả thêm nội dung cần xử lý, ví dụ: ‘tạo yêu cầu sửa chữa vòi nước bị rò rỉ tại phòng bếp’.");
        }
        String category = requestCategory(detail);
        String title = detail.length() > 100 ? detail.substring(0, 100).trim() : detail;
        ResidentPortalDto.ServiceRequest created = createRequest(userId,
                new ResidentPortalDto.CreateServiceRequest(title, category, detail));
        return new ResidentPortalDto.AssistantResponse("Đã tạo yêu cầu dịch vụ ‘" + created.title()
                + "’ thành công với mã " + created.id() + ". Trạng thái hiện tại: MỚI. Bạn có thể theo dõi hoặc hủy yêu cầu trong mục Yêu cầu dịch vụ.");
    }

    private String extractRequestDetail(String question) {
        String[] markers = {"tạo yêu cầu", "tao yeu cau", "gửi yêu cầu", "gui yeu cau", "báo sự cố", "bao su co"};
        for (String marker : markers) {
            int markerIndex = question.indexOf(marker);
            if (markerIndex >= 0) {
                return question.substring(markerIndex + marker.length()).replaceFirst("^[\\s:,-]+", "").trim();
            }
        }
        return "";
    }

    private String requestCategory(String detail) {
        if (detail.contains("an ninh") || detail.contains("bảo vệ") || detail.contains("bao ve")
                || detail.contains("mất đồ") || detail.contains("mat do")) return "AN_NINH";
        if (detail.contains("vệ sinh") || detail.contains("ve sinh") || detail.contains("rác") || detail.contains("rac")) return "VE_SINH";
        if (detail.contains("sửa") || detail.contains("sua") || detail.contains("hỏng") || detail.contains("hong")
                || detail.contains("điện") || detail.contains("dien") || detail.contains("nước") || detail.contains("nuoc")) return "THIET_BI";
        return "KHAC";
    }

    // Admin/manager sử dụng để phát hành dữ liệu thật cho portal.
    @Transactional
    public ResidentPortalDto.Notification createNotification(ResidentPortalDto.CreateNotificationRequest req) {
        String audience = req.audience().trim().toUpperCase();
        if (!Set.of("GENERAL", "PERSONAL").contains(audience)) throw new ApiException(HttpStatus.BAD_REQUEST, "audience khong hop le");
        String apartmentCode = optionalText(req.apartmentCode());
        if ("PERSONAL".equals(audience) && req.userId() == null && apartmentCode == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "thong bao ca nhan phai co userId hoac ma can ho");
        }
        ResidentNotification saved = notifications.save(new ResidentNotification(audience, req.userId(), apartmentCode,
                req.title().trim(), req.content().trim(), req.type()));
        return new ResidentPortalDto.Notification(saved.getId(), saved.getTitle(), saved.getContent(), saved.getCreatedAt(), saved.getType(), false);
    }

    @Transactional(readOnly = true)
    public List<ResidentPortalDto.AdminNotification> adminNotifications() {
        return notifications.findAllByOrderByCreatedAtDesc().stream()
                .limit(100)
                .map(notification -> new ResidentPortalDto.AdminNotification(
                        notification.getId(), notification.getAudience(), notification.getUserId(),
                        notification.getApartmentCode(), notification.getTitle(), notification.getContent(),
                        notification.getType(), notification.getCreatedAt()))
                .toList();
    }

    @Transactional
    public ResidentPortalDto.Facility createFacility(String name, String description, String location,
                                                      LocalTime openTime, LocalTime closeTime, boolean bookingRequired, String imageUrl) {
        if (!openTime.isBefore(closeTime)) throw new ApiException(HttpStatus.BAD_REQUEST, "gio mo cua phai truoc gio dong cua");
        return facilityDto(facilities.save(new Facility(name.trim(), description, location, openTime, closeTime, bookingRequired,
                imageUrl.trim())));
    }

    @Transactional
    public ResidentPortalDto.Facility updateFacility(UUID facilityId, ResidentPortalDto.UpdateFacilityRequest req) {
        if (!req.openTime().isBefore(req.closeTime())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "gio mo cua phai truoc gio dong cua");
        }
        Facility facility = facilities.findById(facilityId).orElseThrow(() -> notFound("khong tim thay tien ich"));
        facility.update(req.name().trim(), req.description(), req.location(), req.openTime(), req.closeTime(),
                req.bookingRequired(), req.imageUrl().trim());
        return facilityDto(facilities.save(facility));
    }

    @Transactional
    public void deactivateFacility(UUID facilityId) {
        Facility facility = facilities.findById(facilityId).orElseThrow(() -> notFound("khong tim thay tien ich"));
        facility.deactivate();
    }

    @Transactional
    public void activateFacility(UUID facilityId) {
        Facility facility = facilities.findById(facilityId).orElseThrow(() -> notFound("khong tim thay tien ich"));
        facility.activate();
    }

    private Resident residentOf(UUID userId) { return residents.findByUserId(userId)
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "chua co ho so cu dan lien ket voi tai khoan nay")); }
    private Resident ownerForAdmin(UUID userId) {
        Resident owner = residentOf(userId);
        if (!"ACTIVE".equals(owner.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "chi co the gan phuong tien cho cu dan dang o");
        }
        return owner;
    }
    private void ensureLicensePlateAvailable(String licensePlate, UUID currentId) {
        if (licensePlate != null && vehicles.existsByLicensePlate(licensePlate)
                && (currentId == null || vehicles.findById(currentId).map(v -> !licensePlate.equals(v.getLicensePlate())).orElse(true))) {
            throw new ApiException(HttpStatus.CONFLICT, "bien so xe da ton tai");
        }
    }
    private String normalizeLicensePlate(String value, String vehicleType) {
        String normalized = value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
        if (normalized.isBlank()) {
            if ("BICYCLE".equals(vehicleType)) return null;
            throw new ApiException(HttpStatus.BAD_REQUEST, "bien so xe khong duoc de trong");
        }
        if (normalized.length() > 20) throw new ApiException(HttpStatus.BAD_REQUEST, "bien so xe khong qua 20 ky tu");
        return normalized;
    }
    private String normalizeLicensePlateColor(String value, String vehicleType, String licensePlate) {
        if (licensePlate == null || "BICYCLE".equals(vehicleType)) return null;
        String normalized = value == null || value.isBlank() ? "WHITE" : value.trim().toUpperCase(Locale.ROOT);
        if (!Set.of("WHITE", "YELLOW", "BLUE", "RED").contains(normalized)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "mau bien so khong hop le");
        }
        return normalized;
    }
    private String normalizeVehicleType(String value) {
        String normalized = value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
        if (!Set.of("CAR", "MOTORBIKE", "BICYCLE").contains(normalized)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "loai phuong tien khong hop le");
        }
        return normalized;
    }
    private String normalizeVehicleStatus(String value) {
        String normalized = value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
        if (!Set.of("PENDING", "APPROVED", "REJECTED").contains(normalized)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "trang thai phuong tien khong hop le");
        }
        return normalized;
    }
    private String optionalText(String value) { return value == null || value.isBlank() ? null : value.trim(); }
    private void own(UUID owner, UUID current) { if (!owner.equals(current)) throw new ApiException(HttpStatus.NOT_FOUND, "khong tim thay ban ghi"); }
    private ApiException notFound(String message) { return new ApiException(HttpStatus.NOT_FOUND, message); }
    private boolean isRead(UUID id, UUID userId) { return notificationReads.existsById(new NotificationRead.Key(id, userId)); }
    private ResidentPortalDto.AdminVehicle adminVehicleDto(ResidentVehicle vehicle, Resident owner) {
        return new ResidentPortalDto.AdminVehicle(vehicle.getId(), vehicle.getUserId(), owner == null ? "Khong xac dinh" : owner.getFullName(),
                vehicle.getApartmentCode(), vehicle.getVehicleType(), vehicle.getBrand(), vehicle.getColor(), vehicle.getLicensePlate(),
                vehicle.getStatus(), vehicle.getCreatedAt(), vehicle.getLicensePlateColor());
    }
    private ResidentPortalDto.Facility facilityDto(Facility f) { return new ResidentPortalDto.Facility(f.getId(), f.getName(), f.getDescription(), f.getLocation(), f.getOpenTime(), f.getCloseTime(), f.isBookingRequired(), f.getImageUrl(), f.isActive()); }
    private ResidentPortalDto.Booking bookingDto(FacilityBooking b) { return new ResidentPortalDto.Booking(b.getId(), b.getFacility().getId(), b.getFacility().getName(), b.getBookingDate(), b.getStartTime(), b.getEndTime(), b.getStatus()); }
    private ResidentPortalDto.AdminBooking adminBookingDto(FacilityBooking b) {
        return new ResidentPortalDto.AdminBooking(b.getId(), b.getFacility().getId(), b.getUserId(),
                b.getFacility().getName(), b.getApartmentCode(), b.getBookingDate(), b.getStartTime(),
                b.getEndTime(), b.getStatus(), b.getCreatedAt());
    }
}
