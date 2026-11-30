package vn.edu.srp.access.controller;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import vn.edu.srp.access.dto.AccessDto;
import vn.edu.srp.access.exception.AccessApiException;
import vn.edu.srp.access.exception.AccessExceptionHandler;
import vn.edu.srp.access.exception.ApiExceptionHandler;
import vn.edu.srp.access.service.DoorService;

/** standaloneSetup thay cho @WebMvcTest — xem AlertControllerTest. */
class DoorControllerTest {

    DoorService service = mock(DoorService.class);
    MockMvc mvc;

    private static final UUID ID = UUID.randomUUID();
    private static final UUID USER = UUID.randomUUID();

    @BeforeEach
    void dung() {
        mvc = MockMvcBuilders.standaloneSetup(new DoorController(service))
                .setControllerAdvice(new ApiExceptionHandler(), new AccessExceptionHandler()).build();
    }

    private static AccessDto.DoorResponse mau(String trangThai) {
        return new AccessDto.DoorResponse(ID, "esp32-cua-1", "Cua sanh", trangThai, true, true, false,
                "1.0.0", "192.168.1.20", null, List.of("Cam sanh"));
    }

    @Test
    void danhSachTraVeCacCua() throws Exception {
        when(service.danhSach()).thenReturn(List.of(mau("HOAT_DONG")));
        mvc.perform(get("/security/doors"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].deviceId").value("esp32-cua-1"))
                .andExpect(jsonPath("$[0].trangThai").value("HOAT_DONG"))
                .andExpect(jsonPath("$[0].cameras[0]").value("Cam sanh"));
    }

    @Test
    void capNhatTruyenIdVaBody() throws Exception {
        AccessDto.DoorUpdateRequest req = new AccessDto.DoorUpdateRequest("Cua sanh", "HOAT_DONG");
        when(service.capNhat(ID, req)).thenReturn(mau("HOAT_DONG"));
        mvc.perform(patch("/security/doors/{id}", ID).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ten\":\"Cua sanh\",\"trangThai\":\"HOAT_DONG\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ten").value("Cua sanh"));
        verify(service).capNhat(ID, req);
    }

    @Test
    void capNhatThieuTrangThaiTra400() throws Exception {
        mvc.perform(patch("/security/doors/{id}", ID).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ten\":\"Cua sanh\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.trangThai").exists());
        verify(service, never()).capNhat(any(), any());
    }

    @Test
    void capNhatKhongThayCuaTra404() throws Exception {
        when(service.capNhat(eq(ID), any()))
                .thenThrow(new AccessApiException(HttpStatus.NOT_FOUND, "không tìm thấy cửa"));
        mvc.perform(patch("/security/doors/{id}", ID).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"trangThai\":\"VO_HIEU\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.detail").value("không tìm thấy cửa"));
    }

    @Test
    void capNhatIdKhongPhaiUuidTra400() throws Exception {
        mvc.perform(patch("/security/doors/{id}", "khong-phai-uuid").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"trangThai\":\"VO_HIEU\"}"))
                .andExpect(status().isBadRequest());
        verify(service, never()).capNhat(any(), any());
    }

    @Test
    void moTruyenLyDoVaNguoiBam() throws Exception {
        when(service.moTay(ID, "khach quen the", USER)).thenReturn(mau("HOAT_DONG"));
        mvc.perform(post("/security/doors/{id}/open", ID).header("X-User-Id", USER)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"lyDo\":\"khach quen the\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(ID.toString()));
        verify(service).moTay(ID, "khach quen the", USER);
    }

    @Test
    void moKhongBodyThiLyDoNull() throws Exception {
        when(service.moTay(ID, null, USER)).thenReturn(mau("CHO_DUYET"));
        mvc.perform(post("/security/doors/{id}/open", ID).header("X-User-Id", USER))
                .andExpect(status().isOk());
        verify(service).moTay(ID, null, USER);
    }

    @Test
    void moThieuHeaderNguoiDungTra400() throws Exception {
        mvc.perform(post("/security/doors/{id}/open", ID))
                .andExpect(status().isBadRequest());
        verify(service, never()).moTay(any(), any(), any());
    }

    @Test
    void moHeaderNguoiDungKhongPhaiUuidTra400() throws Exception {
        mvc.perform(post("/security/doors/{id}/open", ID).header("X-User-Id", "abc"))
                .andExpect(status().isBadRequest());
        verify(service, never()).moTay(any(), any(), any());
    }

    @Test
    void moLyDoQuaDaiTra400() throws Exception {
        mvc.perform(post("/security/doors/{id}/open", ID).header("X-User-Id", USER)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"lyDo\":\"" + "a".repeat(201) + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.lyDo").exists());
        verify(service, never()).moTay(any(), any(), any());
    }

    @Test
    void moCuaVoHieuTra409() throws Exception {
        when(service.moTay(ID, null, USER))
                .thenThrow(new AccessApiException(HttpStatus.CONFLICT, "cửa đã bị vô hiệu"));
        mvc.perform(post("/security/doors/{id}/open", ID).header("X-User-Id", USER))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.detail").value("cửa đã bị vô hiệu"));
    }
}
