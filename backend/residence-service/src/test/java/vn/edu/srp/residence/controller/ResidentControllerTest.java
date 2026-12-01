package vn.edu.srp.residence.controller;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import vn.edu.srp.common.web.PageResponse;
import vn.edu.srp.residence.dto.FaceEnrollResult;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import vn.edu.srp.residence.exception.ApiException;
import vn.edu.srp.residence.exception.ApiExceptionHandler;
import vn.edu.srp.residence.exception.FaceEnrollRejectedException;
import vn.edu.srp.residence.service.FaceEnrollService;
import vn.edu.srp.residence.ResidenceServiceApplication;
import vn.edu.srp.residence.service.ResidentService;

/**
 * Kiem thu tang HTTP cua danh ba cu dan.
 *
 * <p>Bo test nay lap day mot lo hong da biet: ApiExceptionHandler cua residence-service
 * truoc day CHUA TUNG chay trong test nao. Cu the, {@code spring.mvc.problemdetails} chi la
 * mot dong YAML — xoa no di thi dinh dang loi hong ma toan bo test van xanh. Cac test o day
 * kiem chung ca dang loi RFC 7807 lan cac loi Spring tu sinh.
 */
@WebMvcTest(ResidentController.class)
// Chi dinh context tuong minh. Neu de mac dinh, slice test se nap lop
// ResidenceServiceApplication — lop do co @EnableJpaRepositories/@EntityScan de nhan cac
// bean Outbox tu common-lib, nen Spring se doi tao repository JPA trong khi slice web
// khong he co DataSource, va context hong ngay tu dau.
@ContextConfiguration(classes = { ResidentController.class, ApiExceptionHandler.class })
public class ResidentControllerTest {

    @Autowired
    MockMvc mockMvc;

    @MockitoBean
    ResidentService residentService;

    @MockitoBean
    FaceEnrollService faceEnrollService;

    @MockitoBean
    vn.edu.srp.residence.service.ResidentAccountService residentAccountService;

    private static final String VALID_BODY = """
            {"fullName":"Nguyen Van A","block":"A1","apartmentCode":"A1-101",
             "phone":"0901111111","idCard":"001234567890","gender":"MALE",
             "status":"ACTIVE","joinDate":"2024-01-01"}
            """;

    @Test
    @DisplayName("CCCD 8 chu so -> 400 kem thong bao tieng Viet cua rang buoc")
    void idCardWrongFormat() throws Exception {
        mockMvc.perform(post("/residents").contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY.replace("001234567890", "12345678")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("du lieu gui len khong hop le"))
                .andExpect(jsonPath("$.errors.idCard").value("CCCD phai co 12 chu so (hoac CMND 9 chu so)"));
    }

    @Test
    @DisplayName("so dien thoai khong bat dau bang 0 -> 400")
    void phoneWrongFormat() throws Exception {
        mockMvc.perform(post("/residents").contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY.replace("0901111111", "9901111111")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.phone").exists());
    }

    @Test
    @DisplayName("PATCH ho ten toan khoang trang -> 400, khong ghi chuoi rong vao cot NOT NULL")
    void nameAllBlank() throws Exception {
        mockMvc.perform(patch("/residents/{id}", UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"   \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.fullName").value("khong duoc de trong"));
    }

    @Test
    @DisplayName("thieu header X-Roles -> 400, khong am tham coi nguoi goi la vo danh")
    void missingRolesHeader() throws Exception {
        mockMvc.perform(get("/residents"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("liet ke -> tra dinh dang phan trang, khong phai mang tran")
    void listPaged() throws Exception {
        when(residentService.list(eq("ADMIN"), any(), any()))
                .thenReturn(new PageResponse<>(List.of(), 0, 20, 0, 0));

        mockMvc.perform(get("/residents").header("X-Roles", "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isArray())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.total").value(0));
    }

    @Test
    @DisplayName("truyen page va size -> chuyen dung xuong service")
    void passesPagingParamsThrough() throws Exception {
        when(residentService.list(any(), any(), any())).thenReturn(new PageResponse<>(List.of(), 2, 5, 0, 0));

        mockMvc.perform(get("/residents").header("X-Roles", "ADMIN").param("page", "2").param("size", "5"))
                .andExpect(status().isOk());

        verify(residentService).list("ADMIN", 2, 5);
    }

    @Test
    @DisplayName("cu dan doi xem danh ba -> giu nguyen 403 va cau giai thich cua service")
    void residentBlocked() throws Exception {
        when(residentService.list(any(), any(), any()))
                .thenThrow(new ApiException(HttpStatus.FORBIDDEN, "khong du quyen xem danh ba cu dan"));

        mockMvc.perform(get("/residents").header("X-Roles", "RESIDENT"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("khong du quyen xem danh ba cu dan"))
                .andExpect(jsonPath("$.title").value("Forbidden"));
    }

    @Test
    @DisplayName("xoa khong tim thay -> 404 dung dang RFC 7807")
    void deleteNotFound() throws Exception {
        UUID id = UUID.randomUUID();
        doThrow(new ApiException(HttpStatus.NOT_FOUND, "khong tim thay cu dan"))
                .when(residentService).delete(id);

        mockMvc.perform(delete("/residents/{id}", id))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.type").value("https://smart-apartment-platform/errors/not-found"))
                .andExpect(jsonPath("$.detail").value("khong tim thay cu dan"));
    }

    @Test
    @DisplayName("id khong phai UUID -> van tra RFC 7807, khong phai body mac dinh cua Boot")
    void idWrongFormat() throws Exception {
        // Day chinh la thu ma spring.mvc.problemdetails bat: loi do Spring tu sinh.
        mockMvc.perform(delete("/residents/{id}", "khong-phai-uuid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").exists())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    @DisplayName("body JSON hong -> 400 dang RFC 7807")
    void malformedBody() throws Exception {
        mockMvc.perform(post("/residents").contentType(MediaType.APPLICATION_JSON).content("{khong-phai-json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    // -------------------------------------------------------------------------
    // /me/faces — dang ky / xem / xoa khuon mat
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("POST /residents/me/faces voi nhieu anh -> goi service dung userId va danh sach anh")
    void enrollFaces() throws Exception {
        UUID userId = UUID.randomUUID();
        MockMultipartFile anh1 = new MockMultipartFile("images", "a.jpg", "image/jpeg", new byte[]{1});
        MockMultipartFile anh2 = new MockMultipartFile("images", "b.jpg", "image/jpeg", new byte[]{2});
        when(faceEnrollService.dangKy(eq(userId), any()))
                .thenReturn(new FaceEnrollResult(2, List.of(), 0.9, null));

        mockMvc.perform(multipart("/residents/me/faces")
                        .file(anh1).file(anh2)
                        .header("X-User-Id", userId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enrolled").value(2));

        verify(faceEnrollService).dangKy(eq(userId), any());
    }

    @Test
    @DisplayName("GET /residents/me/faces -> tra dung JSON tu service")
    void countFaces() throws Exception {
        UUID userId = UUID.randomUUID();
        when(faceEnrollService.dem(userId)).thenReturn(new FaceEnrollResult(3, List.of(), 0.0, null));

        mockMvc.perform(get("/residents/me/faces").header("X-User-Id", userId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enrolled").value(3));
    }

    @Test
    @DisplayName("DELETE /residents/me/faces -> {\"deleted\":n}")
    void deleteFaces() throws Exception {
        UUID userId = UUID.randomUUID();
        when(faceEnrollService.xoa(userId)).thenReturn(1);

        mockMvc.perform(delete("/residents/me/faces").header("X-User-Id", userId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deleted").value(1));
    }

    @Test
    @DisplayName("POST /residents/me/faces bi ai-service tu choi -> 422 dang RFC 7807 kem rejected")
    void enrollFacesRejected() throws Exception {
        UUID userId = UUID.randomUUID();
        MockMultipartFile anh1 = new MockMultipartFile("images", "a.jpg", "image/jpeg", new byte[]{1});
        MockMultipartFile anh2 = new MockMultipartFile("images", "b.jpg", "image/jpeg", new byte[]{2});
        List<FaceEnrollResult.Rejected> rejected = List.of(
                new FaceEnrollResult.Rejected(0, "khong thay mat nguoi trong anh"),
                new FaceEnrollResult.Rejected(1, "anh mo, khong ro net"));
        doThrow(new FaceEnrollRejectedException(HttpStatus.UNPROCESSABLE_ENTITY,
                "Chi 0/2 anh dat yeu cau", rejected))
                .when(faceEnrollService).dangKy(eq(userId), any());

        mockMvc.perform(multipart("/residents/me/faces")
                        .file(anh1).file(anh2)
                        .header("X-User-Id", userId.toString()))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value("Chi 0/2 anh dat yeu cau"))
                .andExpect(jsonPath("$.rejected[0].reason").value("khong thay mat nguoi trong anh"))
                .andExpect(jsonPath("$.rejected[1].reason").value("anh mo, khong ro net"));
    }

    @Test
    @DisplayName("POST /residents/me/faces thieu header X-User-Id -> 400, khong duoc lang le thanh 500")
    void enrollFacesMissingUserIdHeader() throws Exception {
        MockMultipartFile anh1 = new MockMultipartFile("images", "a.jpg", "image/jpeg", new byte[]{1});

        mockMvc.perform(multipart("/residents/me/faces").file(anh1))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("POST /residents/me/faces/check -> tra nguyen JSON cua ai-service")
    void checkFace() throws Exception {
        UUID userId = UUID.randomUUID();
        MockMultipartFile anh = new MockMultipartFile("image", "a.jpg", "image/jpeg", new byte[]{1});
        Map<String, Object> than = new LinkedHashMap<>();
        than.put("ok", true);
        than.put("reason", null);
        than.put("faces", 1);
        than.put("yaw", 0.564);
        than.put("angle", "GIUA");
        than.put("brightness", 0.401);
        than.put("quality", 0.724);
        when(faceEnrollService.kiemTraAnh(eq(userId), any())).thenReturn(than);

        mockMvc.perform(multipart("/residents/me/faces/check")
                        .file(anh)
                        .header("X-User-Id", userId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ok").value(true))
                // ai-service tra reason=null khi anh dat, va null ca yaw/angle/brightness/
                // quality khi khong do duoc. Jackson KHONG duoc loc cac khoa null nay di:
                // giao dien doc thang `reason` de hien huong dan chup lai.
                .andExpect(jsonPath("$.reason", nullValue()))
                .andExpect(jsonPath("$.faces").value(1))
                .andExpect(jsonPath("$.angle").value("GIUA"))
                .andExpect(jsonPath("$.brightness").value(0.401))
                .andExpect(jsonPath("$.quality").value(0.724));

        verify(faceEnrollService).kiemTraAnh(eq(userId), any());
    }

    @Test
    @DisplayName("POST /residents/me/faces/check khi chua co ho so cu dan -> 404 dang RFC 7807")
    void checkFaceNoResident() throws Exception {
        UUID userId = UUID.randomUUID();
        MockMultipartFile anh = new MockMultipartFile("image", "a.jpg", "image/jpeg", new byte[]{1});
        doThrow(new ApiException(HttpStatus.NOT_FOUND, "Chua co ho so cu dan lien ket voi tai khoan nay"))
                .when(faceEnrollService).kiemTraAnh(eq(userId), any());

        mockMvc.perform(multipart("/residents/me/faces/check")
                        .file(anh)
                        .header("X-User-Id", userId.toString()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Chua co ho so cu dan lien ket voi tai khoan nay"));
    }

    @Test
    @DisplayName("POST /residents/me/faces/check kem resident_id gia mao -> bo qua, van dung X-User-Id")
    void checkFaceBoQuaResidentIdTuClient() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID nanNhan = UUID.randomUUID();
        MockMultipartFile anh = new MockMultipartFile("image", "a.jpg", "image/jpeg", new byte[]{1});
        when(faceEnrollService.kiemTraAnh(eq(userId), any())).thenReturn(Map.of("ok", true));

        mockMvc.perform(multipart("/residents/me/faces/check")
                        .file(anh)
                        .param("resident_id", nanNhan.toString())
                        .header("X-User-Id", userId.toString()))
                .andExpect(status().isOk());

        // BAT BIEN AN NINH: resident_id do client nhet vao request PHAI bi bo qua hoan toan.
        // Neu ai do them tham so nay vao controller va uu tien no, test nay do ngay.
        verify(faceEnrollService).kiemTraAnh(eq(userId), any());
    }

    @Test
    @DisplayName("POST /residents/me/faces/check thieu header X-User-Id -> 400")
    void checkFaceMissingUserIdHeader() throws Exception {
        MockMultipartFile anh = new MockMultipartFile("image", "a.jpg", "image/jpeg", new byte[]{1});

        mockMvc.perform(multipart("/residents/me/faces/check").file(anh))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("POST /residents/{id}/account -> 201; 409 tu service tra nguyen detail")
    void taoTaiKhoan() throws Exception {
        UUID id = UUID.randomUUID();
        org.mockito.Mockito.when(residentAccountService.taoTaiKhoan(org.mockito.ArgumentMatchers.eq(id), org.mockito.ArgumentMatchers.any()))
                .thenThrow(new ApiException(HttpStatus.CONFLICT, "username da ton tai"));

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/residents/" + id + "/account")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"khoa.nguyen\",\"password\":\"MatKhau123\"}"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isConflict())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.detail").value("username da ton tai"));

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/residents/" + id + "/account")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"MatKhau123\"}"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isBadRequest())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.errors.username").exists());
    }
}
