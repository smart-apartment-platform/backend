package vn.edu.srp.residence;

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
}
