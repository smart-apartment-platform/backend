package vn.edu.srp.access.controller;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import vn.edu.srp.access.dto.AlertResponse;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import vn.edu.srp.access.exception.AccessApiException;
import vn.edu.srp.access.exception.AccessExceptionHandler;
import vn.edu.srp.access.exception.ApiExceptionHandler;
import vn.edu.srp.access.AccessServiceApplication;
import vn.edu.srp.access.service.AlertService;

/**
 * standaloneSetup thay cho @WebMvcTest: @EnableJpaRepositories("vn.edu.srp") tren
 * AccessServiceApplication keo repository JPA vao slice web va context khong khoi dong duoc.
 */
class AlertControllerTest {

    AlertService service = mock(AlertService.class);
    MockMvc mvc;

    @BeforeEach
    void dung() {
        mvc = MockMvcBuilders.standaloneSetup(new AlertController(service))
                .setControllerAdvice(new ApiExceptionHandler(), new AccessExceptionHandler()).build();
    }

    private static final UUID ID = UUID.randomUUID();
    private static final UUID USER = UUID.randomUUID();

    private static AlertResponse mau(String trangThai) {
        Instant t = Instant.parse("2026-10-06T03:00:00Z");
        return new AlertResponse(ID, "NGUOI_LA", "CAO", "UNKNOWN", "KHONG XAC DINH", null, "CONG_CHINH",
                "khong nhan ra", UUID.randomUUID(), 2, t, t, trangThai, null, null, null);
    }

    @Test
    void danhSachMacDinhMoi() throws Exception {
        when(service.danhSach("MOI", 0, 50)).thenReturn(List.of(mau("MOI")));
        mvc.perform(get("/security/alerts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].loai").value("NGUOI_LA"))
                .andExpect(jsonPath("$[0].soLan").value(2));
    }

    @Test
    void demMoi() throws Exception {
        when(service.demMoi()).thenReturn(3L);
        mvc.perform(get("/security/alerts/dem-moi"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.soLuong").value(3));
    }

    @Test
    void xuLyTruyenGhiChuVaNguoiBam() throws Exception {
        when(service.xuLy(eq(ID), eq("da kiem"), eq(USER))).thenReturn(mau("DA_XU_LY"));
        mvc.perform(patch("/security/alerts/{id}/xu-ly", ID).header("X-User-Id", USER)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"ghiChu\":\"da kiem\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.trangThai").value("DA_XU_LY"));
    }

    @Test
    void xuLyKhongBodyVanDuoc() throws Exception {
        when(service.xuLy(eq(ID), eq(null), eq(USER))).thenReturn(mau("DA_XU_LY"));
        mvc.perform(patch("/security/alerts/{id}/xu-ly", ID).header("X-User-Id", USER))
                .andExpect(status().isOk());
    }

    @Test
    void chuyenSuCoXungDotTra409() throws Exception {
        when(service.chuyenSuCo(eq(ID), eq(null), eq(USER)))
                .thenThrow(new AccessApiException(HttpStatus.CONFLICT, "canh bao da duoc xu ly"));
        mvc.perform(post("/security/alerts/{id}/chuyen-su-co", ID).header("X-User-Id", USER)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isConflict());
    }
}
