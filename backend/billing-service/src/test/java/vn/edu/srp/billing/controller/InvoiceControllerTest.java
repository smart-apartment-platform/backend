package vn.edu.srp.billing.controller;

import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import vn.edu.srp.billing.exception.ApiExceptionHandler;
import vn.edu.srp.billing.service.InvoiceService;
import vn.edu.srp.billing.dto.RevenueSummaryResponse;

@WebMvcTest(InvoiceController.class)
@ContextConfiguration(classes = { InvoiceController.class, ApiExceptionHandler.class })
class InvoiceControllerTest {

    @Autowired MockMvc mockMvc;
    @MockitoBean InvoiceService service;

    private static final String BODY = """
        {"apartmentCode":"A1-101","period":"2026-09","dueDate":"2026-09-15",
         "items":[{"name":"Phi quan ly","amount":800000,"feeTypeCode":"MANAGEMENT"}]}
        """;

    @Test @DisplayName("POST khong co ADMIN/MANAGER -> 403")
    void post_resident_403() throws Exception {
        mockMvc.perform(post("/invoices").header("X-Roles", "RESIDENT")
                .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    @Test @DisplayName("POST voi MANAGER -> goi service")
    void post_manager_ok() throws Exception {
        mockMvc.perform(post("/invoices").header("X-Roles", "MANAGER")
                .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isCreated());
        verify(service).create(any());
    }

    @Test @DisplayName("GET summary voi MANAGER -> tra bao cao thu phi")
    void summary_manager_ok() throws Exception {
        when(service.revenueSummary("MANAGER", null)).thenReturn(new vn.edu.srp.billing.dto.RevenueSummaryResponse(
                6, 2, 1, 1, 1, 1, 10_000_000, 7_000_000, 3_000_000));

        mockMvc.perform(get("/invoices/summary").header("X-Roles", "MANAGER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalInvoices").value(6))
                .andExpect(jsonPath("$.collectedAmount").value(7_000_000));
        verify(service).revenueSummary("MANAGER", null);
    }

    @Test @DisplayName("GET ?status=UNPAID,OVERDUE -> tach dau phay; summary?period chuyen xuong service")
    void filterParams() throws Exception {
        mockMvc.perform(get("/invoices").param("status", "UNPAID,OVERDUE").header("X-Roles", "MANAGER"))
                .andExpect(status().isOk());
        verify(service).list("MANAGER", java.util.List.of("UNPAID", "OVERDUE"), null, null, null, null);

        mockMvc.perform(get("/invoices/summary").param("period", "2026-10").header("X-Roles", "MANAGER"))
                .andExpect(status().isOk());
        verify(service).revenueSummary("MANAGER", "2026-10");
    }
}
