package vn.edu.srp.residence.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import vn.edu.srp.common.web.PageResponse;
import vn.edu.srp.residence.dto.CreateVisitorRequest;
import vn.edu.srp.residence.dto.DecideVisitorRequest;
import vn.edu.srp.residence.dto.VisitorResponse;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import vn.edu.srp.residence.exception.ApiException;
import vn.edu.srp.residence.exception.ApiExceptionHandler;
import vn.edu.srp.residence.service.VisitorService;

@WebMvcTest(VisitorController.class)
@ContextConfiguration(classes = { VisitorController.class, ApiExceptionHandler.class })
class VisitorControllerTest {

    @Autowired MockMvc mockMvc;
    @MockitoBean VisitorService service;

    private static final Instant FROM = Instant.parse("2026-12-01T01:00:00Z");
    private static final Instant TO = Instant.parse("2026-12-01T05:00:00Z");
    private static final String CREATE_BODY = "{\"fullName\":\"Le Van C\",\"phone\":\"0905000000\","
            + "\"apartmentCode\":\"A1-101\",\"validFrom\":\"2026-12-01T01:00:00Z\",\"validTo\":\"2026-12-01T05:00:00Z\"}";

    private VisitorResponse dto(UUID id, String status) {
        return new VisitorResponse(id, "ABC123", "Le Van C", "0905000000", null, "A1-101", "RESIDENT",
                FROM, TO, status, null, null, null, null, false, false, 0, null);
    }

    // --- POST /visitors ---

    @Test
    void dangKyKhachTruyenVaiTroNguoiDungVaBody() throws Exception {
        UUID id = UUID.randomUUID(), userId = UUID.randomUUID();
        when(service.register(any(), eq("RESIDENT"), eq(userId))).thenReturn(dto(id, "CHO_DUYET"));

        mockMvc.perform(post("/visitors").header("X-Roles", "RESIDENT").header("X-User-Id", userId)
                        .contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(id.toString()))
                .andExpect(jsonPath("$.code").value("ABC123"))
                .andExpect(jsonPath("$.status").value("CHO_DUYET"))
                .andExpect(jsonPath("$.validFrom").value("2026-12-01T01:00:00Z"));
        verify(service).register(new CreateVisitorRequest("Le Van C", "0905000000", null, "A1-101", FROM, TO, null, false, null),
                "RESIDENT", userId);
    }

    @Test
    void dangKyKhachKhongCoUserIdTruyenNull() throws Exception {
        when(service.register(any(), eq("SECURITY"), isNull())).thenReturn(dto(UUID.randomUUID(), "DA_DUYET"));

        mockMvc.perform(post("/visitors").header("X-Roles", "SECURITY")
                        .contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isCreated());
        verify(service).register(any(), eq("SECURITY"), isNull());
    }

    @Test
    void dangKyKhachThieuTruongBatBuocBi400() throws Exception {
        mockMvc.perform(post("/visitors").header("X-Roles", "RESIDENT")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"\",\"phone\":\"" + "1".repeat(21) + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.fullName").exists())
                .andExpect(jsonPath("$.errors.phone").exists())
                .andExpect(jsonPath("$.errors.validFrom").exists())
                .andExpect(jsonPath("$.errors.validTo").exists());
        verify(service, never()).register(any(), any(), any());
    }

    @Test
    void dangKyKhachThieuHeaderVaiTroBi400() throws Exception {
        mockMvc.perform(post("/visitors").contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isBadRequest());
        verify(service, never()).register(any(), any(), any());
    }

    @Test
    void dangKyKhachSaiVaiTroBi403() throws Exception {
        when(service.register(any(), eq("TECHNICIAN"), any()))
                .thenThrow(new ApiException(HttpStatus.FORBIDDEN, "khong du quyen dang ky khach"));

        mockMvc.perform(post("/visitors").header("X-Roles", "TECHNICIAN")
                        .contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.detail").value("khong du quyen dang ky khach"));
    }

    // --- PATCH /visitors/{id}/huy ---

    @Test
    void huyLuotThamTra204() throws Exception {
        UUID id = UUID.randomUUID(), userId = UUID.randomUUID();

        mockMvc.perform(patch("/visitors/" + id + "/huy").header("X-Roles", "RESIDENT").header("X-User-Id", userId))
                .andExpect(status().isNoContent());
        verify(service).cancel(id, "RESIDENT", userId);
    }

    @Test
    void huyLuotThamKhongTonTaiBi404() throws Exception {
        UUID id = UUID.randomUUID();
        doThrow(new ApiException(HttpStatus.NOT_FOUND, "khong tim thay luot tham"))
                .when(service).cancel(eq(id), any(), any());

        mockMvc.perform(patch("/visitors/" + id + "/huy").header("X-Roles", "RESIDENT"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("khong tim thay luot tham"));
    }

    @Test
    void huyLuotThamKhongConHuyDuocBi409() throws Exception {
        UUID id = UUID.randomUUID();
        doThrow(new ApiException(HttpStatus.CONFLICT, "luot tham khong con huy duoc"))
                .when(service).cancel(eq(id), any(), any());

        mockMvc.perform(patch("/visitors/" + id + "/huy").header("X-Roles", "MANAGER"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    void huyLuotThamCuaNguoiKhacBi403() throws Exception {
        UUID id = UUID.randomUUID();
        doThrow(new ApiException(HttpStatus.FORBIDDEN, "khong duoc huy luot tham cua nguoi khac"))
                .when(service).cancel(eq(id), any(), any());

        mockMvc.perform(patch("/visitors/" + id + "/huy").header("X-Roles", "RESIDENT").header("X-User-Id", UUID.randomUUID()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("khong duoc huy luot tham cua nguoi khac"));
    }

    @Test
    void huyLuotThamThieuHeaderVaiTroBi400() throws Exception {
        mockMvc.perform(patch("/visitors/" + UUID.randomUUID() + "/huy"))
                .andExpect(status().isBadRequest());
        verify(service, never()).cancel(any(), any(), any());
    }

    // --- PATCH /visitors/{id}/decision ---

    @Test
    void quyetDinhTruyenIdBodyVaHeader() throws Exception {
        UUID id = UUID.randomUUID(), userId = UUID.randomUUID();
        when(service.decide(eq(id), any(), eq("RESIDENT"), eq(userId))).thenReturn(dto(id, "DA_DUYET"));

        mockMvc.perform(patch("/visitors/" + id + "/decision").header("X-Roles", "RESIDENT").header("X-User-Id", userId)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"decision\":\"DUYET\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DA_DUYET"));
        verify(service).decide(id, new DecideVisitorRequest("DUYET", null, null), "RESIDENT", userId);
    }

    @Test
    void quyetDinhThieuDecisionBi400() throws Exception {
        mockMvc.perform(patch("/visitors/" + UUID.randomUUID() + "/decision").header("X-Roles", "MANAGER")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"" + "x".repeat(401) + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.decision").exists())
                .andExpect(jsonPath("$.errors.note").exists());
        verify(service, never()).decide(any(), any(), any(), any());
    }

    @Test
    void quyetDinhLuotDaXuLyBi409() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.decide(eq(id), any(), any(), any()))
                .thenThrow(new ApiException(HttpStatus.CONFLICT, "luot da duoc xu ly"));

        mockMvc.perform(patch("/visitors/" + id + "/decision").header("X-Roles", "MANAGER")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"decision\":\"DUYET\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("luot da duoc xu ly"));
    }

    @Test
    void quyetDinhKhongTonTaiBi404() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.decide(eq(id), any(), any(), any()))
                .thenThrow(new ApiException(HttpStatus.NOT_FOUND, "khong tim thay luot tham"));

        mockMvc.perform(patch("/visitors/" + id + "/decision").header("X-Roles", "MANAGER")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"decision\":\"DUYET\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void quyetDinhSaiVaiTroBi403() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.decide(eq(id), any(), eq("SECURITY"), any()))
                .thenThrow(new ApiException(HttpStatus.FORBIDDEN, "vai tro nay khong duoc xac nhan khach vang lai"));

        mockMvc.perform(patch("/visitors/" + id + "/decision").header("X-Roles", "SECURITY")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"decision\":\"DUYET\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    // --- GET /visitors/toi ---

    @Test
    void luotKhachCuaToiTruyenNguoiDungVaPhanTrang() throws Exception {
        UUID id = UUID.randomUUID(), userId = UUID.randomUUID();
        when(service.myVisits("RESIDENT", userId, 0, 10))
                .thenReturn(new PageResponse<>(List.of(dto(id, "CHO_DUYET")), 0, 10, 1, 1));

        mockMvc.perform(get("/visitors/toi").header("X-Roles", "RESIDENT").header("X-User-Id", userId)
                        .param("page", "0").param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value(id.toString()))
                .andExpect(jsonPath("$.total").value(1));
        verify(service).myVisits("RESIDENT", userId, 0, 10);
    }

    @Test
    void luotKhachCuaToiKhongPhaiCuDanBi403() throws Exception {
        when(service.myVisits(eq("SECURITY"), any(), any(), any()))
                .thenThrow(new ApiException(HttpStatus.FORBIDDEN, "chi cu dan moi xem duoc luot khach cua minh"));

        mockMvc.perform(get("/visitors/toi").header("X-Roles", "SECURITY"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("chi cu dan moi xem duoc luot khach cua minh"));
    }

    @Test
    void luotKhachCuaToiUserIdSaiDinhDangBi400() throws Exception {
        mockMvc.perform(get("/visitors/toi").header("X-Roles", "RESIDENT").header("X-User-Id", "khong-phai-uuid"))
                .andExpect(status().isBadRequest());
        verify(service, never()).myVisits(any(), any(), any(), any());
    }

    // --- GET /visitors ---

    @Test
    void danhSachTruyenDuBoLoc() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.findAll("MANAGER", "A1-101", "DA_DUYET", "RESIDENT", FROM, TO, 2, 20))
                .thenReturn(new PageResponse<>(List.of(dto(id, "DA_DUYET")), 2, 20, 41, 3));

        mockMvc.perform(get("/visitors").header("X-Roles", "MANAGER")
                        .param("apartmentCode", "A1-101").param("status", "DA_DUYET").param("createdBy", "RESIDENT")
                        .param("from", "2026-12-01T01:00:00Z").param("to", "2026-12-01T05:00:00Z")
                        .param("page", "2").param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].apartmentCode").value("A1-101"))
                .andExpect(jsonPath("$.page").value(2))
                .andExpect(jsonPath("$.total").value(41));
        verify(service).findAll("MANAGER", "A1-101", "DA_DUYET", "RESIDENT", FROM, TO, 2, 20);
    }

    @Test
    void danhSachKhongBoLocTruyenNull() throws Exception {
        when(service.findAll("SECURITY", null, null, null, null, null, null, null))
                .thenReturn(new PageResponse<>(List.of(), 0, 20, 0, 0));

        mockMvc.perform(get("/visitors").header("X-Roles", "SECURITY"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty());
        verify(service).findAll("SECURITY", null, null, null, null, null, null, null);
    }

    @Test
    void danhSachSaiVaiTroBi403() throws Exception {
        when(service.findAll(eq("RESIDENT"), any(), any(), any(), any(), any(), any(), any()))
                .thenThrow(new ApiException(HttpStatus.FORBIDDEN, "khong du quyen xem toan bo luot khach"));

        mockMvc.perform(get("/visitors").header("X-Roles", "RESIDENT"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.detail").value("khong du quyen xem toan bo luot khach"));
    }

    @Test
    void danhSachThieuHeaderVaiTroBi400() throws Exception {
        mockMvc.perform(get("/visitors"))
                .andExpect(status().isBadRequest());
        verify(service, never()).findAll(any(), any(), any(), any(), any(), any(), any(), any());
    }
}
