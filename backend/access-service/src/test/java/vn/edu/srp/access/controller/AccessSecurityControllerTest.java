package vn.edu.srp.access.controller;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import vn.edu.srp.access.dto.AccessDto;
import vn.edu.srp.access.exception.AccessApiException;
import vn.edu.srp.access.exception.AccessExceptionHandler;
import vn.edu.srp.access.exception.ApiExceptionHandler;
import vn.edu.srp.access.service.AccessSecurityService;

/** standaloneSetup thay cho @WebMvcTest — xem AlertControllerTest. */
class AccessSecurityControllerTest {

    AccessSecurityService service = mock(AccessSecurityService.class);
    MockMvc mvc;

    private static final UUID ID = UUID.randomUUID();
    private static final UUID USER = UUID.randomUUID();
    private static final Instant T = Instant.parse("2026-11-30T02:00:00Z");

    private static final String VERIFY_BODY = "{\"subjectType\":\"RESIDENT\",\"subjectName\":\"Nguyen Van A\","
            + "\"identifier\":\"079200000001\",\"apartmentCode\":\"A1-101\",\"accessMethod\":\"MANUAL\","
            + "\"direction\":\"IN\",\"decision\":\"ALLOWED\",\"note\":\"quen the\"}";
    private static final String INCIDENT_BODY = "{\"title\":\"Cua ket\",\"incidentType\":\"THIET_BI\","
            + "\"severity\":\"CAO\",\"location\":\"Sanh A\",\"description\":\"Cua khong dong\"}";
    private static final String CAMERA_BODY = "{\"name\":\"Cam sanh\",\"location\":\"Sanh A\",\"status\":\"ONLINE\","
            + "\"ipAddress\":\"192.168.1.30\",\"resolution\":\"1080p\",\"brand\":\"Hikvision\"}";

    @BeforeEach
    void dung() {
        mvc = MockMvcBuilders.standaloneSetup(new AccessSecurityController(service))
                .setControllerAdvice(new ApiExceptionHandler(), new AccessExceptionHandler()).build();
    }

    private static AccessDto.AccessEventResponse suKien() {
        return new AccessDto.AccessEventResponse(ID, "RESIDENT", "Nguyen Van A", "079200000001", "A1-101",
                "MANUAL", "IN", "ALLOWED", "quen the", T, "CONG_CHINH");
    }

    private static AccessDto.IncidentResponse suCo(String trangThai) {
        return new AccessDto.IncidentResponse(ID, "Cua ket", "THIET_BI", "CAO", "Sanh A", "Cua khong dong",
                trangThai, T, T);
    }

    private static AccessDto.CameraResponse camera() {
        return new AccessDto.CameraResponse(ID, "Cam sanh", "Sanh A", "ONLINE", "192.168.1.30", "1080p",
                "Hikvision", null, T, T);
    }

    private static AccessDto.CameraRequest cameraReq() {
        return new AccessDto.CameraRequest("Cam sanh", "Sanh A", "ONLINE", "192.168.1.30", "1080p", "Hikvision", null);
    }

    // --- bang dieu khien / tong quan ---

    @Test
    void dashboardTraSoLieu() throws Exception {
        when(service.dashboard()).thenReturn(new AccessDto.Dashboard(10, 8, 2, 1, 5));
        mvc.perform(get("/security/dashboard"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalEvents").value(10))
                .andExpect(jsonPath("$.deniedEvents").value(2))
                .andExpect(jsonPath("$.activePeople").value(5));
    }

    @Test
    void todayTraTongQuanHomNay() throws Exception {
        when(service.today()).thenReturn(new AccessDto.TodayOverview(7, 3, 2));
        mvc.perform(get("/security/today"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.entriesToday").value(7))
                .andExpect(jsonPath("$.exitsToday").value(3))
                .andExpect(jsonPath("$.visitorsInside").value(2));
    }

    // --- tro ly ---

    @Test
    void assistantTruyenCauHoi() throws Exception {
        AccessDto.AssistantRequest req = new AccessDto.AssistantRequest("hom nay bao nhieu luot?");
        when(service.assistant(req)).thenReturn(new AccessDto.AssistantResponse("12 luot"));
        mvc.perform(post("/security/assistant").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"hom nay bao nhieu luot?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value("12 luot"));
        verify(service).assistant(req);
    }

    @Test
    void assistantCauHoiRongTra400() throws Exception {
        mvc.perform(post("/security/assistant").contentType(MediaType.APPLICATION_JSON).content("{\"question\":\" \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.question").exists());
        verify(service, never()).assistant(any());
    }

    // --- nhat ky ra vao ---

    @Test
    void eventsTruyenDuBoLoc() throws Exception {
        Instant from = Instant.parse("2026-11-29T00:00:00Z");
        Instant to = Instant.parse("2026-11-30T00:00:00Z");
        when(service.events("nguyen", from, to, "IN", "ALLOWED", "FACE", "CONG_CHINH")).thenReturn(List.of(suKien()));
        mvc.perform(get("/security/access-events").param("query", "nguyen")
                        .param("from", from.toString()).param("to", to.toString())
                        .param("direction", "IN").param("decision", "ALLOWED")
                        .param("method", "FACE").param("gate", "CONG_CHINH"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].subjectName").value("Nguyen Van A"))
                .andExpect(jsonPath("$[0].gate").value("CONG_CHINH"));
        verify(service).events("nguyen", from, to, "IN", "ALLOWED", "FACE", "CONG_CHINH");
    }

    @Test
    void eventsKhongBoLocThiTruyenNull() throws Exception {
        when(service.events(null, null, null, null, null, null, null)).thenReturn(List.of());
        mvc.perform(get("/security/access-events"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
        verify(service).events(null, null, null, null, null, null, null);
    }

    @Test
    void eventsThoiGianSaiDinhDangTra400() throws Exception {
        mvc.perform(get("/security/access-events").param("from", "hom-qua"))
                .andExpect(status().isBadRequest());
        verify(service, never()).events(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void eventsBoLocKhongHopLeTraProblemDetail() throws Exception {
        when(service.events(null, null, null, "LEN", null, null, null))
                .thenThrow(new AccessApiException(HttpStatus.BAD_REQUEST, "chiều ra vào không hợp lệ"));
        mvc.perform(get("/security/access-events").param("direction", "LEN"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.detail").value("chiều ra vào không hợp lệ"));
    }

    // --- tra cuu ---

    @Test
    void residentsTruyenTuKhoa() throws Exception {
        when(service.residentLookup("A1")).thenReturn(List.of(new AccessDto.ResidentLookup(ID, "Nguyen Van A",
                "079200000001", "A", "A1-101", "0900000000", "ACTIVE", "VERIFIED")));
        mvc.perform(get("/security/residents").param("query", "A1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].fullName").value("Nguyen Van A"))
                .andExpect(jsonPath("$[0].apartmentCode").value("A1-101"));
        verify(service).residentLookup("A1");
    }

    @Test
    void vehiclesTruyenTuKhoa() throws Exception {
        when(service.vehicleLookup("51A")).thenReturn(List.of(new AccessDto.VehicleLookup(ID, "51A-12345", "CAR",
                "Toyota", "Trang", "Nguyen Van A", "A1-101", "ACTIVE", T, "TRANG")));
        mvc.perform(get("/security/vehicles").param("query", "51A"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].licensePlate").value("51A-12345"));
        verify(service).vehicleLookup("51A");
    }

    // --- xac minh thu cong ---

    @Test
    void verifyTra201VaTruyenNguoiThaoTac() throws Exception {
        AccessDto.VerifyRequest req = new AccessDto.VerifyRequest("RESIDENT", "Nguyen Van A", "079200000001",
                "A1-101", "MANUAL", "IN", "ALLOWED", "quen the");
        when(service.verify(req, USER)).thenReturn(suKien());
        mvc.perform(post("/security/access-events/verify").header("X-User-Id", USER)
                        .contentType(MediaType.APPLICATION_JSON).content(VERIFY_BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(ID.toString()))
                .andExpect(jsonPath("$.decision").value("ALLOWED"));
        verify(service).verify(req, USER);
    }

    @Test
    void verifyThieuHeaderNguoiDungTra400() throws Exception {
        mvc.perform(post("/security/access-events/verify").contentType(MediaType.APPLICATION_JSON).content(VERIFY_BODY))
                .andExpect(status().isBadRequest());
        verify(service, never()).verify(any(), any());
    }

    @Test
    void verifyHeaderNguoiDungKhongPhaiUuidTra400() throws Exception {
        mvc.perform(post("/security/access-events/verify").header("X-User-Id", "abc")
                        .contentType(MediaType.APPLICATION_JSON).content(VERIFY_BODY))
                .andExpect(status().isBadRequest());
        verify(service, never()).verify(any(), any());
    }

    @Test
    void verifyThieuTruongBatBuocTra400() throws Exception {
        mvc.perform(post("/security/access-events/verify").header("X-User-Id", USER)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"subjectType\":\"RESIDENT\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.identifier").exists())
                .andExpect(jsonPath("$.errors.accessMethod").exists())
                .andExpect(jsonPath("$.errors.direction").exists())
                .andExpect(jsonPath("$.errors.decision").exists());
        verify(service, never()).verify(any(), any());
    }

    // --- su co ---

    @Test
    void incidentsTraDanhSach() throws Exception {
        when(service.incidents()).thenReturn(List.of(suCo("OPEN")));
        mvc.perform(get("/security/incidents"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].title").value("Cua ket"))
                .andExpect(jsonPath("$[0].status").value("OPEN"));
    }

    @Test
    void taoSuCoTra201VaTruyenNguoiBao() throws Exception {
        AccessDto.CreateIncidentRequest req = new AccessDto.CreateIncidentRequest("Cua ket", "THIET_BI", "CAO",
                "Sanh A", "Cua khong dong");
        when(service.createIncident(req, USER)).thenReturn(suCo("OPEN"));
        mvc.perform(post("/security/incidents").header("X-User-Id", USER)
                        .contentType(MediaType.APPLICATION_JSON).content(INCIDENT_BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.severity").value("CAO"));
        verify(service).createIncident(req, USER);
    }

    @Test
    void taoSuCoThieuHeaderNguoiDungTra400() throws Exception {
        mvc.perform(post("/security/incidents").contentType(MediaType.APPLICATION_JSON).content(INCIDENT_BODY))
                .andExpect(status().isBadRequest());
        verify(service, never()).createIncident(any(), any());
    }

    @Test
    void taoSuCoThieuTieuDeTra400() throws Exception {
        mvc.perform(post("/security/incidents").header("X-User-Id", USER).contentType(MediaType.APPLICATION_JSON)
                        .content(INCIDENT_BODY.replace("\"Cua ket\"", "\"\"")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.title").exists());
        verify(service, never()).createIncident(any(), any());
    }

    @Test
    void capNhatSuCoTruyenIdVaTrangThai() throws Exception {
        AccessDto.UpdateIncidentRequest req = new AccessDto.UpdateIncidentRequest("RESOLVED");
        when(service.updateIncident(ID, req)).thenReturn(suCo("RESOLVED"));
        mvc.perform(patch("/security/incidents/{id}", ID).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"RESOLVED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESOLVED"));
        verify(service).updateIncident(ID, req);
    }

    @Test
    void capNhatSuCoThieuTrangThaiTra400() throws Exception {
        mvc.perform(patch("/security/incidents/{id}", ID).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.status").exists());
        verify(service, never()).updateIncident(any(), any());
    }

    @Test
    void capNhatSuCoKhongTonTaiTra404() throws Exception {
        when(service.updateIncident(eq(ID), any()))
                .thenThrow(new AccessApiException(HttpStatus.NOT_FOUND, "không tìm thấy sự cố"));
        mvc.perform(patch("/security/incidents/{id}", ID).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"RESOLVED\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.detail").value("không tìm thấy sự cố"));
    }

    // --- camera an ninh ---

    @Test
    void camerasTraDanhSach() throws Exception {
        when(service.cameras()).thenReturn(List.of(camera()));
        mvc.perform(get("/security/cameras"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Cam sanh"))
                .andExpect(jsonPath("$[0].ipAddress").value("192.168.1.30"));
    }

    @Test
    void taoCameraTra201() throws Exception {
        when(service.createCamera(cameraReq())).thenReturn(camera());
        mvc.perform(post("/security/cameras").contentType(MediaType.APPLICATION_JSON).content(CAMERA_BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(ID.toString()));
        verify(service).createCamera(cameraReq());
    }

    @Test
    void taoCameraThieuTenTra400() throws Exception {
        mvc.perform(post("/security/cameras").contentType(MediaType.APPLICATION_JSON)
                        .content(CAMERA_BODY.replace("\"name\":\"Cam sanh\",", "")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.name").exists());
        verify(service, never()).createCamera(any());
    }

    @Test
    void taoCameraTrungTenTra409() throws Exception {
        when(service.createCamera(any()))
                .thenThrow(new AccessApiException(HttpStatus.CONFLICT, "tên camera đã tồn tại"));
        mvc.perform(post("/security/cameras").contentType(MediaType.APPLICATION_JSON).content(CAMERA_BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.detail").value("tên camera đã tồn tại"));
    }

    @Test
    void capNhatCameraTruyenIdVaBody() throws Exception {
        when(service.updateCamera(ID, cameraReq())).thenReturn(camera());
        mvc.perform(patch("/security/cameras/{id}", ID).contentType(MediaType.APPLICATION_JSON).content(CAMERA_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Cam sanh"));
        verify(service).updateCamera(ID, cameraReq());
    }

    @Test
    void capNhatCameraRtspQuaDaiTra400() throws Exception {
        String body = CAMERA_BODY.replace("}", ",\"rtspUrl\":\"rtsp://" + "a".repeat(300) + "\"}");
        mvc.perform(patch("/security/cameras/{id}", ID).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.rtspUrl").exists());
        verify(service, never()).updateCamera(any(), any());
    }

    @Test
    void capNhatCameraKhongTonTaiTra404() throws Exception {
        when(service.updateCamera(eq(ID), any()))
                .thenThrow(new AccessApiException(HttpStatus.NOT_FOUND, "không tìm thấy camera"));
        mvc.perform(patch("/security/cameras/{id}", ID).contentType(MediaType.APPLICATION_JSON).content(CAMERA_BODY))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("không tìm thấy camera"));
    }

    @Test
    void xoaCameraTra204() throws Exception {
        mvc.perform(delete("/security/cameras/{id}", ID))
                .andExpect(status().isNoContent());
        verify(service).deleteCamera(ID);
    }

    @Test
    void xoaCameraKhongTonTaiTra404() throws Exception {
        doThrow(new AccessApiException(HttpStatus.NOT_FOUND, "không tìm thấy camera")).when(service).deleteCamera(ID);
        mvc.perform(delete("/security/cameras/{id}", ID))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.detail").value("không tìm thấy camera"));
    }
}
