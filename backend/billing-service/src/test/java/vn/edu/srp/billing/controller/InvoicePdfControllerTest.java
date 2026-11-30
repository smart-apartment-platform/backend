package vn.edu.srp.billing.controller;

import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import vn.edu.srp.billing.exception.ApiException;
import vn.edu.srp.billing.exception.ApiExceptionHandler;
import vn.edu.srp.billing.service.InvoicePdfService;

@WebMvcTest(InvoicePdfController.class)
@ContextConfiguration(classes = { InvoicePdfController.class, ApiExceptionHandler.class })
class InvoicePdfControllerTest {

    @Autowired MockMvc mockMvc;
    @MockitoBean InvoicePdfService service;

    byte[] pdf = "%PDF-1.4 test".getBytes();

    @Test @DisplayName("cu dan tai PDF -> application/pdf + attachment filename")
    void cuDan_taiPdf() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.cuaToi("u1", id)).thenReturn(new InvoicePdfService.PdfFile("hoa-don-A1-101-2026-09.pdf", pdf));

        mockMvc.perform(get("/invoices/toi/{id}/pdf", id).header("X-User-Id", "u1"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/pdf"))
                .andExpect(header().string("Content-Disposition",
                        "attachment; filename=\"hoa-don-A1-101-2026-09.pdf\""))
                .andExpect(content().bytes(pdf));
    }

    @Test @DisplayName("cu dan lay PDF can khac -> 404")
    void cuDan_canKhac_404() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.cuaToi("u1", id)).thenThrow(new ApiException(HttpStatus.NOT_FOUND, "khong tim thay hoa don"));

        mockMvc.perform(get("/invoices/toi/{id}/pdf", id).header("X-User-Id", "u1"))
                .andExpect(status().isNotFound());
    }

    @Test @DisplayName("quan ly tai PDF -> goi quanTri voi X-Roles")
    void quanLy_taiPdf() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.quanTri("MANAGER", id)).thenReturn(new InvoicePdfService.PdfFile("hoa-don-A1-101-2026-09.pdf", pdf));

        mockMvc.perform(get("/invoices/{id}/pdf", id).header("X-Roles", "MANAGER"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/pdf"));
        verify(service).quanTri("MANAGER", id);
    }
}
