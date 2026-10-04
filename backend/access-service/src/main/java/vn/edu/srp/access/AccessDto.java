package vn.edu.srp.access;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

public final class AccessDto {
    private AccessDto() { }

    public record Dashboard(long totalEvents, long allowedEvents, long deniedEvents,
                            long openIncidents, long activePeople) { }

    public record AccessEventResponse(UUID id, String subjectType, String subjectName, String identifier,
                                      String apartmentCode, String accessMethod, String direction,
                                      String decision, String note, Instant occurredAt) { }

    public record ResidentLookup(UUID id, String fullName, String idCard, String block,
                                 String apartmentCode, String phone, String status,
                                 String verificationStatus) { }

    public record VehicleLookup(UUID id, String licensePlate, String vehicleType, String brand,
                                String color, String ownerName, String apartmentCode,
                                String status, Instant createdAt, String licensePlateColor) { }

    public record VisitorLookup(UUID id, String visitorName, String phone, String apartmentCode,
                                String visitDate, String purpose, String accessCode,
                                String orderCode, String status, Instant createdAt) { }

    public record CreateDeliveryRequest(@NotBlank @Size(max = 50) String apartmentCode,
                                         @NotBlank @Size(max = 150) String shipperName,
                                         @NotBlank @Size(max = 30) String shipperPhone,
                                         @Size(max = 120) String orderCode) { }

    public record DeliveryActionRequest(@NotBlank @Size(max = 30) String action,
                                        @Size(max = 30) String recipientIdCard) { }

    public record VerifyRequest(
            @NotBlank @Size(max = 30) String subjectType,
            @Size(max = 150) String subjectName,
            @NotBlank @Size(max = 120) String identifier,
            @Size(max = 50) String apartmentCode,
            @NotBlank @Size(max = 30) String accessMethod,
            @NotBlank @Size(max = 10) String direction,
            @NotBlank @Size(max = 10) String decision,
            @Size(max = 500) String note) { }

    public record IncidentResponse(UUID id, String title, String incidentType, String severity,
                                   String location, String description, String status,
                                   Instant createdAt, Instant updatedAt) { }

    public record CreateIncidentRequest(
            @NotBlank @Size(max = 180) String title,
            @NotBlank @Size(max = 40) String incidentType,
            @NotBlank @Size(max = 20) String severity,
            @NotBlank @Size(max = 180) String location,
            @NotBlank @Size(max = 2000) String description) { }

    public record UpdateIncidentRequest(@NotBlank @Size(max = 20) String status) { }

    /**
     * Mot khuon mat trong khung hinh kiosk gui len. pendingId chi co khi PENDING.
     *
     * <p>subjectName/apartmentCode/residentStatus co cho MOI quyet dinh, khong rieng
     * PENDING — nguoi duoc nhan ra sach se khong bao gio sinh luot cho, nen neu chi tra
     * cho PENDING thi nhat ky cua bao ve chi la mot cot UUID. Ket qua tra duoc DEM theo
     * residentId (xem FaceScanService.hoSoCuaCuDan) nen mot nguoi dung truoc camera van
     * chi ton dung mot loi goi mang moi TTL, khong phai moi khung hinh.
     *
     * <p>Ca ba van co the null: khong nhan ra ai, hoac residence-service khong tra loi
     * duoc. Thieu ten thi bao ve chot bang anh, con lam hong ca luot quet thi khong.
     *
     * <p>residentStatus di kem CO CHU DICH: hien ten ma giau trang thai con te hon
     * khong hien gi, vi bao ve doc thay ten quen roi cho vao nhu cu dan binh thuong
     * trong khi nguoi do da MOVED_OUT.
     */
    public record FaceResult(int[] bbox, String residentId, double similarity, double liveness,
                             String decision, String reason, String pendingId,
                             String subjectName, String apartmentCode, String residentStatus) { }

    /**
     * Bao ve chot mot luot quet roi vao vung giua.
     *
     * <p>CO Y chi co hai truong: khong co similarity/liveness nao o day. Diem ghi
     * vao nhat ky doc tu trang thai da luu phia may chu — kiosk la mot trang web
     * chay tren may o sanh, khong tin duoc de no tu khai diem.
     */
    public record FaceConfirmRequest(@NotNull UUID pendingId, @NotNull Boolean allow) { }

    public record CameraResponse(UUID id, String name, String location, String status,
                                 String ipAddress, String resolution, String brand,
                                 Instant createdAt, Instant updatedAt) { }

    public record CameraRequest(
            @NotBlank @Size(max = 160) String name,
            @NotBlank @Size(max = 180) String location,
            @NotBlank @Size(max = 20) String status,
            @NotBlank @Size(max = 120) String ipAddress,
            @NotBlank @Size(max = 20) String resolution,
            @NotBlank @Size(max = 80) String brand) { }

    public record AssistantRequest(@NotBlank @Size(max = 500) String question) { }

    public record AssistantResponse(String answer) { }
}
