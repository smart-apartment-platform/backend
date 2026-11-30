package vn.edu.srp.residence.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import vn.edu.srp.residence.service.ApartmentExcelService;
import vn.edu.srp.residence.exception.ApiException;
import vn.edu.srp.residence.exception.ApiExceptionHandler;
import vn.edu.srp.residence.ExcelTestFiles;
import vn.edu.srp.residence.dto.ImportResult;
import vn.edu.srp.residence.service.ResidentExcelService;

@WebMvcTest(ResidenceExcelController.class)
@ContextConfiguration(classes = { ResidenceExcelController.class, ApiExceptionHandler.class })
class ResidenceExcelControllerTest {

    @Autowired MockMvc mockMvc;
    @MockitoBean ApartmentExcelService apartments;
    @MockitoBean ResidentExcelService residents;

    static final String XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    @Test
    void xuatVaMau() throws Exception {
        when(apartments.export("MANAGER")).thenReturn(new byte[]{1, 2});
        mockMvc.perform(get("/apartments/export.xlsx").header("X-Roles", "MANAGER"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(XLSX))
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString("attachment")))
                .andExpect(content().bytes(new byte[]{1, 2}));

        when(residents.template("ADMIN")).thenReturn(new byte[]{3});
        mockMvc.perform(get("/residents/import-template.xlsx").header("X-Roles", "ADMIN"))
                .andExpect(status().isOk()).andExpect(content().contentType(XLSX));
        when(apartments.template("ADMIN")).thenReturn(new byte[]{3});
        mockMvc.perform(get("/apartments/import-template.xlsx").header("X-Roles", "ADMIN")).andExpect(status().isOk());
        when(residents.export("ADMIN")).thenReturn(new byte[]{3});
        mockMvc.perform(get("/residents/export.xlsx").header("X-Roles", "ADMIN")).andExpect(status().isOk());
    }

    @Test
    void cuDanBi403() throws Exception {
        when(apartments.export("RESIDENT")).thenThrow(new ApiException(HttpStatus.FORBIDDEN, "x"));
        mockMvc.perform(get("/apartments/export.xlsx").header("X-Roles", "RESIDENT"))
                .andExpect(status().isForbidden());
    }

    @Test
    void nhap() throws Exception {
        var file = ExcelTestFiles.xlsx(new Object[]{"Mã căn hộ"});
        when(residents.importFile(eq("ADMIN"), any(), eq(true)))
                .thenReturn(new ImportResult(3, 0, 0, 0, List.of(new ImportResult.RowError(7, "Số điện thoại", "sai")), true));
        mockMvc.perform(multipart("/residents/import").file(file).param("dryRun", "true").header("X-Roles", "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.skipped").value(0))
                .andExpect(jsonPath("$.dryRun").value(true))
                .andExpect(jsonPath("$.errors[0].row").value(7))
                .andExpect(jsonPath("$.errors[0].column").value("Số điện thoại"));

        when(apartments.importFile(eq("ADMIN"), any(), eq(false)))
                .thenReturn(new ImportResult(1, 1, 0, 0, List.of(), false));
        mockMvc.perform(multipart("/apartments/import").file(file).header("X-Roles", "ADMIN"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.created").value(1));
    }
}
