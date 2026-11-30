package vn.edu.srp.residence.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import vn.edu.srp.residence.dto.FaceEnrollResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import vn.edu.srp.residence.exception.ApiException;
import vn.edu.srp.residence.exception.FaceEnrollRejectedException;
import vn.edu.srp.residence.entity.Resident;
import vn.edu.srp.residence.repository.ResidentRepository;

@ExtendWith(MockitoExtension.class)
class FaceEnrollServiceTest {

    @Mock ResidentRepository residents;
    FaceEnrollService service;

    // FaceEnrollService khong co constructor rong (can ResidentRepository + timeoutMs de
    // dung RestClient) nen @Spy @InjectMocks tren field khong dung duoc — Mockito doi @Spy
    // phai co constructor mac dinh. Dung thay: tu tao that roi boc spy, van dung y muon la
    // "goiAiDangKy/goiAiXoa bi chan, logic con lai chay that".
    @BeforeEach
    void setUp() {
        service = spy(new FaceEnrollService(residents, 5000));
    }

    private static Resident cuDan() {
        return new Resident("Nguyen Van A", "A1", "A1-101", "0901111111",
                "a@srp.local", "999900000001", "MALE", "ACTIVE",
                LocalDate.of(2024, 1, 1), null);
    }

    private static MultipartFile anh() {
        return new MockMultipartFile("images", "a.jpg", "image/jpeg", new byte[]{1, 2, 3});
    }

    @Test
    void tai_khoan_chua_co_ho_so_cu_dan_thi_404() {
        UUID userId = UUID.randomUUID();
        when(residents.findByUserId(userId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.dem(userId))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("Chua co ho so cu dan");
    }

    @Test
    void dem_tra_ve_dung_hai_co_tren_ho_so() {
        UUID userId = UUID.randomUUID();
        Resident r = cuDan();
        r.setFaceEnrolled(4, java.time.Instant.parse("2026-09-18T03:00:00Z"));
        when(residents.findByUserId(userId)).thenReturn(Optional.of(r));

        FaceEnrollResult kq = service.dem(userId);

        assertThat(kq.enrolled()).isEqualTo(4);
        assertThat(kq.enrolledAt()).isEqualTo(java.time.Instant.parse("2026-09-18T03:00:00Z"));
    }

    // -------------------------------------------------------------------------
    // dangKy / xoa — goiAiDangKy va goiAiXoa duoc @Spy chan lai, logic con lai chay that.
    // -------------------------------------------------------------------------

    @Test
    void dang_ky_gui_dung_resident_id_lay_tu_userId_khong_phai_tu_client() {
        UUID userId = UUID.randomUUID();
        Resident r = cuDan();
        when(residents.findByUserId(userId)).thenReturn(Optional.of(r));
        doReturn(Map.of("enrolled", 3, "quality_avg", 0.9))
                .when(service).goiAiDangKy(anyString(), anyList());

        List<MultipartFile> anh = List.of(anh(), anh(), anh());
        service.dangKy(userId, anh);

        // Chot bat bien an ninh: resident_id truyen sang ai-service PHAI la r.getId()
        // (tra ve tu findByUserId), khong the la gia tri nao khac client nhet vao duoc.
        verify(service).goiAiDangKy(eq(r.getId().toString()), eq(anh));
    }

    @Test
    void dang_ky_thanh_cong_thi_cap_nhat_hai_co() {
        UUID userId = UUID.randomUUID();
        Resident r = cuDan();
        when(residents.findByUserId(userId)).thenReturn(Optional.of(r));
        doReturn(Map.of("enrolled", 4, "quality_avg", 0.95))
                .when(service).goiAiDangKy(anyString(), anyList());

        FaceEnrollResult kq = service.dangKy(userId, List.of(anh(), anh(), anh(), anh()));

        assertThat(kq.enrolled()).isEqualTo(4);
        assertThat(r.getFaceEnrolledCount()).isEqualTo(4);
        assertThat(r.getFaceEnrolledAt()).isNotNull();
        verify(residents).save(r);
    }

    @Test
    void ai_tu_choi_422_thi_nem_FaceEnrollRejectedException_kem_rejected() {
        UUID userId = UUID.randomUUID();
        Resident r = cuDan();
        when(residents.findByUserId(userId)).thenReturn(Optional.of(r));

        String than = "{\"detail\":\"Chi 0/3 anh dat yeu cau\",\"enrolled\":0,"
                + "\"rejected\":[{\"index\":0,\"reason\":\"khong thay mat nguoi trong anh\"}]}";
        HttpClientErrorException loi = HttpClientErrorException.create(
                HttpStatus.UNPROCESSABLE_ENTITY, "Unprocessable Entity",
                HttpHeaders.EMPTY, than.getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8);
        doThrow(loi).when(service).goiAiDangKy(anyString(), anyList());

        assertThatThrownBy(() -> service.dangKy(userId, List.of(anh(), anh(), anh())))
                .isInstanceOf(FaceEnrollRejectedException.class)
                .hasMessageContaining("Chi 0/3 anh dat yeu cau")
                .satisfies(e -> {
                    FaceEnrollRejectedException fe = (FaceEnrollRejectedException) e;
                    assertThat(fe.getStatus()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
                    assertThat(fe.getRejected()).hasSize(1);
                    assertThat(fe.getRejected().get(0).reason()).isEqualTo("khong thay mat nguoi trong anh");
                });

        // That bai o buoc goi ai-service: KHONG duoc ghi hai co.
        verify(residents, never()).save(any());
    }

    @Test
    void ai_loi_noi_bo_5xx_thi_tra_502_khong_forward_nguyen_xi() {
        UUID userId = UUID.randomUUID();
        Resident r = cuDan();
        when(residents.findByUserId(userId)).thenReturn(Optional.of(r));

        String than = "{\"detail\":\"internal error\"}";
        HttpServerErrorException loi = HttpServerErrorException.create(
                HttpStatus.INTERNAL_SERVER_ERROR, "Internal Server Error",
                HttpHeaders.EMPTY, than.getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8);
        doThrow(loi).when(service).goiAiDangKy(anyString(), anyList());

        assertThatThrownBy(() -> service.dangKy(userId, List.of(anh(), anh(), anh())))
                .isInstanceOf(FaceEnrollRejectedException.class)
                .satisfies(e -> {
                    FaceEnrollRejectedException fe = (FaceEnrollRejectedException) e;
                    // ai-service tu hong (5xx) KHONG duoc forward nguyen xi ve client —
                    // phai ep ve 502, khong phai 500 nhu ai-service thuc su tra.
                    assertThat(fe.getStatus()).isEqualTo(HttpStatus.BAD_GATEWAY);
                });

        verify(residents, never()).save(any());
    }

    @Test
    void ai_khong_ket_noi_duoc_thi_503() {
        UUID userId = UUID.randomUUID();
        Resident r = cuDan();
        when(residents.findByUserId(userId)).thenReturn(Optional.of(r));
        doThrow(new ResourceAccessException("Connection refused"))
                .when(service).goiAiDangKy(anyString(), anyList());

        assertThatThrownBy(() -> service.dangKy(userId, List.of(anh())))
                .isInstanceOf(ApiException.class)
                .isNotInstanceOf(FaceEnrollRejectedException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus())
                        .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
    }

    @Test
    void dang_ky_that_bai_thi_giu_nguyen_co_cu() {
        UUID userId = UUID.randomUUID();
        Resident r = cuDan();
        r.setFaceEnrolled(2, Instant.parse("2026-01-01T00:00:00Z"));
        when(residents.findByUserId(userId)).thenReturn(Optional.of(r));
        doThrow(new ResourceAccessException("timeout"))
                .when(service).goiAiDangKy(anyString(), anyList());

        assertThatThrownBy(() -> service.dangKy(userId, List.of(anh())))
                .isInstanceOf(ApiException.class);

        assertThat(r.getFaceEnrolledCount()).isEqualTo(2);
        verify(residents, never()).save(any());
    }

    @Test
    void xoa_gui_dung_resident_id_lay_tu_userId_khong_phai_tu_client() {
        UUID userId = UUID.randomUUID();
        Resident r = cuDan();
        when(residents.findByUserId(userId)).thenReturn(Optional.of(r));
        doReturn(Map.of("deleted", 1)).when(service).goiAiXoa(anyString());

        service.xoa(userId);

        // r.getId() tu random rieng trong cuDan(), khac userId o tren — dam bao hai gia
        // tri THUC SU khac nhau, neu khong test se khong phan biet duoc gi ca.
        assertThat(r.getId()).isNotEqualTo(userId);
        // Chot bat bien an ninh: resident_id truyen sang ai-service PHAI la r.getId()
        // (tra ve tu findByUserId), khong duoc la userId ma client kiem soat.
        verify(service).goiAiXoa(eq(r.getId().toString()));
    }

    @Test
    void xoa_thanh_cong_thi_reset_co_ve_0() {
        UUID userId = UUID.randomUUID();
        Resident r = cuDan();
        r.setFaceEnrolled(3, Instant.now());
        when(residents.findByUserId(userId)).thenReturn(Optional.of(r));
        doReturn(Map.of("deleted", 3)).when(service).goiAiXoa(anyString());

        int soLuong = service.xoa(userId);

        assertThat(soLuong).isEqualTo(3);
        assertThat(r.getFaceEnrolledCount()).isZero();
        assertThat(r.getFaceEnrolledAt()).isNull();
        verify(residents).save(r);
    }

    @Test
    void xoa_that_bai_thi_KHONG_reset_co() {
        UUID userId = UUID.randomUUID();
        Resident r = cuDan();
        r.setFaceEnrolled(3, Instant.now());
        when(residents.findByUserId(userId)).thenReturn(Optional.of(r));
        doThrow(new ResourceAccessException("timeout")).when(service).goiAiXoa(anyString());

        assertThatThrownBy(() -> service.xoa(userId)).isInstanceOf(ApiException.class);

        assertThat(r.getFaceEnrolledCount()).isEqualTo(3);
        verify(residents, never()).save(any());
    }

    @Test
    void ai_tra_so_luong_vo_ly_thi_502() {
        UUID userId = UUID.randomUUID();
        Resident r = cuDan();
        when(residents.findByUserId(userId)).thenReturn(Optional.of(r));
        doReturn(Map.of("enrolled", 99, "quality_avg", 0.9))
                .when(service).goiAiDangKy(anyString(), anyList());

        assertThatThrownBy(() -> service.dangKy(userId, List.of(anh())))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus())
                        .isEqualTo(HttpStatus.BAD_GATEWAY));

        assertThat(r.getFaceEnrolledCount()).isZero();
        verify(residents, never()).save(any());
    }

    @Test
    void aiReturnsTooFewAcceptedImagesDoesNotOverwritePreviousEnrollment() {
        Resident r = cuDan();
        r.setFaceEnrolled(4, Instant.parse("2026-01-01T00:00:00Z"));
        doReturn(Map.of("enrolled", 2, "quality_avg", 0.9))
                .when(service).goiAiDangKy(anyString(), anyList());
        assertThatThrownBy(() -> service.dangKy(r, List.of(anh(), anh(), anh()), UUID.randomUUID()))
                .isInstanceOf(ApiException.class);
        assertThat(r.getFaceEnrolledCount()).isEqualTo(4);
        verify(residents, never()).save(any());
    }

    @Test
    void mobileEnrollmentUsesStrictProviderCallAndKeepsAuthenticatedResidentId() {
        Resident r = cuDan();
        UUID actor = UUID.randomUUID();
        doReturn(Map.of("enrolled", 3, "quality_avg", 0.9))
                .when(service).goiAiDangKyStrict(anyString(), anyList());
        assertThat(service.dangKyStrict(r, List.of(anh(), anh(), anh()), actor).enrolled()).isEqualTo(3);
        verify(service).goiAiDangKyStrict(eq(r.getId().toString()), anyList());
        verify(service, never()).goiAiDangKy(anyString(), anyList());
        assertThat(r.getFaceEnrolledBy()).isEqualTo(actor);
    }

    // -------------------------------------------------------------------------
    // kiemTraAnh — passthrough sang POST /api/v1/ai/face/check.
    // goiAiKiemTra bi @Spy chan lai, logic con lai chay that.
    // -------------------------------------------------------------------------

    /** Than ai-service tra ve theo hop dong da chot (reason = null khi anh dat). */
    private static Map<String, Object> thanCheck() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("ok", true);
        m.put("reason", null);
        m.put("faces", 1);
        m.put("yaw", 0.564);
        m.put("angle", "GIUA");
        m.put("brightness", 0.401);
        m.put("quality", 0.724);
        return m;
    }

    @Test
    void kiem_tra_anh_tra_nguyen_than_ai_service_tra_ve() {
        UUID userId = UUID.randomUUID();
        when(residents.findByUserId(userId)).thenReturn(Optional.of(cuDan()));
        Map<String, Object> than = thanCheck();
        doReturn(than).when(service).goiAiKiemTra(any());

        MultipartFile a = anh();
        Map<String, Object> kq = service.kiemTraAnh(userId, a);

        // Passthrough that su: khong bot, khong doi ten, khong doi kieu truong nao —
        // giao dien doc thang angle/quality de huong dan cu dan chinh tu the.
        assertThat(kq).isEqualTo(than);
        assertThat(kq).containsEntry("angle", "GIUA").containsEntry("quality", 0.724);
        // reason = null la gia tri HOP LE trong hop dong, khong duoc loc mat khoa nay.
        assertThat(kq).containsKey("reason");
        verify(service).goiAiKiemTra(eq(a));
    }

    @Test
    void kiem_tra_anh_khong_co_ho_so_cu_dan_thi_404_va_khong_goi_ai() {
        UUID userId = UUID.randomUUID();
        when(residents.findByUserId(userId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.kiemTraAnh(userId, anh()))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("Chua co ho so cu dan lien ket voi tai khoan nay")
                .satisfies(e -> assertThat(((ApiException) e).getStatus())
                        .isEqualTo(HttpStatus.NOT_FOUND));

        // Bat bien an ninh: tai khoan chua co ho so cu dan KHONG mo duoc duong day anh
        // sang ai-service. Bo buoc tra ho so la mo dung duong do.
        verify(service, never()).goiAiKiemTra(any());
    }

    @Test
    void kiem_tra_anh_luon_lay_ho_so_tu_findByUserId_va_khong_ghi_gi() {
        UUID userId = UUID.randomUUID();
        Resident r = cuDan();
        when(residents.findByUserId(userId)).thenReturn(Optional.of(r));
        doReturn(thanCheck()).when(service).goiAiKiemTra(any());

        service.kiemTraAnh(userId, anh());

        // r.getId() khac userId that su — ho so PHAI den tu findByUserId(X-User-Id),
        // khong bao gio tu than request.
        assertThat(r.getId()).isNotEqualTo(userId);
        verify(residents).findByUserId(userId);
        // Chi la kiem tra truoc, khong phai dang ky: khong duoc dong vao hai co tren ho so.
        verify(residents, never()).save(any());
        assertThat(r.getFaceEnrolledCount()).isZero();
    }

    @Test
    void kiem_tra_anh_ai_loi_noi_bo_5xx_thi_ep_ve_502() {
        UUID userId = UUID.randomUUID();
        when(residents.findByUserId(userId)).thenReturn(Optional.of(cuDan()));

        String than = "{\"detail\":\"model chua nap xong\"}";
        HttpServerErrorException loi = HttpServerErrorException.create(
                HttpStatus.INTERNAL_SERVER_ERROR, "Internal Server Error",
                HttpHeaders.EMPTY, than.getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8);
        doThrow(loi).when(service).goiAiKiemTra(any());

        assertThatThrownBy(() -> service.kiemTraAnh(userId, anh()))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus())
                        // ai-service tu hong: KHONG forward nguyen xi 500 ve cho cu dan.
                        .isEqualTo(HttpStatus.BAD_GATEWAY));
    }

    @Test
    void kiem_tra_anh_ai_tu_choi_4xx_thi_chuyen_tiep_nguyen_trang() {
        UUID userId = UUID.randomUUID();
        when(residents.findByUserId(userId)).thenReturn(Optional.of(cuDan()));

        String than = "{\"detail\":\"file gui len khong phai anh\"}";
        HttpClientErrorException loi = HttpClientErrorException.create(
                HttpStatus.UNPROCESSABLE_ENTITY, "Unprocessable Entity",
                HttpHeaders.EMPTY, than.getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8);
        doThrow(loi).when(service).goiAiKiemTra(any());

        // HttpStatusCodeException la lop con cua RestClientException: neu bat sai thu tu
        // thi 422 bi nuot thanh 503. Test nay chot dung thu tu do.
        assertThatThrownBy(() -> service.kiemTraAnh(userId, anh()))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("file gui len khong phai anh")
                .satisfies(e -> assertThat(((ApiException) e).getStatus())
                        .isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY));
    }

    @Test
    void kiem_tra_anh_ai_khong_ket_noi_duoc_thi_503() {
        UUID userId = UUID.randomUUID();
        when(residents.findByUserId(userId)).thenReturn(Optional.of(cuDan()));
        doThrow(new ResourceAccessException("Connection refused"))
                .when(service).goiAiKiemTra(any());

        assertThatThrownBy(() -> service.kiemTraAnh(userId, anh()))
                .isInstanceOf(ApiException.class)
                .isNotInstanceOf(FaceEnrollRejectedException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus())
                        .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
    }
}
