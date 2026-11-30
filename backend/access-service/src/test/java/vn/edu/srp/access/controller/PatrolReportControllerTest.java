package vn.edu.srp.access.controller;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import vn.edu.srp.access.exception.AccessExceptionHandler;
import vn.edu.srp.access.exception.ApiExceptionHandler;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import vn.edu.srp.access.service.PatrolExcelExporter;
import vn.edu.srp.access.service.PatrolReportService;
import vn.edu.srp.access.dto.TuanTraDto;

class PatrolReportControllerTest {

    PatrolReportService service = mock(PatrolReportService.class);
    PatrolExcelExporter exporter = mock(PatrolExcelExporter.class);
    MockMvc mvc;
    static final UUID USER = UUID.randomUUID();
    static final LocalDate NGAY = LocalDate.of(2026, 10, 20);

    @BeforeEach
    void dung() {
        mvc = MockMvcBuilders.standaloneSetup(new PatrolReportController(service, exporter))
                .setControllerAdvice(new ApiExceptionHandler(), new AccessExceptionHandler()).build();
        when(service.baoCao(any(), any(), any(), any(), any()))
                .thenReturn(new TuanTraDto.BaoCao(NGAY, NGAY, List.of(), List.of()));
    }

    @Test
    void quanLyXemMoiCa() throws Exception {
        mvc.perform(get("/security/patrol/reports").header("X-User-Id", USER).header("X-Roles", "MANAGER")
                        .param("from", "2026-10-20").param("to", "2026-10-20"))
                .andExpect(status().isOk());
        verify(service).baoCao(NGAY, NGAY, null, null, null);
    }

    @Test
    void baoVeChiXemCuaMinh() throws Exception {
        mvc.perform(get("/security/patrol/reports").header("X-User-Id", USER).header("X-Roles", "SECURITY")
                        .param("from", "2026-10-20").param("to", "2026-10-20"))
                .andExpect(status().isOk());
        verify(service).baoCao(NGAY, NGAY, null, null, USER);
    }

    @Test
    void xuatExcelTraFileDinhKem() throws Exception {
        when(exporter.xuat(any())).thenReturn(new byte[]{1, 2, 3});
        mvc.perform(get("/security/patrol/reports/export.xlsx").header("X-User-Id", USER).header("X-Roles", "ADMIN")
                        .param("from", "2026-10-20").param("to", "2026-10-20"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type",
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .andExpect(header().string("Content-Disposition",
                        "attachment; filename=\"bao-cao-tuan-tra_2026-10-20_2026-10-20.xlsx\""));
        verify(service).baoCao(any(), any(), isNull(), isNull(), isNull());
    }
}
