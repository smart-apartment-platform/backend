package vn.edu.srp.access.controller;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import vn.edu.srp.access.exception.AccessExceptionHandler;
import vn.edu.srp.access.exception.ApiExceptionHandler;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import vn.edu.srp.access.dto.BanGiaoDto;
import vn.edu.srp.access.service.BanGiaoService;

class BanGiaoControllerTest {

    BanGiaoService service = mock(BanGiaoService.class);
    MockMvc mvc;
    static final UUID USER = UUID.randomUUID();
    static final LocalDate NGAY = LocalDate.of(2026, 10, 20);

    @BeforeEach
    void dung() {
        mvc = MockMvcBuilders.standaloneSetup(new BanGiaoController(service))
                .setControllerAdvice(new ApiExceptionHandler(), new AccessExceptionHandler()).build();
    }

    @Test
    void giaoTra201VaTruyenGhiChu() throws Exception {
        UUID pc = UUID.randomUUID();
        mvc.perform(post("/security/patrol/me/assignments/{id}/handover", pc).header("X-User-Id", USER)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"ghiChu\":\"binh cot 3\"}"))
                .andExpect(status().isCreated());
        verify(service).giao(USER, pc, "binh cot 3");
    }

    @Test
    void ghiChuQuaDaiTra400() throws Exception {
        mvc.perform(post("/security/patrol/me/assignments/{id}/handover", UUID.randomUUID()).header("X-User-Id", USER)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"ghiChu\":\"" + "x".repeat(1001) + "\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void cuaToiVaNhan() throws Exception {
        when(service.cuaToi(USER)).thenReturn(new BanGiaoDto.CuaToi(List.of(), List.of()));
        mvc.perform(get("/security/patrol/me/handovers").header("X-User-Id", USER)).andExpect(status().isOk());
        UUID bg = UUID.randomUUID();
        mvc.perform(post("/security/patrol/me/handovers/{id}/receive", bg).header("X-User-Id", USER))
                .andExpect(status().isOk());
        verify(service).nhan(USER, bg);
    }

    @Test
    void baoCaoBanGiaoTheoVaiTro() throws Exception {
        mvc.perform(get("/security/patrol/reports/handovers").header("X-User-Id", USER).header("X-Roles", "MANAGER")
                        .param("from", "2026-10-20").param("to", "2026-10-20"))
                .andExpect(status().isOk());
        verify(service).danhSach(eq(NGAY), eq(NGAY), isNull());
        mvc.perform(get("/security/patrol/reports/handovers").header("X-User-Id", USER).header("X-Roles", "SECURITY")
                        .param("from", "2026-10-20").param("to", "2026-10-20"))
                .andExpect(status().isOk());
        verify(service).danhSach(NGAY, NGAY, USER);
    }
}
