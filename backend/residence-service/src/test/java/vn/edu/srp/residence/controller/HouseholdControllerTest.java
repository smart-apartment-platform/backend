package vn.edu.srp.residence.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import vn.edu.srp.common.web.PageResponse;
import vn.edu.srp.residence.dto.CreateHouseholdRequest;
import vn.edu.srp.residence.dto.HouseholdMemberDto;
import vn.edu.srp.residence.dto.HouseholdResponse;
import vn.edu.srp.residence.dto.UpdateHouseholdRequest;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import vn.edu.srp.residence.exception.ApiException;
import vn.edu.srp.residence.exception.ApiExceptionHandler;
import vn.edu.srp.residence.service.HouseholdService;

@WebMvcTest(HouseholdController.class)
@ContextConfiguration(classes = { HouseholdController.class, ApiExceptionHandler.class })
class HouseholdControllerTest {

    @Autowired MockMvc mockMvc;
    @MockitoBean HouseholdService service;

    private static final String CREATE_BODY = "{\"apartment\":\"A1-101\",\"moveInDate\":\"2026-01-15\",\"status\":\"APPROVED\","
            + "\"members\":[{\"name\":\"Nguyen Van A\",\"isHead\":true}]}";

    private HouseholdResponse dto(UUID id) {
        return new HouseholdResponse(id, "A1-101", "Nguyen Van A", LocalDate.parse("2026-01-15"), "APPROVED",
                List.of(new HouseholdMemberDto("m1", "Nguyen Van A", true, null, null, null, null)));
    }

    // --- GET /households ---

    @Test
    void danhSachTruyenVaiTroVaPhanTrang() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.list("MANAGER", 1, 5)).thenReturn(new PageResponse<>(List.of(dto(id)), 1, 5, 6, 2));

        mockMvc.perform(get("/households").header("X-Roles", "MANAGER").param("page", "1").param("size", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value(id.toString()))
                .andExpect(jsonPath("$.items[0].apartment").value("A1-101"))
                .andExpect(jsonPath("$.items[0].headName").value("Nguyen Van A"))
                .andExpect(jsonPath("$.items[0].moveInDate").value("2026-01-15"))
                .andExpect(jsonPath("$.items[0].members[0].isHead").value(true))
                .andExpect(jsonPath("$.total").value(6))
                .andExpect(jsonPath("$.pages").value(2));
        verify(service).list("MANAGER", 1, 5);
    }

    @Test
    void danhSachKhongCoPhanTrangTruyenNull() throws Exception {
        when(service.list("ADMIN", null, null)).thenReturn(new PageResponse<>(List.of(), 0, 20, 0, 0));

        mockMvc.perform(get("/households").header("X-Roles", "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty());
        verify(service).list("ADMIN", null, null);
    }

    @Test
    void danhSachVaiTroKhongDuQuyenBi403() throws Exception {
        when(service.list(eq("RESIDENT"), any(), any()))
                .thenThrow(new ApiException(HttpStatus.FORBIDDEN, "khong du quyen xem danh ba ho gia dinh"));

        mockMvc.perform(get("/households").header("X-Roles", "RESIDENT"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.detail").value("khong du quyen xem danh ba ho gia dinh"));
    }

    @Test
    void danhSachThieuHeaderVaiTroBi400() throws Exception {
        mockMvc.perform(get("/households"))
                .andExpect(status().isBadRequest());
        verify(service, never()).list(anyString(), any(), any());
    }

    // --- POST /households ---

    @Test
    void taoHoTra201VaTruyenBody() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.create(any())).thenReturn(dto(id));

        mockMvc.perform(post("/households").contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(id.toString()))
                .andExpect(jsonPath("$.status").value("APPROVED"));
        verify(service).create(new CreateHouseholdRequest("A1-101", LocalDate.parse("2026-01-15"), "APPROVED",
                List.of(new HouseholdMemberDto(null, "Nguyen Van A", true, null, null, null, null))));
    }

    @Test
    void taoHoThieuTruongBatBuocBi400() throws Exception {
        mockMvc.perform(post("/households").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"apartment\":\"\",\"members\":[]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.apartment").exists())
                .andExpect(jsonPath("$.errors.moveInDate").exists())
                .andExpect(jsonPath("$.errors.status").exists());
        verify(service, never()).create(any());
    }

    @Test
    void taoHoCanHoDangCoNguoiOBi400() throws Exception {
        when(service.create(any())).thenThrow(new ApiException(HttpStatus.BAD_REQUEST,
                "can ho A1-101 dang co ho gia dinh sinh song, vui long chuyen ho cu truoc khi them ho moi"));

        mockMvc.perform(post("/households").contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.detail").value(
                        "can ho A1-101 dang co ho gia dinh sinh song, vui long chuyen ho cu truoc khi them ho moi"));
    }

    @Test
    void taoHoViPhamRangBuocDbBi409() throws Exception {
        when(service.create(any())).thenThrow(new DataIntegrityViolationException("uk"));

        mockMvc.perform(post("/households").contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.detail").value("du lieu da ton tai hoac vi pham rang buoc"));
    }

    // --- PATCH /households/{id} ---

    @Test
    void capNhatHoTruyenIdVaBody() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.update(eq(id), any())).thenReturn(dto(id));

        mockMvc.perform(patch("/households/" + id).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"APPROVED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id.toString()));
        verify(service).update(id, new UpdateHouseholdRequest(null, null, "APPROVED", null));
    }

    @Test
    void capNhatHoKhongTonTaiBi404() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.update(eq(id), any())).thenThrow(new ApiException(HttpStatus.NOT_FOUND, "khong tim thay ho gia dinh"));

        mockMvc.perform(patch("/households/" + id).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.detail").value("khong tim thay ho gia dinh"));
    }

    @Test
    void capNhatHoIdKhongPhaiUuidBi400() throws Exception {
        mockMvc.perform(patch("/households/abc").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        verify(service, never()).update(any(), any());
    }

    // --- DELETE /households/{id} ---

    @Test
    void xoaHoTra204() throws Exception {
        UUID id = UUID.randomUUID();

        mockMvc.perform(delete("/households/" + id))
                .andExpect(status().isNoContent());
        verify(service).delete(id);
    }

    @Test
    void xoaHoKhongTonTaiBi404() throws Exception {
        UUID id = UUID.randomUUID();
        doThrow(new ApiException(HttpStatus.NOT_FOUND, "khong tim thay ho gia dinh")).when(service).delete(id);

        mockMvc.perform(delete("/households/" + id))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("khong tim thay ho gia dinh"));
    }
}
