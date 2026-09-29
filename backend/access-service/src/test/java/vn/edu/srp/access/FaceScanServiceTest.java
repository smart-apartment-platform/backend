package vn.edu.srp.access;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FaceScanServiceTest {

    @Mock AccessEventRepository events;
    // FaceScanService khong con constructor mot tham so (can them timeoutMs de dung
    // RestClient co timeout cho residence-service) nen @Spy @InjectMocks tren field
    // khong dung duoc — cung ly do va cung cach xu ly nhu FaceEnrollServiceTest.
    FaceScanService service;

    private static final String MA_CU_DAN = "a1b2c3d4-0000-0000-0000-000000000001";
    private static final byte[] ANH = "khong-phai-anh-that".getBytes();

    @BeforeEach
    void datNguong() {
        service = spy(new FaceScanService(events, 2000));
        // @Value khong chay trong test thuan Mockito nen phai dat tay.
        ReflectionTestUtils.setField(service, "nguongChoPhep", 0.55);
        ReflectionTestUtils.setField(service, "nguongHoiBaoVe", 0.40);
        ReflectionTestUtils.setField(service, "nguongLiveness", 0.60);
        ReflectionTestUtils.setField(service, "cuaSoChongLapGiay", 30L);
        ReflectionTestUtils.setField(service, "ttlChoXacNhanGiay", 120L);
        // Dia chi tu choi ket noi ngay: luot tra ten nao khong duoc gia lap thi that bai
        // that su va tuc thi, de duong fail-soft luon bi di qua trong ca bo test.
        ReflectionTestUtils.setField(service, "residenceUri", "http://127.0.0.1:1");
    }

    /** Gia lap luot tra ho so sang residence-service. */
    private void residenceTraVe(String hoTen, String canHo, String trangThai) {
        doReturn(new AccessDto.ResidentLookup(UUID.fromString(MA_CU_DAN), hoTen, "001234567890",
                "A1", canHo, "0901111111", trangThai, "VERIFIED"))
                .when(service).traHoSoCuDan(anyString());
    }

    /** Gia dung MOT cho: loi goi mang sang ai-service. Con lai chay that. */
    private void aiTraVe(FaceScanService.MatNhanDuoc... mat) {
        doReturn(List.of(mat)).when(service).goiAiNhanDang(any(), anyString());
    }

    private static FaceScanService.MatNhanDuoc mat(String residentId, double similarity,
                                                   double liveness) {
        return new FaceScanService.MatNhanDuoc(new int[]{10, 20, 100, 120},
                residentId, similarity, liveness);
    }

    private AccessEvent daGhi() {
        ArgumentCaptor<AccessEvent> bat = ArgumentCaptor.forClass(AccessEvent.class);
        verify(events).saveAndFlush(bat.capture());
        return bat.getValue();
    }

    // --- tren nguong ------------------------------------------------------

    @Test
    void tren_nguong_thi_ALLOWED_va_ghi_access_event() {
        aiTraVe(mat(MA_CU_DAN, 0.91, 0.99));
        when(events.daGhiGanDay(anyString(), anyString(), anyString(), anyString(), any()))
                .thenReturn(false);

        var kq = service.nhanDang(ANH, "khung.jpg", "CONG_CHINH", "IN");

        assertThat(kq).hasSize(1);
        assertThat(kq.get(0).decision()).isEqualTo("ALLOWED");
        assertThat(kq.get(0).pendingId()).isNull();
        AccessEvent su = daGhi();
        assertThat(su.getDecision()).isEqualTo("ALLOWED");
        assertThat(su.getIdentifier()).isEqualTo(MA_CU_DAN);
        assertThat(su.getAccessMethod()).isEqualTo("FACE_SCAN");
        // gate chi duoc dat qua AccessEvent.faceScan(...); constructor tran bo trong no.
        assertThat(su.getGate()).isEqualTo("CONG_CHINH");
    }

    // --- vung giua --------------------------------------------------------

    @Test
    @DisplayName("vung giua thi PENDING va CHUA ghi access_event")
    void vung_giua_thi_PENDING_va_chua_ghi() {
        aiTraVe(mat(MA_CU_DAN, 0.47, 0.99));

        var kq = service.nhanDang(ANH, "khung.jpg", "CONG_CHINH", "IN");

        assertThat(kq.get(0).decision()).isEqualTo("PENDING");
        assertThat(kq.get(0).pendingId()).isNotBlank();
        // Chua ai chot thi chua co su kien ra vao nao xay ra.
        verify(events, never()).saveAndFlush(any());
    }

    // --- duoi nguong ------------------------------------------------------

    @Test
    void duoi_nguong_thi_DENIED_kem_ly_do() {
        aiTraVe(mat(MA_CU_DAN, 0.12, 0.99));
        when(events.daGhiGanDay(anyString(), anyString(), anyString(), anyString(), any()))
                .thenReturn(false);

        var kq = service.nhanDang(ANH, "khung.jpg", "CONG_CHINH", "IN");

        assertThat(kq.get(0).decision()).isEqualTo("DENIED");
        assertThat(kq.get(0).reason()).isNotBlank();
        assertThat(daGhi().getNote()).isNotBlank();
    }

    @Test
    @DisplayName("liveness thap thi DENIED du similarity rat cao (anh in cua cu dan that)")
    void liveness_thap_thang_similarity() {
        aiTraVe(mat(MA_CU_DAN, 0.99, 0.05));
        when(events.daGhiGanDay(anyString(), anyString(), anyString(), anyString(), any()))
                .thenReturn(false);

        var kq = service.nhanDang(ANH, "khung.jpg", "CONG_CHINH", "IN");

        assertThat(kq.get(0).decision()).isEqualTo("DENIED");
        assertThat(kq.get(0).reason()).contains("anh gia");
    }

    @Test
    void khong_nhan_ra_ai_thi_ghi_UNKNOWN() {
        aiTraVe(mat(null, 0.0, 0.99));
        when(events.daGhiGanDay(anyString(), anyString(), anyString(), anyString(), any()))
                .thenReturn(false);

        var kq = service.nhanDang(ANH, "khung.jpg", "CONG_CHINH", "IN");

        assertThat(kq.get(0).decision()).isEqualTo("DENIED");
        assertThat(kq.get(0).residentId()).isNull();
        AccessEvent su = daGhi();
        assertThat(su.getIdentifier()).isEqualTo("UNKNOWN");
        assertThat(su.getSubjectType()).isEqualTo("UNKNOWN");
    }

    // --- chong lap --------------------------------------------------------

    @Test
    void trong_cua_so_chong_lap_thi_khong_ghi_them_nhung_van_tra_ket_qua() {
        aiTraVe(mat(MA_CU_DAN, 0.91, 0.99));
        when(events.daGhiGanDay(anyString(), anyString(), anyString(), anyString(), any()))
                .thenReturn(true);

        var kq = service.nhanDang(ANH, "khung.jpg", "CONG_CHINH", "IN");

        assertThat(kq.get(0).decision()).isEqualTo("ALLOWED");   // kiosk van thay ket qua
        verify(events, never()).saveAndFlush(any());             // nhung khong ghi them dong
    }

    // --- match_score ------------------------------------------------------

    @Test
    @DisplayName("match_score ghi diem THAT ke ca khi rat thap — du lieu FAR/FRR")
    void match_score_la_diem_that() {
        aiTraVe(mat(MA_CU_DAN, 0.0123, 0.99));
        when(events.daGhiGanDay(anyString(), anyString(), anyString(), anyString(), any()))
                .thenReturn(false);

        service.nhanDang(ANH, "khung.jpg", "CONG_CHINH", "IN");

        assertThat(daGhi().getMatchScore()).isEqualTo(0.0123f);
    }

    // --- nhieu mat trong mot khung ----------------------------------------

    @Test
    void nhieu_mat_trong_mot_khung_thi_moi_mat_mot_ket_qua() {
        aiTraVe(mat(MA_CU_DAN, 0.91, 0.99), mat(null, 0.0, 0.99));
        when(events.daGhiGanDay(anyString(), anyString(), anyString(), anyString(), any()))
                .thenReturn(false);

        var kq = service.nhanDang(ANH, "khung.jpg", "CONG_CHINH", "IN");

        assertThat(kq).hasSize(2);
        assertThat(kq.get(0).decision()).isEqualTo("ALLOWED");
        assertThat(kq.get(1).decision()).isEqualTo("DENIED");
    }

    // --- ai-service chet --------------------------------------------------

    @Test
    @DisplayName("ai-service chet thi FAIL-CLOSED: nem loi, khong tu cho qua, khong ghi gi")
    void ai_service_chet_thi_fail_closed() {
        // KHONG gia lap goiAiNhanDang: de no goi that vao mot cong khong ai nghe,
        // de chinh khoi try/catch cua goiAiNhanDang bi kiem.
        ReflectionTestUtils.setField(service, "aiUri", "http://127.0.0.1:1");

        assertThatThrownBy(() -> service.nhanDang(ANH, "khung.jpg", "CONG_CHINH", "IN"))
                .isInstanceOf(AccessApiException.class);

        // Fail-open la hong nguy hiem nhat: tat ai-service di thi cong mo toang.
        verify(events, never()).saveAndFlush(any());
    }

    // --- bao ve xac nhan --------------------------------------------------

    @Test
    void bao_ve_xac_nhan_cho_phep_thi_ghi_access_event_voi_operator_id() {
        aiTraVe(mat(MA_CU_DAN, 0.47, 0.99));
        String pendingId = service.nhanDang(ANH, "khung.jpg", "CONG_CHINH", "IN")
                .get(0).pendingId();
        UUID baoVe = UUID.randomUUID();

        var kq = service.xacNhan(UUID.fromString(pendingId), true, baoVe);

        assertThat(kq.decision()).isEqualTo("ALLOWED");
        AccessEvent su = daGhi();
        assertThat(su.getOperatorId()).isEqualTo(baoVe);
        assertThat(su.getMatchScore()).isEqualTo(0.47f);   // diem DA LUU phia may chu
        assertThat(su.getGate()).isEqualTo("CONG_CHINH");  // cong cung lay tu trang thai da luu
    }

    @Test
    void bao_ve_tu_choi_thi_ghi_DENIED() {
        aiTraVe(mat(MA_CU_DAN, 0.47, 0.99));
        String pendingId = service.nhanDang(ANH, "khung.jpg", "CONG_CHINH", "IN")
                .get(0).pendingId();

        var kq = service.xacNhan(UUID.fromString(pendingId), false, UUID.randomUUID());

        assertThat(kq.decision()).isEqualTo("DENIED");
        assertThat(daGhi().getNote()).isNotBlank();
    }

    // --- ten cu dan cho man cho bao ve chot -------------------------------

    @Test
    @DisplayName("PENDING thi kem ten, can ho va trang thai de bao ve biet dang hoi ai")
    void pending_thi_co_ten_can_ho_va_trang_thai() {
        aiTraVe(mat(MA_CU_DAN, 0.47, 0.99));
        residenceTraVe("Nguyen Van An", "A1-101", "ACTIVE");

        var kq = service.nhanDang(ANH, "khung.jpg", "CONG_CHINH", "IN");

        assertThat(kq.get(0).decision()).isEqualTo("PENDING");
        assertThat(kq.get(0).subjectName()).isEqualTo("Nguyen Van An");
        assertThat(kq.get(0).apartmentCode()).isEqualTo("A1-101");
        assertThat(kq.get(0).residentStatus()).isEqualTo("ACTIVE");
    }

    @Test
    @DisplayName("ALLOWED/DENIED KHONG tra ten: kiosk ban 2 khung/giay, tra moi khung la 2 luot goi mang moi giay")
    void allowed_va_denied_khong_goi_tra_ten() {
        aiTraVe(mat(MA_CU_DAN, 0.91, 0.99), mat(MA_CU_DAN, 0.12, 0.99));
        when(events.daGhiGanDay(anyString(), anyString(), anyString(), anyString(), any()))
                .thenReturn(false);

        var kq = service.nhanDang(ANH, "khung.jpg", "CONG_CHINH", "IN");

        assertThat(kq.get(0).decision()).isEqualTo("ALLOWED");
        assertThat(kq.get(1).decision()).isEqualTo("DENIED");
        assertThat(kq).allSatisfy(r -> {
            assertThat(r.subjectName()).isNull();
            assertThat(r.apartmentCode()).isNull();
            assertThat(r.residentStatus()).isNull();
        });
        verify(service, never()).traHoSoCuDan(anyString());
    }

    @Test
    @DisplayName("cu dan da chuyen di van hien ten KEM trang thai — giau trang thai con te hon khong hien gi")
    void cu_dan_da_chuyen_di_thi_hien_ca_trang_thai() {
        aiTraVe(mat(MA_CU_DAN, 0.47, 0.99));
        residenceTraVe("Nguyen Van An", "A1-101", "MOVED_OUT");

        var kq = service.nhanDang(ANH, "khung.jpg", "CONG_CHINH", "IN");

        assertThat(kq.get(0).subjectName()).isEqualTo("Nguyen Van An");
        assertThat(kq.get(0).residentStatus()).isEqualTo("MOVED_OUT");
    }

    @Test
    @DisplayName("residence-service chet thi FAIL-SOFT: van PENDING, van co pendingId, chi thieu ten")
    void residence_chet_thi_fail_soft() {
        // KHONG gia lap traHoSoCuDan: de no goi that vao cong khong ai nghe, de chinh
        // khoi try/catch bi kiem. Nguoc han ai-service (fail-closed) — thieu ten thi bao
        // ve van chot duoc bang anh, con mat pendingId la mat ca luot quet.
        aiTraVe(mat(MA_CU_DAN, 0.47, 0.99));

        var kq = service.nhanDang(ANH, "khung.jpg", "CONG_CHINH", "IN");

        assertThat(kq.get(0).decision()).isEqualTo("PENDING");
        assertThat(kq.get(0).pendingId()).isNotBlank();
        assertThat(kq.get(0).subjectName()).isNull();
        assertThat(kq.get(0).residentStatus()).isNull();
    }

    @Test
    @DisplayName("bao ve chot thi access_event ghi TEN THAT, khong con KHONG XAC DINH")
    void xac_nhan_ghi_ten_that_vao_nhat_ky() {
        aiTraVe(mat(MA_CU_DAN, 0.47, 0.99));
        residenceTraVe("Nguyen Van An", "A1-101", "ACTIVE");
        UUID pendingId = UUID.fromString(service.nhanDang(ANH, "khung.jpg", "CONG_CHINH", "IN")
                .get(0).pendingId());

        var kq = service.xacNhan(pendingId, true, UUID.randomUUID());

        assertThat(kq.subjectName()).isEqualTo("Nguyen Van An");
        AccessEvent su = daGhi();
        assertThat(su.getSubjectName()).isEqualTo("Nguyen Van An");
        assertThat(su.getApartmentCode()).isEqualTo("A1-101");
        // Ten lay tu trang thai DA LUU phia may chu, khong tra lai luc chot.
        verify(service).traHoSoCuDan(anyString());
    }

    @Test
    @DisplayName("tra ten that bai thi van chot duoc, nhat ky ghi KHONG XAC DINH")
    void xac_nhan_van_chay_khi_khong_co_ten() {
        aiTraVe(mat(MA_CU_DAN, 0.47, 0.99));
        UUID pendingId = UUID.fromString(service.nhanDang(ANH, "khung.jpg", "CONG_CHINH", "IN")
                .get(0).pendingId());

        var kq = service.xacNhan(pendingId, true, UUID.randomUUID());

        assertThat(kq.decision()).isEqualTo("ALLOWED");
        assertThat(daGhi().getSubjectName()).isEqualTo("KHONG XAC DINH");
    }

    @Test
    void pendingId_khong_ton_tai_thi_404() {
        assertThatThrownBy(() -> service.xacNhan(UUID.randomUUID(), true, UUID.randomUUID()))
                .isInstanceOf(AccessApiException.class)
                .hasMessageContaining("khong con hieu luc");
    }

    @Test
    @DisplayName("mot pendingId chi dung duoc MOT lan")
    void pendingId_dung_mot_lan() {
        aiTraVe(mat(MA_CU_DAN, 0.47, 0.99));
        UUID pendingId = UUID.fromString(service.nhanDang(ANH, "khung.jpg", "CONG_CHINH", "IN")
                .get(0).pendingId());
        service.xacNhan(pendingId, true, UUID.randomUUID());

        assertThatThrownBy(() -> service.xacNhan(pendingId, true, UUID.randomUUID()))
                .isInstanceOf(AccessApiException.class);
    }
}
