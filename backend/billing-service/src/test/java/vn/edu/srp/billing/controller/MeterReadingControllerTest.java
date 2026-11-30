package vn.edu.srp.billing.controller;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import vn.edu.srp.billing.dto.ImportResult;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import vn.edu.srp.billing.exception.ApiExceptionHandler;
import vn.edu.srp.billing.service.MeterReadingService;

@WebMvcTest(MeterReadingController.class)
@ContextConfiguration(classes = { MeterReadingController.class, ApiExceptionHandler.class })
class MeterReadingControllerTest {

    @Autowired MockMvc mockMvc;
    @MockitoBean MeterReadingService service;

    private final MockMultipartFile file = new MockMultipartFile("file", "a.xlsx", "application/octet-stream", new byte[]{1});

    @Test @DisplayName("RESIDENT -> 403 ca tai mau lan nhap")
    void resident_403() throws Exception {
        mockMvc.perform(get("/meter-readings/import-template.xlsx").param("period", "2026-10").header("X-Roles", "RESIDENT"))
                .andExpect(status().isForbidden());
        mockMvc.perform(multipart("/meter-readings/import").file(file).param("period", "2026-10").header("X-Roles", "RESIDENT"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    @Test @DisplayName("MANAGER tai mau -> xlsx dinh kem")
    void template_ok() throws Exception {
        when(service.template("2026-10")).thenReturn(new byte[]{1, 2});
        mockMvc.perform(get("/meter-readings/import-template.xlsx").param("period", "2026-10").header("X-Roles", "MANAGER"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(RevenueReportController.XLSX))
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString("mau-chi-so-dien-nuoc_2026-10.xlsx")));
    }

    @Test @DisplayName("ADMIN nhap dryRun -> 200 kem ket qua")
    void import_ok() throws Exception {
        when(service.importReadings(eq("2026-10"), any(), eq(true))).thenReturn(new ImportResult(3, 0, 0, 0,
                List.of(new ImportResult.RowError(7, "Chỉ số mới", "nhỏ hơn chỉ số cũ")), true));
        mockMvc.perform(multipart("/meter-readings/import").file(file).param("period", "2026-10").param("dryRun", "true")
                        .header("X-Roles", "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.dryRun").value(true))
                .andExpect(jsonPath("$.errors[0].row").value(7))
                .andExpect(jsonPath("$.errors[0].column").value("Chỉ số mới"));
    }
}
