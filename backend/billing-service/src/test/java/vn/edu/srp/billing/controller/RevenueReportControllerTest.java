package vn.edu.srp.billing.controller;

import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import vn.edu.srp.billing.exception.ApiException;
import vn.edu.srp.billing.exception.ApiExceptionHandler;
import vn.edu.srp.billing.service.RevenueExcelExporter;
import vn.edu.srp.billing.service.RevenueReportService;

@WebMvcTest(RevenueReportController.class)
@ContextConfiguration(classes = { RevenueReportController.class, ApiExceptionHandler.class })
class RevenueReportControllerTest {

    @Autowired MockMvc mockMvc;
    @MockitoBean RevenueReportService service;
    @MockitoBean RevenueExcelExporter exporter;

    @Test @DisplayName("MANAGER tai bao cao -> xlsx, ten file theo khoang ky")
    void taiBaoCao() throws Exception {
        var bc = new RevenueReportService.BaoCao("2026-01", "2026-10", List.of(), List.of(), List.of());
        when(service.baoCao("MANAGER", "2026-01", "2026-10")).thenReturn(bc);
        when(exporter.xuat(bc)).thenReturn(new byte[]{1, 2, 3});

        mockMvc.perform(get("/reports/revenue.xlsx").param("from", "2026-01").param("to", "2026-10")
                        .header("X-Roles", "MANAGER"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .andExpect(header().string("Content-Disposition",
                        "attachment; filename=\"bao-cao-thu-phi_2026-01_2026-10.xlsx\""))
                .andExpect(content().bytes(new byte[]{1, 2, 3}));
    }

    @Test @DisplayName("khong truyen tham so -> ten file theo khoang mac dinh service tra ve")
    void macDinh() throws Exception {
        var bc = new RevenueReportService.BaoCao("2025-11", "2026-10", List.of(), List.of(), List.of());
        when(service.baoCao("ADMIN", null, null)).thenReturn(bc);
        when(exporter.xuat(bc)).thenReturn(new byte[0]);

        mockMvc.perform(get("/reports/revenue.xlsx").header("X-Roles", "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition",
                        "attachment; filename=\"bao-cao-thu-phi_2025-11_2026-10.xlsx\""));
    }

    @Test @DisplayName("RESIDENT -> 403 dang ProblemDetail")
    void resident403() throws Exception {
        when(service.baoCao("RESIDENT", null, null))
                .thenThrow(new ApiException(HttpStatus.FORBIDDEN, "khong du quyen xem bao cao thu phi"));
        mockMvc.perform(get("/reports/revenue.xlsx").header("X-Roles", "RESIDENT"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("khong du quyen xem bao cao thu phi"));
        verifyNoInteractions(exporter);
    }
}
