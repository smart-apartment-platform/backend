package vn.edu.srp.access.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import vn.edu.srp.access.service.FaceScanService;
import vn.edu.srp.access.util.RtspUrls;

public final class AccessDto {
    private AccessDto() { }

    public record Dashboard(long totalEvents, long allowedEvents, long deniedEvents,
                            long openIncidents, long activePeople) { }

    /** Bang dieu khien cua ban quan ly: luot ra/vao duoc cho phep hom nay, khach dang trong toa. */
    public record TodayOverview(long entriesToday, long exitsToday, long visitorsInside) { }

    public record AccessEventResponse(UUID id, String subjectType, String subjectName, String identifier,
                                      String apartmentCode, String accessMethod, String direction,
                                      String decision, String note, Instant occurredAt, String gate) { }

    public record ResidentLookup(UUID id, String fullName, String idCard, String block,
                                 String apartmentCode, String phone, String status,
                                 String verificationStatus) { }

    public record VehicleLookup(UUID id, String licensePlate, String vehicleType, String brand,
                                String color, String ownerName, String apartmentCode,
                                String status, Instant createdAt, String licensePlateColor) { }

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
                             String subjectName, String apartmentCode, String residentStatus,
                             /** Khung nay vua ghi mot dong nhat ky moi — false khi chi la khung lap cua luot da ghi. */
                             boolean recorded) { }

    /**
     * Bao ve chot mot luot quet roi vao vung giua.
     *
     * <p>CO Y chi co hai truong: khong co similarity/liveness nao o day. Diem ghi
     * vao nhat ky doc tu trang thai da luu phia may chu — kiosk la mot trang web
     * chay tren may o sanh, khong tin duoc de no tu khai diem.
     */
    public record FaceConfirmRequest(@NotNull UUID pendingId, @NotNull Boolean allow) { }

    /**
     * Mot luot quet vung giua tu camera RTSP dang cho bao ve chot — body cua WS face.pending
     * va phan tu cua GET /security/face/pending (contract C5/C6). cameraName null neu camera
     * da bi xoa trong luc luot con cho.
     */
    public record FacePendingResponse(String pendingId, UUID cameraId, String cameraName,
                                      String gate, String direction, String subjectName,
                                      String apartmentCode, String residentStatus,
                                      double similarity, double liveness, Instant taoLuc,
                                      /** Vi sao phai hoi bao ve; bat dau "nguy co anh gia" = cong vua co anh gia. */
                                      String lyDo) { }

    /** GET /internal/cameras (contract C1): URL RTSP DAY DU — chi ai-service goi, gateway chan. */
    public record InternalCamera(UUID id, String rtspUrl, String gate, String direction) { }

    /** PATCH /internal/cameras/{id}/ket-noi (contract C2). lastFrameAt co the null. */
    public record CameraKetNoiRequest(@NotNull Boolean online, Instant lastFrameAt) { }

    public record CameraResponse(UUID id, String name, String location, String status,
                                 String ipAddress, String resolution, String brand,
                                 /** Da che mat khau; null = chua cau hinh xem truc tiep. */
                                 String rtspUrl,
                                 Instant createdAt, Instant updatedAt) { }

    public record CameraRequest(
            @NotBlank @Size(max = 160) String name,
            @NotBlank @Size(max = 180) String location,
            @NotBlank @Size(max = 20) String status,
            @NotBlank @Size(max = 120) String ipAddress,
            @NotBlank @Size(max = 20) String resolution,
            @NotBlank @Size(max = 80) String brand,
            /** Khong bat buoc. Gui lai URL co *** = giu mat khau cu (nhu camera cong). */
            @Size(max = 300) String rtspUrl) { }

    /** Mot cong ra vao: toi da mot bo cua va mot camera quet mat (V11). null = chua co. */
    public record GateResponse(UUID id, String ten, String ma, DoorResponse door, GateCameraResponse camera) { }

    /** rtspUrl LUON da che mat khau (RtspUrls.che), null voi KIOSK. */
    public record GateCameraResponse(UUID id, String ten, String loai, String rtspUrl, String direction,
                                     boolean trucTuyen, Instant khungCuoiLuc) { }

    /** PUT: camera null = xoa camera cua cong. */
    public record GateRequest(@NotBlank @Size(max = 120) String ten, UUID doorId,
                              @Valid GateCameraRequest camera) { }

    /** id trung camera hien tai = sua; khong co = thay bang camera moi. rtspUrl co *** = giu mat khau cu. */
    public record GateCameraRequest(UUID id, @Size(max = 120) String ten, @Size(max = 10) String loai,
                                    @Size(max = 300) String rtspUrl, @Size(max = 3) String direction) { }

    /** Mot bo cua tu dong. cameras = ten cac camera quet mat cua cong dang gan cua nay. */
    public record DoorResponse(UUID id, String deviceId, String ten, String trangThai, boolean trucTuyen,
                               Boolean dangKhoa, Boolean cuaDangMo, String firmware, String ip,
                               Instant lanCuoiThay, List<String> cameras) { }

    public record DoorUpdateRequest(@Size(max = 120) String ten, @NotBlank String trangThai) { }

    public record DoorOpenRequest(@Size(max = 200) String lyDo) { }

    public record AssistantRequest(@NotBlank @Size(max = 500) String question) { }

    public record AssistantResponse(String answer) { }
}
