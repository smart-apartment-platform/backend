package vn.edu.srp.access.controller;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import vn.edu.srp.access.dto.InsideVisitor;
import vn.edu.srp.access.dto.ScanResult;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import vn.edu.srp.access.exception.AccessExceptionHandler;
import vn.edu.srp.access.exception.ApiExceptionHandler;
import vn.edu.srp.access.service.ScanService;

/** standaloneSetup thay cho @WebMvcTest — xem AlertControllerTest. */
class GateControllerTest {

    ScanService scanService = mock(ScanService.class);
    MockMvc mvc;

    private static final UUID GUARD = UUID.randomUUID();

    @BeforeEach
    void dung() {
        mvc = MockMvcBuilders.standaloneSetup(new GateController(scanService))
                .setControllerAdvice(new ApiExceptionHandler(), new AccessExceptionHandler()).build();
    }

    @Test
    void scanChoVaoTruyenDungThamSo() throws Exception {
        when(scanService.scan("ABC123", "IN", "CONG_CHINH", GUARD))
                .thenReturn(ScanResult.allow("Nguyen Van A", "A1-101"));
        mvc.perform(post("/security/gate/scan").header("X-User-Id", GUARD).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"ABC123\",\"direction\":\"IN\",\"gate\":\"CONG_CHINH\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.allowed").value(true))
                .andExpect(jsonPath("$.fullName").value("Nguyen Van A"))
                .andExpect(jsonPath("$.apartmentCode").value("A1-101"));
        verify(scanService).scan("ABC123", "IN", "CONG_CHINH", GUARD);
    }

    @Test
    void scanTuChoiVanTra200KemLyDo() throws Exception {
        when(scanService.scan(null, "OUT", null, GUARD)).thenReturn(ScanResult.refuse("thieu ma"));
        mvc.perform(post("/security/gate/scan").header("X-User-Id", GUARD).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"direction\":\"OUT\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.allowed").value(false))
                .andExpect(jsonPath("$.reason").value("thieu ma"));
        verify(scanService).scan(null, "OUT", null, GUARD);
    }

    @Test
    void scanThieuHeaderNguoiDungTra400() throws Exception {
        mvc.perform(post("/security/gate/scan").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"ABC123\",\"direction\":\"IN\"}"))
                .andExpect(status().isBadRequest());
        verify(scanService, never()).scan(any(), any(), any(), any());
    }

    @Test
    void scanHeaderNguoiDungKhongPhaiUuidTra400() throws Exception {
        mvc.perform(post("/security/gate/scan").header("X-User-Id", "bao-ve").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"ABC123\",\"direction\":\"IN\"}"))
                .andExpect(status().isBadRequest());
        verify(scanService, never()).scan(any(), any(), any(), any());
    }

    @Test
    void scanThieuChieuTra400() throws Exception {
        mvc.perform(post("/security/gate/scan").header("X-User-Id", GUARD).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"ABC123\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.direction").exists());
        verify(scanService, never()).scan(any(), any(), any(), any());
    }

    @Test
    void scanChieuSaiTra400() throws Exception {
        mvc.perform(post("/security/gate/scan").header("X-User-Id", GUARD).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"ABC123\",\"direction\":\"LEN\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.direction").exists());
        verify(scanService, never()).scan(any(), any(), any(), any());
    }

    @Test
    void scanMaQuaDaiTra400() throws Exception {
        mvc.perform(post("/security/gate/scan").header("X-User-Id", GUARD).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"" + "x".repeat(65) + "\",\"direction\":\"IN\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.code").exists());
        verify(scanService, never()).scan(any(), any(), any(), any());
    }

    @Test
    void insideTraVeKhachTrongToa() throws Exception {
        Instant t = Instant.parse("2026-11-30T02:00:00Z");
        when(scanService.inside()).thenReturn(List.of(
                new InsideVisitor("ABC123", "Tran Thi B", "A1-101", t, t.plusSeconds(3600), true, false)));
        mvc.perform(get("/security/gate/inside"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].code").value("ABC123"))
                .andExpect(jsonPath("$[0].overdue").value(true))
                .andExpect(jsonPath("$[0].quaDem").value(false));
        verify(scanService).inside();
    }
}
