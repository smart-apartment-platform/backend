package vn.edu.srp.access.controller;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import vn.edu.srp.access.exception.AccessApiException;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import vn.edu.srp.access.service.PatrolAdminService;
import vn.edu.srp.access.dto.PatrolDto;

/** standaloneSetup nhu AlertControllerTest. Khong assert truong LocalTime: Jackson mac dinh cua standalone ghi dang mang. */
class PatrolAdminControllerTest {

    PatrolAdminService service = mock(PatrolAdminService.class);
    MockMvc mvc;

    @BeforeEach
    void dung() {
        mvc = MockMvcBuilders.standaloneSetup(new PatrolAdminController(service))
                .setControllerAdvice(new ApiExceptionHandler(), new AccessExceptionHandler()).build();
    }

    @Test
    void taoKhuVucTra201() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.taoKhuVuc(any())).thenReturn(new PatrolDto.KhuVucResponse(id, "Sanh A", null, true, 0));
        mvc.perform(post("/security/patrol/admin/zones").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ten\":\"Sanh A\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.ten").value("Sanh A"));
    }

    @Test
    void tenRongTra400() throws Exception {
        mvc.perform(post("/security/patrol/admin/zones").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ten\":\"  \"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void taoCaNhanGioDangChuoi() throws Exception {
        when(service.taoCa(any())).thenReturn(new PatrolDto.CaTrucResponse(UUID.randomUUID(), "Dem",
                java.time.LocalTime.of(22, 0), java.time.LocalTime.of(6, 0), true, true));
        mvc.perform(post("/security/patrol/admin/shifts").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ten\":\"Dem\",\"gioBatDau\":\"22:00\",\"gioKetThuc\":\"06:00\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.quaDem").value(true));
    }

    @Test
    void lichPhanCongDocThamSoNgay() throws Exception {
        LocalDate from = LocalDate.of(2026, 10, 19);
        LocalDate to = LocalDate.of(2026, 10, 25);
        when(service.lichPhanCong(eq(from), eq(to))).thenReturn(List.of());
        mvc.perform(get("/security/patrol/admin/assignments").param("from", "2026-10-19").param("to", "2026-10-25"))
                .andExpect(status().isOk());
        verify(service).lichPhanCong(from, to);
    }

    @Test
    void xoaPhanCongTra204() throws Exception {
        UUID id = UUID.randomUUID();
        mvc.perform(delete("/security/patrol/admin/assignments/{id}", id))
                .andExpect(status().isNoContent());
        verify(service).xoaPhanCong(id);
    }

    @Test
    void loiNghiepVuTraDungMa() throws Exception {
        when(service.phanCong(any())).thenThrow(new AccessApiException(HttpStatus.CONFLICT, "bao ve da duoc phan cong ca nay o khu vuc nay"));
        mvc.perform(post("/security/patrol/admin/assignments").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"ngay":"2026-10-20","caTrucId":"%s","khuVucId":"%s","baoVeId":"%s","baoVeTen":"A"}
                                """.formatted(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("bao ve da duoc phan cong ca nay o khu vuc nay"));
    }
}
