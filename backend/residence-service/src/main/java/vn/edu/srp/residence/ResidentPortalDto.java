package vn.edu.srp.residence;

import jakarta.validation.constraints.FutureOrPresent;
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

final class ResidentPortalDto {
    private ResidentPortalDto() {}

    record Apartment(UUID id, String code, String block, short floor, BigDecimal areaSqm,
                     short bedrooms, short bathrooms, String status, long monthlyFee,
                     String note, String moveInDate) {}
    record Member(UUID id, String fullName, String relation, LocalDate dob, String phone, String job) {}
    record Vehicle(UUID id, String vehicleType, String brand, String licensePlate, String status,
                   String color, String licensePlateColor) {
        Vehicle(UUID id, String vehicleType, String brand, String licensePlate, String status) {
            this(id, vehicleType, brand, licensePlate, status, null, licensePlate == null ? null : "WHITE");
        }
    }
    record AdminVehicle(UUID id, UUID userId, String ownerName, String apartmentCode, String vehicleType,
                        String brand, String color, String licensePlate, String status, Instant createdAt,
                        String licensePlateColor) {
        AdminVehicle(UUID id, UUID userId, String ownerName, String apartmentCode, String vehicleType,
                     String brand, String color, String licensePlate, String status, Instant createdAt) {
            this(id, userId, ownerName, apartmentCode, vehicleType, brand, color, licensePlate, status,
                    createdAt, licensePlate == null ? null : "WHITE");
        }
    }
    record CreateAdminVehicleRequest(@NotNull UUID userId, @NotBlank String vehicleType, String brand, String color,
                                     String licensePlate, @NotBlank String status, String licensePlateColor) {
        CreateAdminVehicleRequest(UUID userId, String vehicleType, String brand, String color,
                                  String licensePlate, String status) {
            this(userId, vehicleType, brand, color, licensePlate, status, null);
        }
    }
    record UpdateAdminVehicleRequest(@NotNull UUID userId, @NotBlank String vehicleType, String brand, String color,
                                     String licensePlate, @NotBlank String status, String licensePlateColor) {
        UpdateAdminVehicleRequest(UUID userId, String vehicleType, String brand, String color,
                                  String licensePlate, String status) {
            this(userId, vehicleType, brand, color, licensePlate, status, null);
        }
    }
    record UpdateAdminVehicleStatusRequest(@NotBlank String status, @Size(max = 500) String reason) {
        UpdateAdminVehicleStatusRequest(String status) { this(status, null); }
    }
    record ApartmentView(Apartment apartment, List<Member> members, List<Vehicle> vehicles) {}
    record Overview(String apartmentCode, long visitorsToday, long openRequests, long unreadNotifications,
                    int householdMemberCount, int vehicleCount) {}
    record AdminOverview(long residentCount, long pendingVisitors, long openRequests,
                         long activeFacilities, long generalNotifications) {}

    /** Dữ liệu tối thiểu access-service cần để tra cứu tại chốt bảo vệ. */
    record SecurityResident(UUID id, String fullName, String idCard, String block,
                            String apartmentCode, String phone, String status,
                            String verificationStatus) {}
    record SecurityVehicle(UUID id, String licensePlate, String vehicleType, String brand,
                           String color, String ownerName, String apartmentCode,
                           String status, Instant createdAt, String licensePlateColor) {
        SecurityVehicle(UUID id, String licensePlate, String vehicleType, String brand,
                        String color, String ownerName, String apartmentCode,
                        String status, Instant createdAt) {
            this(id, licensePlate, vehicleType, brand, color, ownerName, apartmentCode, status,
                    createdAt, licensePlate == null ? null : "WHITE");
        }
    }
    record SecurityVisitor(UUID id, String visitorName, String phone, String apartmentCode,
                           LocalDate visitDate, String purpose, String accessCode,
                           String orderCode, String status, Instant createdAt) {}

    record Visitor(UUID id, String name, String phone, LocalDate date, String purpose,
                   String status, String code, String orderCode, Instant createdAt) {}
    record CreateVisitorRequest(@NotBlank String name, @NotBlank String phone,
                                @FutureOrPresent LocalDate date, @NotBlank String purpose) {}
    record AdminVisitor(UUID id, String name, String phone, String apartmentCode, LocalDate date,
                        String purpose, String status, String code, String orderCode, Instant createdAt) {}
    record UpdateVisitorStatusRequest(@NotBlank String status) {}
    record CreateSecurityDeliveryRequest(@NotBlank String apartmentCode, @NotBlank String shipperName,
                                         @NotBlank String shipperPhone, String orderCode) {}
    record DeliveryDecisionRequest(@NotBlank String status) {}
    record SecurityDeliveryActionRequest(@NotBlank String action, String recipientIdCard) {}

    record ServiceRequest(UUID id, String title, String category, String detail,
                          Instant createdAt, String status) {}
    record CreateServiceRequest(@NotBlank String title, @NotBlank String category, String detail) {}
    record AdminServiceRequest(UUID id, String title, String category, String detail,
                               String apartmentCode, Instant createdAt, Instant updatedAt, String status) {}
    record UpdateServiceRequestStatus(@NotBlank String status) {}

    record Notification(UUID id, String title, String text, Instant createdAt, String type, boolean read) {}
    /** Bản ghi phát hành để ban quản lý xem lại lịch sử thông báo đã gửi. */
    record AdminNotification(UUID id, String audience, UUID userId, String apartmentCode,
                             String title, String content, String type, Instant createdAt) {}
    record CreateNotificationRequest(@NotBlank String audience, UUID userId, String apartmentCode,
                                     @NotBlank String title, @NotBlank String content, String type) {}

    record Facility(UUID id, String name, String description, String location,
                    LocalTime openTime, LocalTime closeTime, boolean bookingRequired, String imageUrl,
                    boolean active) {}
    record CreateFacilityRequest(@NotBlank String name, String description, String location,
                                 @NotNull LocalTime openTime, @NotNull LocalTime closeTime,
                                 boolean bookingRequired, @NotBlank String imageUrl) {}
    record UpdateFacilityRequest(@NotBlank String name, String description, String location,
                                 @NotNull LocalTime openTime, @NotNull LocalTime closeTime,
                                 boolean bookingRequired, @NotBlank String imageUrl) {}
    record Booking(UUID id, UUID facilityId, String facility, LocalDate date,
                   LocalTime startTime, LocalTime endTime, String status) {}
    record AdminBooking(UUID id, UUID facilityId, UUID userId, String facility, String apartmentCode,
                        LocalDate date, LocalTime startTime, LocalTime endTime, String status,
                        Instant createdAt) {}
    record CreateBookingRequest(@NotNull @FutureOrPresent LocalDate date,
                                @NotNull LocalTime startTime, @NotNull LocalTime endTime) {}
    record UpdateBookingStatusRequest(@NotBlank String status) {}

    record AssistantRequest(@NotBlank String question) {}
    record AssistantResponse(String answer) {}
    record AccessVerification(boolean allowed, String subjectName, String apartmentCode, String reason) {}
}
