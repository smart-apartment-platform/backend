package vn.edu.srp.residence.controller;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import vn.edu.srp.common.web.PageResponse;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import vn.edu.srp.residence.service.ApartmentService;
import vn.edu.srp.residence.exception.ApiException;
import vn.edu.srp.residence.exception.ApiExceptionHandler;

/** Kiem thu tang HTTP cua danh muc can ho: rang buoc du lieu vao, ma trang thai, dang loi. */
@WebMvcTest(ApartmentController.class)
@ContextConfiguration(classes = { ApartmentController.class, ApiExceptionHandler.class })
class ApartmentControllerTest {

    @Autowired
    MockMvc mockMvc;

    @MockitoBean
    ApartmentService apartmentService;

    private static final String VALID_BODY = """
            {"code":"A1-101","block":"A1","floor":1,"areaSqm":65.0,"bedrooms":2,
             "bathrooms":1,"status":"VACANT","monthlyFee":3500000}
            """;

    @Test
    @DisplayName("ma can ho sai dinh dang -> 400 kem thong bao rang buoc")
    void codeWrongFormat() throws Exception {
        mockMvc.perform(post("/apartments").contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY.replace("A1-101", "CANHO_1")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.code").value("ma can ho phai dang A1-101 hoac A-101"));
    }

    @Test
    @DisplayName("tang bang 0 -> 400")
    void floorIsZero() throws Exception {
        mockMvc.perform(post("/apartments").contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY.replace("\"floor\":1", "\"floor\":0")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.floor").exists());
    }

    @Test
    @DisplayName("dien tich am -> 400")
    void negativeArea() throws Exception {
        mockMvc.perform(post("/apartments").contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY.replace("65.0", "-65.0")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.areaSqm").exists());
    }

    @Test
    @DisplayName("phi am -> 400")
    void negativeFee() throws Exception {
        mockMvc.perform(post("/apartments").contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY.replace("3500000", "-1")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.monthlyFee").exists());
    }

    @Test
    @DisplayName("thieu nhieu truong -> tra ve TAT CA loi, khong phai chi loi dau tien")
    void missingManyFields() throws Exception {
        mockMvc.perform(post("/apartments").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.code").exists())
                .andExpect(jsonPath("$.errors.block").exists())
                .andExpect(jsonPath("$.errors.floor").exists())
                .andExpect(jsonPath("$.errors.status").exists());
    }

    @Test
    @DisplayName("liet ke -> dinh dang phan trang")
    void list() throws Exception {
        when(apartmentService.list(any(), any(), any(), any())).thenReturn(new PageResponse<>(List.of(), 0, 20, 0, 0));

        mockMvc.perform(get("/apartments").header("X-Roles", "MANAGER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isArray())
                .andExpect(jsonPath("$.size").value(20));
    }

    @Test
    @DisplayName("page va size chuyen dung xuong service")
    void passesParamsThrough() throws Exception {
        UUID nguoiGoi = UUID.randomUUID();
        when(apartmentService.list(any(), any(), any(), any())).thenReturn(new PageResponse<>(List.of(), 1, 50, 0, 0));

        mockMvc.perform(get("/apartments").param("page", "1").param("size", "50")
                        .header("X-Roles", "RESIDENT").header("X-User-Id", nguoiGoi.toString()))
                .andExpect(status().isOk());

        verify(apartmentService).list("RESIDENT", nguoiGoi, 1, 50);
    }

    @Test
    @DisplayName("xoa can ho dang co nguoi -> giu nguyen 409 va cau giai thich")
    void deleteApartmentWithOccupants() throws Exception {
        UUID id = UUID.randomUUID();
        doThrow(new ApiException(HttpStatus.CONFLICT,
                "can ho dang co 3 cu dan cu tru — chuyen ho di truoc khi xoa"))
                .when(apartmentService).delete(id);

        mockMvc.perform(delete("/apartments/{id}", id))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.title").value("Conflict"))
                .andExpect(jsonPath("$.detail").value("can ho dang co 3 cu dan cu tru — chuyen ho di truoc khi xoa"));
    }

    @Test
    @DisplayName("xoa thanh cong -> 204 khong body")
    void deleteSucceeds() throws Exception {
        mockMvc.perform(delete("/apartments/{id}", UUID.randomUUID()))
                .andExpect(status().isNoContent());
    }
}
