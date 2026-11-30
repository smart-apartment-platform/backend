package vn.edu.srp.billing.controller;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import vn.edu.srp.billing.dto.AutoRunResponse;

import java.time.Instant;
import java.util.List;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import vn.edu.srp.billing.exception.ApiException;
import vn.edu.srp.billing.exception.ApiExceptionHandler;
import vn.edu.srp.billing.service.AutoInvoiceService;

@WebMvcTest(AutoInvoiceController.class)
@ContextConfiguration(classes = { AutoInvoiceController.class, ApiExceptionHandler.class })
class AutoInvoiceControllerTest {

    @Autowired MockMvc mockMvc;
    @MockitoBean AutoInvoiceService service;

    @Test @DisplayName("RESIDENT -> 403 ca xem lan chay va chay ngay")
    void resident_403() throws Exception {
        mockMvc.perform(get("/invoices/auto-runs").header("X-Roles", "RESIDENT")).andExpect(status().isForbidden());
        mockMvc.perform(post("/invoices/auto-runs/run-now").header("X-Roles", "RESIDENT")).andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    @Test @DisplayName("MANAGER xem danh sach lan chay")
    void list_manager() throws Exception {
        when(service.recentRuns()).thenReturn(List.of(new AutoRunResponse("2026-10", Instant.parse("2026-10-01T00:00:00Z"),
                Instant.parse("2026-10-01T00:00:05Z"), 40, 2, null, "AUTO")));
        mockMvc.perform(get("/invoices/auto-runs").header("X-Roles", "MANAGER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].period").value("2026-10"))
                .andExpect(jsonPath("$[0].createdCount").value(40))
                .andExpect(jsonPath("$[0].skippedCount").value(2))
                .andExpect(jsonPath("$[0].trigger").value("AUTO"))
                .andExpect(jsonPath("$[0].startedAt").exists());
    }

    @Test @DisplayName("run-now ky da chay -> 409")
    void runNow_409() throws Exception {
        when(service.runNow()).thenThrow(new ApiException(HttpStatus.CONFLICT, "Kỳ 2026-10 đã được tạo hóa đơn tự động"));
        mockMvc.perform(post("/invoices/auto-runs/run-now").header("X-Roles", "ADMIN"))
                .andExpect(status().isConflict());
    }

    @Test @DisplayName("run-now ADMIN -> tra ban ghi run")
    void runNow_ok() throws Exception {
        when(service.runNow()).thenReturn(new AutoRunResponse("2026-10", Instant.now(), Instant.now(), 3, 0, null, "MANUAL"));
        mockMvc.perform(post("/invoices/auto-runs/run-now").header("X-Roles", "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.trigger").value("MANUAL"));
    }
}
