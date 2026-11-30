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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import vn.edu.srp.access.service.PatrolGuardService;
import vn.edu.srp.access.dto.TuanTraDto;

class PatrolGuardControllerTest {

    PatrolGuardService service = mock(PatrolGuardService.class);
    MockMvc mvc;
    static final UUID USER = UUID.randomUUID();

    @BeforeEach
    void dung() {
        mvc = MockMvcBuilders.standaloneSetup(new PatrolGuardController(service))
                .setControllerAdvice(new ApiExceptionHandler(), new AccessExceptionHandler()).build();
    }

    @Test
    void caHienTaiLayNguoiGoiTuHeader() throws Exception {
        when(service.hienTai(USER)).thenReturn(new TuanTraDto.CaHienTai(null, false, null, null, 0, 0, List.of(), false));
        mvc.perform(get("/security/patrol/me/current").header("X-User-Id", USER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dangTrongCa").value(false));
    }

    @Test
    void lichCuaToiDocKhoangNgay() throws Exception {
        when(service.lichCuaToi(USER, LocalDate.of(2026, 10, 19), LocalDate.of(2026, 10, 25))).thenReturn(List.of());
        mvc.perform(get("/security/patrol/me/assignments").header("X-User-Id", USER)
                        .param("from", "2026-10-19").param("to", "2026-10-25"))
                .andExpect(status().isOk());
    }

    @Test
    void danhDauTruyenDungNguoiPhanCongDiem() throws Exception {
        UUID pc = UUID.randomUUID();
        UUID cp = UUID.randomUUID();
        when(service.danhDau(eq(USER), eq(pc), eq(cp), any())).thenReturn(new TuanTraDto.DiemChecklist(
                cp, "Binh chua chay", null, 0, true, "OK", null, null, null));
        mvc.perform(put("/security/patrol/me/assignments/{id}/checkpoints/{cpId}", pc, cp).header("X-User-Id", USER)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"trangThai\":\"OK\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.trangThai").value("OK"));
        verify(service).danhDau(eq(USER), eq(pc), eq(cp), any());
    }

    @Test
    void trangThaiLaTra400() throws Exception {
        mvc.perform(put("/security/patrol/me/assignments/{id}/checkpoints/{cpId}", UUID.randomUUID(), UUID.randomUUID())
                        .header("X-User-Id", USER)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"trangThai\":\"BAY_BA\"}"))
                .andExpect(status().isBadRequest());
    }
}
