package vn.edu.srp.residence.dto;

import jakarta.validation.constraints.FutureOrPresent;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

public final class ResidentPortalDto {
    private ResidentPortalDto() {}

    public record Apartment(UUID id, String code, String block, short floor, BigDecimal areaSqm,
                     short bedrooms, short bathrooms, String status, long monthlyFee,
                     String note, String moveInDate) {}
    public record Member(UUID id, String fullName, String relation, LocalDate dob, String phone, String job) {}
    public record Vehicle(UUID id, String vehicleType, String brand, String licensePlate, String status,
                   String color, String licensePlateColor) {
        Vehicle(UUID id, String vehicleType, String brand, String licensePlate, String status) {
            this(id, vehicleType, brand, licensePlate, status, null, licensePlate == null ? null : "WHITE");
        }
    }
    public record AdminVehicle(UUID id, UUID userId, String ownerName, String apartmentCode, String vehicleType,
                        String brand, String color, String licensePlate, String status, Instant createdAt,
                        String licensePlateColor) {
        public AdminVehicle(UUID id, UUID userId, String ownerName, String apartmentCode, String vehicleType,
                     String brand, String color, String licensePlate, String status, Instant createdAt) {
            this(id, userId, ownerName, apartmentCode, vehicleType, brand, color, licensePlate, status,
                    createdAt, licensePlate == null ? null : "WHITE");
        }
    }
    public record CreateAdminVehicleRequest(@NotNull UUID userId, @NotBlank String vehicleType, String brand, String color,
                                     String licensePlate, @NotBlank String status, String licensePlateColor) {
        public CreateAdminVehicleRequest(UUID userId, String vehicleType, String brand, String color,
                                  String licensePlate, String status) {
            this(userId, vehicleType, brand, color, licensePlate, status, null);
        }
    }
    public record UpdateAdminVehicleRequest(@NotNull UUID userId, @NotBlank String vehicleType, String brand, String color,
                                     String licensePlate, @NotBlank String status, String licensePlateColor) {
        public UpdateAdminVehicleRequest(UUID userId, String vehicleType, String brand, String color,
                                  String licensePlate, String status) {
            this(userId, vehicleType, brand, color, licensePlate, status, null);
        }
    }
    public record UpdateAdminVehicleStatusRequest(@NotBlank String status, @Size(max = 500) String reason) {
        public UpdateAdminVehicleStatusRequest(String status) { this(status, null); }
    }
    public record ApartmentView(Apartment apartment, List<Member> members, List<Vehicle> vehicles) {}
    public record Overview(String apartmentCode, long visitorsToday, long openRequests, long unreadNotifications,
                    int householdMemberCount, int vehicleCount) {}
    public record AdminOverview(long residentCount, long pendingVisitors, long openRequests,
                         long activeFacilities, long generalNotifications) {}

    /** Dữ liệu tối thiểu access-service cần để tra cứu tại chốt bảo vệ. */
    public record SecurityResident(UUID id, String fullName, String idCard, String block,
                            String apartmentCode, String phone, String status,
                            String verificationStatus) {}
    public record SecurityVehicle(UUID id, String licensePlate, String vehicleType, String brand,
                           String color, String ownerName, String apartmentCode,
                           String status, Instant createdAt, String licensePlateColor) {
        SecurityVehicle(UUID id, String licensePlate, String vehicleType, String brand,
                        String color, String ownerName, String apartmentCode,
                        String status, Instant createdAt) {
            this(id, licensePlate, vehicleType, brand, color, ownerName, apartmentCode, status,
                    createdAt, licensePlate == null ? null : "WHITE");
        }
    }
    public record RequestAttachment(String url, String kind) {}
    public record RequestHistoryEntry(String status, String note, String actorRole, Instant createdAt) {}
    public record ServiceRequest(UUID id, String title, String category, String detail,
                          Instant createdAt, String status,
                          List<RequestAttachment> attachments, List<RequestHistoryEntry> history,
                          Short rating, String ratingComment, Instant ratedAt) {}
    public record CreateServiceRequest(@NotBlank String title, @NotBlank String category, String detail,
                                @Size(max = 5) List<RequestAttachment> attachments) {
        public CreateServiceRequest(String title, String category, String detail) { this(title, category, detail, null); }
    }
    public record AdminServiceRequest(UUID id, String title, String category, String detail,
                               String apartmentCode, Instant createdAt, Instant updatedAt, String status,
                               List<RequestAttachment> attachments, List<RequestHistoryEntry> history,
                               Short rating, String ratingComment, Instant ratedAt,
                               UUID assigneeId, String assigneeName, String priority, Instant dueAt,
                               boolean overdue) {}
    /** assigneeId null = bo phan cong; priority null = giu muc hien tai. */
    public record AssignServiceRequest(UUID assigneeId, @Size(max = 120) String assigneeName, String priority,
                                Instant dueAt) {}
    public record UpdateServiceRequestStatus(@NotBlank String status, @Size(max = 1000) String note) {
        public UpdateServiceRequestStatus(String status) { this(status, null); }
    }
    public record RateServiceRequest(@NotNull @Min(1) @Max(5) Integer rating, @Size(max = 1000) String comment) {}

    public record Notification(UUID id, String title, String text, Instant createdAt, String type, boolean read) {}
    /** Bản ghi phát hành để ban quản lý xem lại lịch sử thông báo đã gửi. */
    public record AdminNotification(UUID id, String audience, UUID userId, String apartmentCode,
                             String title, String content, String type, Instant createdAt) {}
    public record CreateNotificationRequest(@NotBlank String audience, UUID userId, String apartmentCode,
                                     @NotBlank String title, @NotBlank String content, String type) {}

    public record Facility(UUID id, String name, String description, String location,
                    LocalTime openTime, LocalTime closeTime, boolean bookingRequired, String imageUrl,
                    boolean active) {}
    public record CreateFacilityRequest(@NotBlank String name, String description, String location,
                                 @NotNull LocalTime openTime, @NotNull LocalTime closeTime,
                                 boolean bookingRequired, @NotBlank String imageUrl) {}
    public record UpdateFacilityRequest(@NotBlank String name, String description, String location,
                                 @NotNull LocalTime openTime, @NotNull LocalTime closeTime,
                                 boolean bookingRequired, @NotBlank String imageUrl) {}
    public record Booking(UUID id, UUID facilityId, String facility, LocalDate date,
                   LocalTime startTime, LocalTime endTime, String status) {}
    public record AdminBooking(UUID id, UUID facilityId, UUID userId, String facility, String apartmentCode,
                        LocalDate date, LocalTime startTime, LocalTime endTime, String status,
                        Instant createdAt) {}
    public record CreateBookingRequest(@NotNull @FutureOrPresent LocalDate date,
                                @NotNull LocalTime startTime, @NotNull LocalTime endTime) {}
    public record UpdateBookingStatusRequest(@NotBlank String status) {}

    public record AssistantRequest(@NotBlank String question) {}
    public record AssistantResponse(String answer) {}
}
