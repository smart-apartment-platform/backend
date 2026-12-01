package vn.edu.srp.access.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import vn.edu.srp.access.exception.AccessApiException;
import vn.edu.srp.access.dto.AccessDto;
import vn.edu.srp.access.entity.AccessEvent;
import vn.edu.srp.access.repository.AccessEventRepository;
import vn.edu.srp.access.FaceDedupePersistenceTest;
import vn.edu.srp.access.event.LuotDuocVao;

@ExtendWith(MockitoExtension.class)
public class FaceScanServiceTest {

    @Mock AccessEventRepository events;
    @Mock AlertService alerts;
    @Mock org.springframework.context.ApplicationEventPublisher publisher;
    // FaceScanService khong con constructor mot tham so (can them timeoutMs de dung
    // RestClient co timeout cho residence-service) nen @Spy @InjectMocks tren field
    // khong dung duoc — cung ly do va cung cach xu ly nhu FaceEnrollServiceTest.
    FaceScanService service;

    private static final String MA_CU_DAN = "a1b2c3d4-0000-0000-0000-000000000001";
    private static final String MA_CU_DAN_HAI = "a1b2c3d4-0000-0000-0000-000000000002";
    private static final byte[] ANH = "khong-phai-anh-that".getBytes();

    @BeforeEach
    void datNguong() {
        service = spy(new FaceScanService(events, 2000, alerts, publisher));
        // @Value khong chay trong test thuan Mockito nen phai dat tay.
        ReflectionTestUtils.setField(service, "nguongChoPhep", 0.55);
        ReflectionTestUtils.setField(service, "nguongHoiBaoVe", 0.40);
        ReflectionTestUtils.setField(service, "nguongLiveness", 0.60);
        ReflectionTestUtils.setField(service, "cuaSoChongLapGiay", 30L);
        ReflectionTestUtils.setField(service, "nghiSauChoPhepGiay", 60L);
        ReflectionTestUtils.setField(service, "ttlChoXacNhanGiay", 120L);
        ReflectionTestUtils.setField(service, "ttlDemHoSoGiay", 60L);
        // Dia chi tu choi ket noi ngay: luot tra ten nao khong duoc gia lap thi that bai
        // that su va tuc thi, de duong fail-soft luon bi di qua trong ca bo test.
        ReflectionTestUtils.setField(service, "residenceUri", "http://127.0.0.1:1");
    }

    /** Gia lap luot tra ho so sang residence-service cho cu dan mac dinh. */
    private void residenceTraVe(String hoTen, String canHo, String trangThai) {
        residenceTraVe(MA_CU_DAN, hoTen, canHo, trangThai);
    }

    /** Gia lap luot tra ho so cho DUNG mot ma cu dan — de moi nguoi mot ho so khac nhau. */
    private void residenceTraVe(String maCuDan, String hoTen, String canHo, String trangThai) {
        doReturn(new AccessDto.ResidentLookup(UUID.fromString(maCuDan), hoTen, "001234567890",
                "A1", canHo, "0901111111", trangThai, "VERIFIED"))
                .when(service).traHoSoCuDan(maCuDan);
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

    /** Bang luot cho song trong bo nho service; dem no la cach duy nhat thay the trung. */
    @SuppressWarnings("unchecked")
    private Map<UUID, ?> dangCho() {
        return (Map<UUID, ?>) ReflectionTestUtils.getField(service, "dangCho");
    }

    private String quet(String gate, String direction) {
        return service.nhanDang(ANH, "khung.jpg", gate, direction).get(0).pendingId();
    }

    private AccessEvent daGhi() {
        ArgumentCaptor<AccessEvent> bat = ArgumentCaptor.forClass(AccessEvent.class);
        verify(events).saveAndFlush(bat.capture());
        return bat.getValue();
    }

    /** Moi dong da vao so, theo dung thu tu ghi. */
    private List<AccessEvent> daGhiNhieu() {
        ArgumentCaptor<AccessEvent> bat = ArgumentCaptor.forClass(AccessEvent.class);
        verify(events, atLeastOnce()).saveAndFlush(bat.capture());
        return bat.getAllValues();
    }

    /**
     * Ngu THAT giua hai khung hinh. Cua so chong lap doc Instant.now() truc tiep nen
     * khong co dong ho nao de tiem; cac ca dung ham nay deu ha cua so xuong vai giay de
     * gia cua thoi gian that van nho.
     */
    private static void nghi(long mili) {
        try {
            Thread.sleep(mili);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    // --- tren nguong ------------------------------------------------------

    @Test
    void tren_nguong_thi_ALLOWED_va_ghi_access_event() {
        aiTraVe(mat(MA_CU_DAN, 0.91, 0.99));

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

    @Test
    @DisplayName("khung truoc PENDING, khung sau tu cho qua: dong luot cho va phat face.decided")
    void khung_sau_cho_qua_thi_dong_luot_cho() {
        aiTraVe(mat(MA_CU_DAN, 0.47, 0.99));
        String pendingId = quet("CONG_CHINH", "IN");
        assertThat(service.dangChoTuCamera()).isEmpty();   // kiosk: khong co cameraId
        assertThat(dangCho()).containsKey(UUID.fromString(pendingId));

        aiTraVe(mat(MA_CU_DAN, 0.91, 0.99));
        var kq = service.nhanDang(ANH, "khung.jpg", "CONG_CHINH", "IN");

        assertThat(kq.get(0).decision()).isEqualTo("ALLOWED");
        assertThat(dangCho()).isEmpty();
        verify(publisher).publishEvent(new vn.edu.srp.access.event.FaceDecided(pendingId, "ALLOWED"));
        // Bao ve bam chot the cu sau do: luot da dong.
        assertThatThrownBy(() -> service.xacNhan(UUID.fromString(pendingId), true, UUID.randomUUID()))
                .isInstanceOf(AccessApiException.class);
    }

    @Test
    @DisplayName("cong vua co anh gia: khung qua nguong ngay sau chuyen PENDING kem 'nguy co anh gia', khong mo cua")
    void vua_co_anh_gia_thi_khung_sau_PENDING() {
        ReflectionTestUtils.setField(service, "canhGiacAnhGiaGiay", 30L);
        service.xuLy(List.of(mat(MA_CU_DAN, 0.99, 0.01)), "CONG_CHINH", "IN");   // anh in: tu choi

        var kq = service.xuLy(List.of(mat(MA_CU_DAN, 0.99, 0.95)), "CONG_CHINH", "IN");

        assertThat(kq.get(0).decision()).isEqualTo("PENDING");
        assertThat(kq.get(0).reason()).startsWith(FaceDecision.LY_DO_NGUY_CO_ANH_GIA);
        // Cong khac khong bi anh huong.
        assertThat(service.xuLy(List.of(mat(MA_CU_DAN, 0.99, 0.95)), "CONG_KHAC", "IN").get(0).decision())
                .isEqualTo("ALLOWED");
    }

    // --- duoi nguong ------------------------------------------------------

    @Test
    void duoi_nguong_thi_DENIED_kem_ly_do() {
        aiTraVe(mat(MA_CU_DAN, 0.12, 0.99));

        var kq = service.nhanDang(ANH, "khung.jpg", "CONG_CHINH", "IN");

        assertThat(kq.get(0).decision()).isEqualTo("DENIED");
        assertThat(kq.get(0).reason()).isNotBlank();
        assertThat(daGhi().getNote()).isNotBlank();
    }

    @Test
    @DisplayName("liveness thap thi DENIED du similarity rat cao (anh in cua cu dan that)")
    void liveness_thap_thang_similarity() {
        aiTraVe(mat(MA_CU_DAN, 0.99, 0.05));

        var kq = service.nhanDang(ANH, "khung.jpg", "CONG_CHINH", "IN");

        assertThat(kq.get(0).decision()).isEqualTo("DENIED");
        assertThat(kq.get(0).reason()).contains("anh gia");
    }

    // --- gop nhieu khung truoc khi ket luan anh gia ------------------------

    @Test
    @DisplayName("mot khung liveness thap LE: khong mo cua, nhung khong ghi so, khong canh bao, khong khoa cong")
    void mot_khung_thap_le_khong_ket_luan_anh_gia() {
        ReflectionTestUtils.setField(service, "canhGiacAnhGiaGiay", 30L);
        ReflectionTestUtils.setField(service, "soKhungXacNhanAnhGia", 3);
        ReflectionTestUtils.setField(service, "cuaSoXacNhanAnhGiaGiay", 2L);

        var kq = service.xuLy(List.of(mat(MA_CU_DAN, 0.99, 0.16)), "CONG_CHINH", "IN");

        assertThat(kq.get(0).decision()).isEqualTo("DENIED");
        assertThat(kq.get(0).recorded()).isFalse();
        assertThat(kq.get(0).reason()).startsWith(FaceDecision.LY_DO_CHUA_CHAC_MAT_THAT);
        verify(events, never()).saveAndFlush(any());
        verify(alerts, never()).tuEventAnToan(any());

        // Khung ro ngay sau do: vao thang, khong bi khoa 30 giay "nguy co anh gia".
        var sau = service.xuLy(List.of(mat(MA_CU_DAN, 0.99, 0.95)), "CONG_CHINH", "IN");
        assertThat(sau.get(0).decision()).isEqualTo("ALLOWED");
    }

    @Test
    @DisplayName("du so khung thap trong cua so: ket luan anh gia, ghi so va khoa cong nhu cu")
    void du_khung_thap_trong_cua_so_thi_ket_luan_anh_gia() {
        ReflectionTestUtils.setField(service, "canhGiacAnhGiaGiay", 30L);
        ReflectionTestUtils.setField(service, "soKhungXacNhanAnhGia", 3);
        ReflectionTestUtils.setField(service, "cuaSoXacNhanAnhGiaGiay", 2L);

        service.xuLy(List.of(mat(MA_CU_DAN, 0.99, 0.05)), "CONG_CHINH", "IN");
        service.xuLy(List.of(mat(MA_CU_DAN, 0.99, 0.04)), "CONG_CHINH", "IN");
        verify(events, never()).saveAndFlush(any());
        var thuBa = service.xuLy(List.of(mat(MA_CU_DAN, 0.99, 0.03)), "CONG_CHINH", "IN");

        assertThat(thuBa.get(0).decision()).isEqualTo("DENIED");
        assertThat(thuBa.get(0).reason()).startsWith(FaceDecision.LY_DO_NGHI_NGO_ANH_GIA);
        assertThat(daGhi().getNote()).startsWith(FaceDecision.LY_DO_NGHI_NGO_ANH_GIA);
        // Da ket luan anh gia thi khung "qua nguong" ngay sau van phai qua bao ve.
        var sau = service.xuLy(List.of(mat(MA_CU_DAN, 0.99, 0.95)), "CONG_CHINH", "IN");
        assertThat(sau.get(0).decision()).isEqualTo("PENDING");
        assertThat(sau.get(0).reason()).startsWith(FaceDecision.LY_DO_NGUY_CO_ANH_GIA);
    }

    @Test
    @DisplayName("khung thap cach nhau qua cua so thi khong cong don")
    void khung_thap_ngoai_cua_so_khong_cong_don() {
        ReflectionTestUtils.setField(service, "soKhungXacNhanAnhGia", 2);
        ReflectionTestUtils.setField(service, "cuaSoXacNhanAnhGiaGiay", 1L);

        service.xuLy(List.of(mat(MA_CU_DAN, 0.99, 0.05)), "CONG_CHINH", "IN");
        nghi(1100);
        var kq = service.xuLy(List.of(mat(MA_CU_DAN, 0.99, 0.05)), "CONG_CHINH", "IN");

        assertThat(kq.get(0).reason()).startsWith(FaceDecision.LY_DO_CHUA_CHAC_MAT_THAT);
        verify(events, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("khung thap o cong khac khong cong don vao cong nay")
    void khung_thap_dem_rieng_tung_cong() {
        ReflectionTestUtils.setField(service, "soKhungXacNhanAnhGia", 2);
        ReflectionTestUtils.setField(service, "cuaSoXacNhanAnhGiaGiay", 2L);

        service.xuLy(List.of(mat(MA_CU_DAN, 0.99, 0.05)), "CONG_KHAC", "IN");
        var kq = service.xuLy(List.of(mat(MA_CU_DAN, 0.99, 0.05)), "CONG_CHINH", "IN");

        assertThat(kq.get(0).reason()).startsWith(FaceDecision.LY_DO_CHUA_CHAC_MAT_THAT);
    }

    @Test
    void khong_nhan_ra_ai_thi_ghi_UNKNOWN() {
        aiTraVe(mat(null, 0.0, 0.99));

        var kq = service.nhanDang(ANH, "khung.jpg", "CONG_CHINH", "IN");

        assertThat(kq.get(0).decision()).isEqualTo("DENIED");
        assertThat(kq.get(0).residentId()).isNull();
        AccessEvent su = daGhi();
        assertThat(su.getIdentifier()).isEqualTo("UNKNOWN");
        assertThat(su.getSubjectType()).isEqualTo("UNKNOWN");
    }

    // --- chong lap: MOT luot di qua = MOT dong ----------------------------
    //
    // Du lieu that nguoi dung gap, ban truoc sinh BA dong cho MOT lan buoc qua cong:
    //   08:23:25  CONG_CHINH IN ALLOWED 0.8377
    //   08:23:32  CONG_CHINH IN DENIED  0.3683   <- khung nhoe, diem tut
    //   08:23:57  CONG_CHINH IN ALLOWED 0.8292   <- cach dong ghi truoc 32s
    // Hai cho sai: khoa chong trung co ca decision (nen khung nhoe lot), va cua so tinh
    // tu DONG GHI cuoi chu khong phai LAN THAY cuoi (nen dung lau la ra nhieu dong).
    //
    // Cac ca duoi day CO Y dung nhieu ma cu dan, nhieu cong va ca hai chieu: dung chung
    // mot hang so thi mutant bo residentId (hay bo gate/direction) khoi khoa van song.

    @Test
    @DisplayName("quet lien tuc 10 lan, tong thoi gian VUOT cua so: van chi MOT dong")
    void quet_lien_tuc_vuot_cua_so_van_mot_dong() {
        // Cua so 2 giay, moi lan quet cach nhau ~0.3s, muoi lan la ~3s > cua so. Neu moc
        // tinh tu LAN THAY cuoi thi khong lan nao het han; tinh tu DONG GHI cuoi thi tu
        // lan thu tu tro di lai ghi them.
        aiTraVe(mat(MA_CU_DAN, 0.91, 0.99));
        ReflectionTestUtils.setField(service, "cuaSoChongLapGiay", 2L);

        for (int i = 0; i < 10; i++) {
            var kq = service.nhanDang(ANH, "khung.jpg", "CONG_CHINH", "IN").get(0);
            assertThat(kq.decision()).isEqualTo("ALLOWED");   // kiosk van thay ket qua
            nghi(300);
        }

        verify(events, times(1)).saveAndFlush(any());
    }

    @Test
    @DisplayName("da cho vao: roi camera roi quay lai TRONG thoi gian nghi thi khong ghi, khong mo lai")
    void cho_vao_roi_quay_lai_trong_thoi_gian_nghi_khong_ghi() {
        // Cua so chong lap 1 giay da tan (nguoi da di khoi camera), nhung chua het 60 giay
        // nghi sau lan cho vao: khong duoc thanh mot luot moi.
        aiTraVe(mat(MA_CU_DAN, 0.91, 0.99));
        ReflectionTestUtils.setField(service, "cuaSoChongLapGiay", 1L);

        var lanDau = service.nhanDang(ANH, "khung.jpg", "CONG_CHINH", "IN").get(0);
        nghi(1500);
        var quayLai = service.nhanDang(ANH, "khung.jpg", "CONG_CHINH", "IN").get(0);

        assertThat(lanDau.recorded()).isTrue();
        assertThat(quayLai.decision()).isEqualTo("ALLOWED");
        assertThat(quayLai.recorded()).isFalse();   // kiosk khong bao xanh lai
        verify(events, times(1)).saveAndFlush(any());
    }

    @Test
    @DisplayName("het thoi gian nghi thi lan thay ke tiep la luot moi, du nguoi van dung yen")
    void het_thoi_gian_nghi_thi_cho_vao_lai() {
        aiTraVe(mat(MA_CU_DAN, 0.91, 0.99));
        ReflectionTestUtils.setField(service, "nghiSauChoPhepGiay", 1L);

        var lanDau = service.nhanDang(ANH, "khung.jpg", "CONG_CHINH", "IN").get(0);
        nghi(1500);   // van trong cua so chong lap 30 giay: dung yen truoc camera
        var lanSau = service.nhanDang(ANH, "khung.jpg", "CONG_CHINH", "IN").get(0);

        assertThat(lanDau.recorded()).isTrue();
        assertThat(lanSau.recorded()).isTrue();
        assertThat(daGhiNhieu()).extracting(AccessEvent::getDecision)
                .containsExactly("ALLOWED", "ALLOWED");
    }

    @Test
    @DisplayName("da ghi ALLOWED roi thi DENIED TU DONG sau do la NHIEU, khong ghi")
    void allowed_roi_thi_denied_tu_dong_khong_ghi() {
        // Chinh ca 08:23:25 ALLOWED -> 08:23:32 DENIED 0.3683 cua nguoi dung.
        doReturn(List.of(mat(MA_CU_DAN, 0.8377, 0.99)))
                .doReturn(List.of(mat(MA_CU_DAN, 0.3683, 0.99)))
                .when(service).goiAiNhanDang(any(), anyString());

        var choVao = service.nhanDang(ANH, "khung.jpg", "CONG_CHINH", "IN").get(0);
        var khungNhoe = service.nhanDang(ANH, "khung.jpg", "CONG_CHINH", "IN").get(0);

        assertThat(choVao.decision()).isEqualTo("ALLOWED");
        assertThat(khungNhoe.decision()).isEqualTo("DENIED");   // kiosk van thay su that
        // ... nhung ho so an ninh cua cu dan KHONG duoc co mot dong "bi tu choi" gia.
        assertThat(daGhi().getDecision()).isEqualTo("ALLOWED");
        verify(events, times(1)).saveAndFlush(any());
    }

    @Test
    @DisplayName("da ghi DENIED TU DONG roi thi ALLOWED sau do VAN ghi — hai dong")
    void denied_tu_dong_roi_thi_allowed_van_ghi() {
        // Thu hong roi vao duoc la mot su kien that, va chinh cu dan can thay minh da vao.
        doReturn(List.of(mat(MA_CU_DAN_HAI, 0.12, 0.99)))
                .doReturn(List.of(mat(MA_CU_DAN_HAI, 0.93, 0.99)))
                .when(service).goiAiNhanDang(any(), anyString());

        var khungNhoe = service.nhanDang(ANH, "khung.jpg", "CONG_HAM_XE", "OUT").get(0);
        var khungRo = service.nhanDang(ANH, "khung.jpg", "CONG_HAM_XE", "OUT").get(0);

        assertThat(khungNhoe.decision()).isEqualTo("DENIED");
        assertThat(khungRo.decision()).isEqualTo("ALLOWED");
        assertThat(daGhiNhieu()).extracting(AccessEvent::getDecision)
                .containsExactly("DENIED", "ALLOWED");
    }

    @Test
    @DisplayName("DENIED -> ALLOWED -> DENIED: dong DENIED thu hai bi chan, van hai dong")
    void sau_khi_allowed_thi_denied_tiep_theo_van_bi_chan() {
        doReturn(List.of(mat(MA_CU_DAN, 0.12, 0.99)))
                .doReturn(List.of(mat(MA_CU_DAN, 0.93, 0.99)))
                .doReturn(List.of(mat(MA_CU_DAN, 0.08, 0.99)))
                .when(service).goiAiNhanDang(any(), anyString());

        service.nhanDang(ANH, "khung.jpg", "CONG_BAC", "IN");
        service.nhanDang(ANH, "khung.jpg", "CONG_BAC", "IN");
        service.nhanDang(ANH, "khung.jpg", "CONG_BAC", "IN");

        assertThat(daGhiNhieu()).extracting(AccessEvent::getDecision)
                .containsExactly("DENIED", "ALLOWED");
    }

    @Test
    @DisplayName("bao ve dich than chot thi LUON ghi, ke ca vua co dong khac trong luot")
    void bao_ve_chot_thi_luon_ghi() {
        // Hanh dong cua con nguoi khong bao gio la nhieu cua camera. Khung dau cho ALLOWED
        // tu dong (da ghi mot dong); ngay sau do bao ve chot TU CHOI cung nguoi/cong/chieu
        // — dong do van phai vao so, neu khong thi quyet dinh cua bao ve bien mat.
        doReturn(List.of(mat(MA_CU_DAN, 0.91, 0.99)))
                .doReturn(List.of(mat(MA_CU_DAN, 0.47, 0.99)))
                .when(service).goiAiNhanDang(any(), anyString());
        UUID baoVe = UUID.randomUUID();

        service.nhanDang(ANH, "khung.jpg", "CONG_LE_TAN", "IN");
        String pendingId = quet("CONG_LE_TAN", "IN");
        service.xacNhan(UUID.fromString(pendingId), false, baoVe);

        var daGhi = daGhiNhieu();
        assertThat(daGhi).extracting(AccessEvent::getDecision)
                .containsExactly("ALLOWED", "DENIED");
        assertThat(daGhi.get(1).getOperatorId()).isEqualTo(baoVe);
    }

    @Test
    @DisplayName("vang mat qua cua so roi quay lai: mot luot di qua MOI, ghi dong moi")
    void vang_mat_qua_cua_so_roi_quay_lai_thi_ghi_dong_moi() {
        aiTraVe(mat(MA_CU_DAN, 0.91, 0.99));

        service.nhanDang(ANH, "khung.jpg", "CONG_TAY", "OUT");
        // Cua so am -> moc "het han" nam o tuong lai, luot vua roi coi nhu da tan:
        // dung nhu nguoi do da di khoi camera lau hon cua so, VA da het thoi gian nghi
        // sau lan cho vao (thieu cai sau thi quay lai trong 60 giay van la luot cu).
        ReflectionTestUtils.setField(service, "cuaSoChongLapGiay", -1L);
        ReflectionTestUtils.setField(service, "nghiSauChoPhepGiay", -1L);
        service.nhanDang(ANH, "khung.jpg", "CONG_TAY", "OUT");

        verify(events, times(2)).saveAndFlush(any());
    }

    @Test
    @DisplayName("khac CONG thi tach rieng — hai cong la hai luot di qua khac nhau")
    void khac_cong_thi_ghi_rieng() {
        aiTraVe(mat(MA_CU_DAN, 0.91, 0.99));

        service.nhanDang(ANH, "khung.jpg", "CONG_NAM", "IN");
        service.nhanDang(ANH, "khung.jpg", "CONG_SAU", "IN");   // cung nguoi, cung chieu

        assertThat(daGhiNhieu()).extracting(AccessEvent::getGate)
                .containsExactly("CONG_NAM", "CONG_SAU");
    }

    @Test
    @DisplayName("khac CHIEU thi tach rieng — vao va ra la hai su kien")
    void khac_chieu_thi_ghi_rieng() {
        aiTraVe(mat(MA_CU_DAN_HAI, 0.91, 0.99));

        service.nhanDang(ANH, "khung.jpg", "CONG_THANG_MAY", "IN");
        service.nhanDang(ANH, "khung.jpg", "CONG_THANG_MAY", "OUT");   // cung nguoi, cung cong

        assertThat(daGhiNhieu()).extracting(AccessEvent::getDirection)
                .containsExactly("IN", "OUT");
    }

    @Test
    @DisplayName("hai nguoi khac nhau cung cong cung chieu thi moi nguoi mot dong")
    void khac_nguoi_thi_ghi_rieng() {
        aiTraVe(mat(MA_CU_DAN, 0.91, 0.99), mat(MA_CU_DAN_HAI, 0.93, 0.99));

        service.nhanDang(ANH, "khung.jpg", "CONG_XE_MAY", "IN");

        assertThat(daGhiNhieu()).extracting(AccessEvent::getIdentifier)
                .containsExactly(MA_CU_DAN, MA_CU_DAN_HAI);
    }

    @Test
    @DisplayName("dung yen cho bao ve chot cung day moc lan thay — khong tu lam het han luot")
    void khung_PENDING_cung_day_moc_lan_thay() {
        // Khung vung giua khong ghi dong nao, nhung VAN la mot lan thay nguoi do. Neu no
        // khong day moc len thi dung cho bao ve qua cua so la luot tu tan, va khung ALLOWED
        // ngay sau do lai ghi them mot dong cho cung mot lan buoc qua cong.
        ReflectionTestUtils.setField(service, "cuaSoChongLapGiay", 2L);
        doReturn(List.of(mat(MA_CU_DAN, 0.91, 0.99)))        // 0.0s: ghi ALLOWED
                .doReturn(List.of(mat(MA_CU_DAN, 0.47, 0.99)))  // 0.7s: PENDING, khong ghi
                .doReturn(List.of(mat(MA_CU_DAN, 0.47, 0.99)))  // 1.4s: PENDING, khong ghi
                .doReturn(List.of(mat(MA_CU_DAN, 0.91, 0.99)))  // 2.1s: ALLOWED
                .when(service).goiAiNhanDang(any(), anyString());
        // Nhanh "da dinh doat" phai dung ngoai ca nay: neu no chan thi khung PENDING khong
        // di qua duong cham moc va ca test do sai ly do.
        when(events.ketQuaDaDinhDoat(anyString(), anyString(), anyString(), any()))
                .thenReturn(Optional.empty());

        for (int i = 0; i < 4; i++) {
            service.nhanDang(ANH, "khung.jpg", "CONG_TIEN_SANH", "IN");
            nghi(700);
        }

        // 2.1 giay > cua so 2 giay, nhung khong luc nao vang mat qua 2 giay -> MOT dong.
        verify(events, times(1)).saveAndFlush(any());
    }

    // --- ghi hong thi khong duoc de mat dong ------------------------------
    //
    // Dau ghi dat trong bo nho, con dong nhat ky nam o DB: hai thu do co the lech nhau.
    // Danh dau TRUOC khi ghi thanh cong la mo mot lo hong nhat ky IM LANG — luot coi nhu
    // da ghi, moi khung sau lang le bo qua, nguoi do di qua cong ma khong co dong nao.
    // Khong can DB chet moi dinh: mot vi pham CHECK cung nem y het.

    @Test
    @DisplayName("ghi hong thi khung sau VAN THU GHI LAI — khong de mot luot bien mat khoi so")
    void ghi_hong_thi_khung_sau_van_thu_ghi_lai() {
        aiTraVe(mat(MA_CU_DAN, 0.91, 0.99));
        doThrow(new DataIntegrityViolationException("vi pham rang buoc"))
                .doReturn(null)
                .when(events).saveAndFlush(any());

        // Khung dau: loi lot ra den kiosk (FAIL-CLOSED, khong duoc nuot).
        assertThatThrownBy(() -> service.nhanDang(ANH, "khung.jpg", "CONG_MAT_TIEN", "IN"))
                .isInstanceOf(DataIntegrityViolationException.class);
        // Khung sau, cung nguoi/cong/chieu, van trong cua so.
        var khungSau = service.nhanDang(ANH, "khung.jpg", "CONG_MAT_TIEN", "IN").get(0);

        assertThat(khungSau.decision()).isEqualTo("ALLOWED");
        verify(events, times(2)).saveAndFlush(any());   // da thu lai, va lan nay vao duoc
    }

    @Test
    @DisplayName("ghi hong thi khoi phuc DUNG trang thai cu, khong phai xoa khoa")
    void ghi_hong_thi_khoi_phuc_dung_trang_thai_cu() {
        // DENIED (ghi duoc) -> ALLOWED (ghi hong) -> DENIED lai. Khoi phuc dung thi khoa
        // ve lai "luot nay da ghi DENIED", nen khung ba khong ghi them gi. Khoi phuc bang
        // cach XOA khoa thi khung ba thanh mot "luot moi" va ghi lai mot dong DENIED trung
        // — sua lo hong mat dong bang cach mo lo dong trung.
        doReturn(List.of(mat(MA_CU_DAN_HAI, 0.12, 0.99)))
                .doReturn(List.of(mat(MA_CU_DAN_HAI, 0.93, 0.99)))
                .doReturn(List.of(mat(MA_CU_DAN_HAI, 0.08, 0.99)))
                .when(service).goiAiNhanDang(any(), anyString());
        doReturn(null)
                .doThrow(new DataIntegrityViolationException("vi pham rang buoc"))
                // Lan ghi thu ba KHONG duoc phep xay ra; de no thanh cong de neu no xay ra
                // that thi ca nay do o dung menh de ("ghi 3 lan"), khong do vi mot loi khac.
                .doReturn(null)
                .when(events).saveAndFlush(any());

        service.nhanDang(ANH, "khung.jpg", "CONG_SANH", "OUT");
        assertThatThrownBy(() -> service.nhanDang(ANH, "khung.jpg", "CONG_SANH", "OUT"))
                .isInstanceOf(DataIntegrityViolationException.class);
        service.nhanDang(ANH, "khung.jpg", "CONG_SANH", "OUT");

        // Dong DENIED dau + lan thu ghi ALLOWED hong = 2. Khung ba khong duoc cham DB.
        verify(events, times(2)).saveAndFlush(any());
    }

    // --- match_score ------------------------------------------------------

    @Test
    @DisplayName("match_score ghi diem THAT ke ca khi rat thap — du lieu FAR/FRR")
    void match_score_la_diem_that() {
        aiTraVe(mat(MA_CU_DAN, 0.0123, 0.99));

        service.nhanDang(ANH, "khung.jpg", "CONG_CHINH", "IN");

        assertThat(daGhi().getMatchScore()).isEqualTo(0.0123f);
    }

    // --- nhieu mat trong mot khung ----------------------------------------

    @Test
    void nhieu_mat_trong_mot_khung_thi_moi_mat_mot_ket_qua() {
        aiTraVe(mat(MA_CU_DAN, 0.91, 0.99), mat(null, 0.0, 0.99));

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

    // --- tra ten cho MOI quyet dinh, nho bo dem ---------------------------
    //
    // Ban truoc CHI nhanh HOI_BAO_VE moi tra ten, vi so 2 luot goi mang moi giay sang
    // residence-service. Ly le dung, cach giai sai: nguoi duoc nhan ra sach di THANG vao
    // ALLOWED va khong bao gio sinh luot cho, nen nhat ky cua bao ve chi con mot cot UUID
    // cat ngan lap lai, con access_event cua dung nhung luot do deu ghi "KHONG XAC DINH".
    // Bo dem giu nguyen cai gia cu — MOT luot goi cho mot nguoi trong mot TTL — ma van co
    // ten o moi dong. Cac ca duoi day CO Y dung nhieu ma cu dan, nhieu cong va ca hai
    // chieu: dung chung mot hang so thi mutant bo residentId khoi khoa dem van song.

    @Test
    @DisplayName("ba khung ALLOWED lien tiep cua cung nguoi: tra ten DUNG MOT lan, ca ba deu co ten")
    void allowed_lien_tiep_chi_tra_ten_mot_lan() {
        aiTraVe(mat(MA_CU_DAN, 0.91, 0.99));
        residenceTraVe("Nguyen Van An", "A1-101", "ACTIVE");

        var k1 = service.nhanDang(ANH, "khung.jpg", "CONG_CHINH", "IN").get(0);
        var k2 = service.nhanDang(ANH, "khung.jpg", "CONG_CHINH", "IN").get(0);
        var k3 = service.nhanDang(ANH, "khung.jpg", "CONG_CHINH", "IN").get(0);

        // Mot nguoi dung 10 giay (20 khung) van chi la MOT luot goi mang, dung bang ban cu.
        verify(service, times(1)).traHoSoCuDan(anyString());
        assertThat(List.of(k1, k2, k3)).allSatisfy(r -> {
            assertThat(r.decision()).isEqualTo("ALLOWED");
            assertThat(r.subjectName()).isEqualTo("Nguyen Van An");
            assertThat(r.apartmentCode()).isEqualTo("A1-101");
            assertThat(r.residentStatus()).isEqualTo("ACTIVE");
        });
    }

    @Test
    @DisplayName("DENIED TU DONG cung mang ten — bao ve phai biet may vua chan ai")
    void denied_tu_dong_cung_co_ten() {
        aiTraVe(mat(MA_CU_DAN_HAI, 0.12, 0.99));
        residenceTraVe(MA_CU_DAN_HAI, "Tran Thi Binh", "B2-902", "ACTIVE");

        var kq = service.nhanDang(ANH, "khung.jpg", "CONG_HAM_XE", "OUT").get(0);

        assertThat(kq.decision()).isEqualTo("DENIED");
        assertThat(kq.subjectName()).isEqualTo("Tran Thi Binh");
        assertThat(daGhi().getSubjectName()).isEqualTo("Tran Thi Binh");
    }

    @Test
    @DisplayName("access_event cua luot ALLOWED TU DONG mang ten that, het KHONG XAC DINH")
    void access_event_tu_dong_mang_ten_that() {
        aiTraVe(mat(MA_CU_DAN, 0.84, 0.99));
        residenceTraVe("Nguyen Van An", "A1-101", "ACTIVE");

        service.nhanDang(ANH, "khung.jpg", "CONG_LE_TAN", "IN");

        AccessEvent su = daGhi();
        assertThat(su.getDecision()).isEqualTo("ALLOWED");
        assertThat(su.getSubjectName()).isEqualTo("Nguyen Van An");
        assertThat(su.getApartmentCode()).isEqualTo("A1-101");
    }

    @Test
    @DisplayName("hai nguoi trong mot khung: moi nguoi ho so cua minh, khong lan sang nhau")
    void moi_nguoi_mot_ho_so_rieng() {
        // Gan ten nguoi nay cho nguoi khac con nguy hiem hon han la khong co ten.
        aiTraVe(mat(MA_CU_DAN, 0.91, 0.99), mat(MA_CU_DAN_HAI, 0.12, 0.99));
        residenceTraVe(MA_CU_DAN, "Nguyen Van An", "A1-101", "ACTIVE");
        residenceTraVe(MA_CU_DAN_HAI, "Tran Thi Binh", "B2-902", "MOVED_OUT");

        var kq = service.nhanDang(ANH, "khung.jpg", "CONG_THANG_MAY", "IN");

        assertThat(kq.get(0).subjectName()).isEqualTo("Nguyen Van An");
        assertThat(kq.get(0).apartmentCode()).isEqualTo("A1-101");
        assertThat(kq.get(1).subjectName()).isEqualTo("Tran Thi Binh");
        assertThat(kq.get(1).apartmentCode()).isEqualTo("B2-902");
        assertThat(kq.get(1).residentStatus()).isEqualTo("MOVED_OUT");
        verify(service, times(1)).traHoSoCuDan(MA_CU_DAN);
        verify(service, times(1)).traHoSoCuDan(MA_CU_DAN_HAI);
    }

    @Test
    @DisplayName("muc dem het han TTL thi tra lai — doi can ho khong ket o ban cu mai")
    void dem_ho_so_het_han_thi_tra_lai() {
        aiTraVe(mat(MA_CU_DAN, 0.91, 0.99));
        residenceTraVe("Nguyen Van An", "A1-101", "ACTIVE");

        service.nhanDang(ANH, "khung.jpg", "CONG_BAC", "OUT");
        verify(service, times(1)).traHoSoCuDan(anyString());

        // TTL am -> cua so han nam o tuong lai, muc vua dem coi nhu da qua han.
        ReflectionTestUtils.setField(service, "ttlDemHoSoGiay", -1L);
        var kq = service.nhanDang(ANH, "khung.jpg", "CONG_BAC", "OUT").get(0);

        verify(service, times(2)).traHoSoCuDan(anyString());
        assertThat(kq.subjectName()).isEqualTo("Nguyen Van An");
    }

    @Test
    @DisplayName("residence chet: van ALLOWED, ten null, va khung sau VAN THU LAI")
    void residence_chet_thi_khung_sau_van_thu_lai() {
        // KHONG gia lap traHoSoCuDan: de no goi that vao cong khong ai nghe. Dem mot luot
        // tra HONG la bien loi thoang qua thanh loi dinh suot TTL — residence song lai roi
        // ma moi dong nhat ky van khuyet ten.
        aiTraVe(mat(MA_CU_DAN, 0.91, 0.99));

        var k1 = service.nhanDang(ANH, "khung.jpg", "CONG_SAU", "OUT").get(0);
        var k2 = service.nhanDang(ANH, "khung.jpg", "CONG_SAU", "OUT").get(0);

        assertThat(k1.decision()).isEqualTo("ALLOWED");   // tra ten hong khong lam hong luot quet
        assertThat(k1.subjectName()).isNull();
        assertThat(k2.decision()).isEqualTo("ALLOWED");
        assertThat(k2.subjectName()).isNull();
        verify(service, times(2)).traHoSoCuDan(anyString());
    }

    @Test
    @DisplayName("khong nhan ra ai thi KHONG goi tra ten — khong co gi de tra")
    void khong_nhan_ra_ai_thi_khong_goi_tra_ten() {
        aiTraVe(mat(null, 0.0, 0.99));

        var kq = service.nhanDang(ANH, "khung.jpg", "CONG_XE_MAY", "OUT").get(0);

        assertThat(kq.subjectName()).isNull();
        verify(service, never()).traHoSoCuDan(any());
        assertThat(daGhi().getSubjectName()).isEqualTo("KHONG XAC DINH");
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

    // --- "da dinh doat" thi thoi hoi, DENIED tu dong thi van phai hoi -----
    //
    // Ba ca duoi day tach bach dung mot cau hoi: dong FACE_SCAN gan day nao CHAN mot luot
    // cho moi. Chung gia lap ketQuaDaDinhDoat dung nhu truy van THAT tra ve cho tung ca —
    // ve truy van tra gi cho tung loai dong thi FaceDedupePersistenceTest chot tren
    // Postgres that. Moi ca mot cong khac nhau.

    @Test
    @DisplayName("DENIED TU DONG roi khung sau vao vung giua: VAN dung the hoi bao ve")
    void denied_tu_dong_roi_khung_sau_van_dung_the() {
        // Cu dan buoc toi, khung dau nhoe vi dang di -> 0.12 -> may tu choi. Ho dung yen
        // lai, khung sau cho 0.47. Chan ho o day la chan cung nguoi that 30 giay vi dung
        // mot khung hinh xau, ma bao ve khong he duoc hoi.
        doReturn(List.of(mat(MA_CU_DAN, 0.12, 0.99)))
                .doReturn(List.of(mat(MA_CU_DAN, 0.47, 0.99)))
                .when(service).goiAiNhanDang(any(), anyString());

        var khungNhoe = service.nhanDang(ANH, "khung.jpg", "CONG_MAT_TIEN", "IN").get(0);
        assertThat(khungNhoe.decision()).isEqualTo("DENIED");
        // Dong nay do MAY ghi -> operator_id null, va chinh cho do lam truy van
        // "da dinh doat" bo qua no (xem FaceDedupePersistenceTest).
        assertThat(daGhi().getOperatorId()).isNull();

        // ketQuaDaDinhDoat mac dinh tra rong — dung nhu truy van that tra cho mot dong
        // DENIED tu dong.
        var khungRo = service.nhanDang(ANH, "khung.jpg", "CONG_MAT_TIEN", "IN").get(0);

        assertThat(khungRo.decision()).isEqualTo("PENDING");
        assertThat(khungRo.pendingId()).isNotBlank();
        assertThat(dangCho()).hasSize(1);
    }

    @Test
    @DisplayName("bao ve bam Tu choi roi khung sau vao vung giua: KHONG dung the lai")
    void bao_ve_tu_choi_roi_thi_khong_dung_the_lai() {
        aiTraVe(mat(MA_CU_DAN, 0.47, 0.99));
        UUID baoVe = UUID.randomUUID();
        String p1 = quet("CONG_CHO", "OUT");
        service.xacNhan(UUID.fromString(p1), false, baoVe);
        // DENIED nhung CO operator_id: nguoi quyet, khong phai may -> da dinh doat.
        assertThat(daGhi().getOperatorId()).isEqualTo(baoVe);
        when(events.ketQuaDaDinhDoat(eq(MA_CU_DAN), eq("CONG_CHO"), eq("OUT"), any()))
                .thenReturn(Optional.of("DENIED"));

        var kq = service.nhanDang(ANH, "khung.jpg", "CONG_CHO", "OUT").get(0);

        assertThat(kq.decision()).isEqualTo("DENIED");
        assertThat(kq.pendingId()).isNull();
        assertThat(dangCho()).isEmpty();
    }

    @Test
    @DisplayName("ALLOWED TU DONG roi khung sau vao vung giua: KHONG dung the")
    void allowed_tu_dong_roi_thi_khong_dung_the() {
        // Khong co bao ve nao, nhung da cho vao roi thi luot di qua xong that.
        doReturn(List.of(mat(MA_CU_DAN, 0.91, 0.99)))
                .doReturn(List.of(mat(MA_CU_DAN, 0.47, 0.99)))
                .when(service).goiAiNhanDang(any(), anyString());

        var choVao = service.nhanDang(ANH, "khung.jpg", "CONG_LE_TAN", "IN").get(0);
        assertThat(choVao.decision()).isEqualTo("ALLOWED");
        assertThat(daGhi().getOperatorId()).isNull();
        when(events.ketQuaDaDinhDoat(eq(MA_CU_DAN), eq("CONG_LE_TAN"), eq("IN"), any()))
                .thenReturn(Optional.of("ALLOWED"));

        var khungSau = service.nhanDang(ANH, "khung.jpg", "CONG_LE_TAN", "IN").get(0);

        assertThat(khungSau.decision()).isEqualTo("ALLOWED");
        assertThat(khungSau.pendingId()).isNull();
        assertThat(dangCho()).isEmpty();
    }

    // --- gop khung hinh lien tiep vao MOT luot cho ------------------------
    //
    // Loi that: kiosk ban ~2 khung/giay va nhanh HOI_BAO_VE sinh mot UUID moi cho moi
    // khung, nen mot nguoi dung 10 giay lam ngap bang "Dang cho bao ve chot" bang 20 the
    // cua cung mot nguoi. Cac ca duoi day CO Y dung cong/chieu khac nhau: neu tat ca dung
    // chung mot hang so thi mutant bo gate (hay bo direction) khoi khoa gop van song.

    @Test
    @DisplayName("ba khung lien tiep cua cung nguoi/cong/chieu chi mo MOT luot cho")
    void ba_khung_lien_tiep_chi_mo_mot_luot_cho() {
        aiTraVe(mat(MA_CU_DAN, 0.47, 0.99));

        String p1 = quet("CONG_TAY", "IN");
        String p2 = quet("CONG_TAY", "IN");
        String p3 = quet("CONG_TAY", "IN");

        assertThat(p1).isNotBlank();
        assertThat(p2).isEqualTo(p1);
        assertThat(p3).isEqualTo(p1);
        // Giao dien khu trung theo pendingId -> mot id lap lai chi ra MOT the.
        assertThat(dangCho()).hasSize(1);
        verify(events, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("bao ve da chot roi thi khung sau tra lai quyet dinh do, khong mo the moi")
    void da_chot_roi_thi_khong_mo_luot_cho_moi() {
        aiTraVe(mat(MA_CU_DAN, 0.47, 0.99));
        // Nhat ky da co dong FACE_SCAN cua dung (ma, cong, chieu) trong cua so chong lap.
        // DENIED chu khong phai ALLOWED: quyet dinh phai doc tu nhat ky, khong duoc doan.
        when(events.ketQuaDaDinhDoat(eq(MA_CU_DAN), eq("CONG_XE_MAY"), eq("OUT"), any()))
                .thenReturn(Optional.of("DENIED"));

        var kq = service.nhanDang(ANH, "khung.jpg", "CONG_XE_MAY", "OUT").get(0);

        assertThat(kq.decision()).isEqualTo("DENIED");
        assertThat(kq.pendingId()).isNull();
        assertThat(dangCho()).isEmpty();
        // Bao ve da chot roi: khong ghi them dong nao nua.
        verify(events, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("chot xong roi quet lai: khong hien lai the, tra dung quyet dinh da chot")
    void chot_xong_thi_khung_sau_khong_hien_lai_the() {
        aiTraVe(mat(MA_CU_DAN, 0.47, 0.99));
        String p1 = quet("CONG_SANH", "IN");
        service.xacNhan(UUID.fromString(p1), true, UUID.randomUUID());
        // Luot chot vua ghi mot dong ALLOWED vao nhat ky.
        when(events.ketQuaDaDinhDoat(eq(MA_CU_DAN), eq("CONG_SANH"), eq("IN"), any()))
                .thenReturn(Optional.of("ALLOWED"));

        var kq = service.nhanDang(ANH, "khung.jpg", "CONG_SANH", "IN").get(0);

        assertThat(kq.decision()).isEqualTo("ALLOWED");
        assertThat(kq.pendingId()).isNull();
        assertThat(dangCho()).isEmpty();
        verify(events, times(1)).saveAndFlush(any());   // chi dong cua luot chot
    }

    @Test
    @DisplayName("chot xong roi quet lai van KHONG lam pendingId cu song lai: chot lan hai 404")
    void dung_lai_pendingId_khong_pha_quy_tac_dung_mot_lan() {
        aiTraVe(mat(MA_CU_DAN, 0.47, 0.99));
        String p1 = quet("CONG_HONG", "IN");
        assertThat(quet("CONG_HONG", "IN")).isEqualTo(p1);   // khung sau dung lai dung id do
        UUID pendingId = UUID.fromString(p1);
        service.xacNhan(pendingId, true, UUID.randomUUID());

        assertThatThrownBy(() -> service.xacNhan(pendingId, true, UUID.randomUUID()))
                .isInstanceOf(AccessApiException.class);
    }

    @Test
    @DisplayName("khac CONG thi van la hai luot cho rieng — hai lan ra vao that")
    void khac_cong_thi_hai_luot_cho_rieng() {
        aiTraVe(mat(MA_CU_DAN, 0.47, 0.99));

        String pBac = quet("CONG_BAC", "OUT");
        String pNam = quet("CONG_NAM", "OUT");   // cung nguoi, cung chieu, KHAC cong

        assertThat(pNam).isNotEqualTo(pBac);
        assertThat(dangCho()).hasSize(2);
    }

    @Test
    @DisplayName("khac CHIEU thi van la hai luot cho rieng — vao va ra la hai su kien")
    void khac_chieu_thi_hai_luot_cho_rieng() {
        aiTraVe(mat(MA_CU_DAN, 0.47, 0.99));

        String pVao = quet("CONG_HAM_XE", "IN");
        String pRa = quet("CONG_HAM_XE", "OUT");   // cung nguoi, cung cong, KHAC chieu

        assertThat(pRa).isNotEqualTo(pVao);
        assertThat(dangCho()).hasSize(2);
    }

    @Test
    @DisplayName("luot cho het han TTL thi khung sau mo luot moi, khong dung lai xac chet")
    void luot_cho_het_han_thi_mo_luot_moi() {
        aiTraVe(mat(MA_CU_DAN, 0.47, 0.99));
        String cu = quet("CONG_SAU", "OUT");

        // TTL am -> cua so han nam o tuong lai, muc vua tao coi nhu da qua han.
        ReflectionTestUtils.setField(service, "ttlChoXacNhanGiay", -1L);
        String moi = quet("CONG_SAU", "OUT");

        assertThat(moi).isNotEqualTo(cu);
    }

    @Test
    @DisplayName("hai nguoi khac nhau cung cong cung chieu thi moi nguoi mot the")
    void hai_nguoi_khac_nhau_thi_hai_the() {
        String maKhac = "a1b2c3d4-0000-0000-0000-000000000002";
        aiTraVe(mat(MA_CU_DAN, 0.47, 0.99), mat(maKhac, 0.44, 0.99));

        var kq = service.nhanDang(ANH, "khung.jpg", "CONG_THANG_MAY", "IN");

        assertThat(kq.get(0).pendingId()).isNotEqualTo(kq.get(1).pendingId());
        assertThat(dangCho()).hasSize(2);
    }

    @Test
    @DisplayName("dung lai luot cho thi KHONG tra ten lai, nhung ten van con")
    void dung_lai_luot_cho_thi_khong_tra_ten_lai() {
        // Tra roi vut di la 2 luot goi mang moi giay sang residence-service suot thoi
        // gian mot nguoi dung truoc camera.
        aiTraVe(mat(MA_CU_DAN, 0.47, 0.99));
        residenceTraVe("Nguyen Van An", "A1-101", "ACTIVE");

        var k1 = service.nhanDang(ANH, "khung.jpg", "CONG_TIEN_SANH", "IN").get(0);
        var k2 = service.nhanDang(ANH, "khung.jpg", "CONG_TIEN_SANH", "IN").get(0);
        var k3 = service.nhanDang(ANH, "khung.jpg", "CONG_TIEN_SANH", "IN").get(0);

        verify(service, times(1)).traHoSoCuDan(anyString());
        // Khung sau van co du ten: doc tu muc cho da luu, khong phai tra lai.
        assertThat(k1.subjectName()).isEqualTo("Nguyen Van An");
        assertThat(k2.subjectName()).isEqualTo("Nguyen Van An");
        assertThat(k3.subjectName()).isEqualTo("Nguyen Van An");
        assertThat(k3.apartmentCode()).isEqualTo("A1-101");
        assertThat(k3.residentStatus()).isEqualTo("ACTIVE");
    }

    @Test
    @DisplayName("the mo ra voi ho so nao thi giu ho so do: man hinh bao ve va dong nhat ky khop nhau")
    void the_giu_ho_so_cua_luc_mo_the() {
        // Khung dau roi dung luc residence-service chet -> the mo ra khong co ten. Residence
        // song lai o khung sau, va bay gio bo dem co ten — nhung THE VAN KHONG TEN, vi ten
        // ghi vao nhat ky luc chot duoc doc tu muc cho. Lay ten moi de hien man hinh la de
        // bao ve doc mot ten trong khi nhat ky ghi mot ten khac.
        aiTraVe(mat(MA_CU_DAN, 0.47, 0.99));
        String p1 = quet("CONG_TAY", "IN");                     // chua gia lap -> tra truot
        residenceTraVe("Nguyen Van An", "A1-101", "ACTIVE");    // residence song lai

        var khungSau = service.nhanDang(ANH, "khung.jpg", "CONG_TAY", "IN").get(0);

        assertThat(khungSau.pendingId()).isEqualTo(p1);   // van la the cu
        assertThat(khungSau.subjectName()).isNull();
        var chot = service.xacNhan(UUID.fromString(p1), true, UUID.randomUUID());
        assertThat(chot.subjectName()).isNull();
        assertThat(daGhi().getSubjectName()).isEqualTo("KHONG XAC DINH");
    }

    @Test
    @DisplayName("tam khung bay cung luc van chi mo MOT luot cho")
    void nhieu_khung_song_song_van_mot_luot_cho() throws Exception {
        // "Tim roi tao neu chua co" la HAI thao tac: tren mot ConcurrentHashMap thuong,
        // hai khung gan nhau van cung thay "chua co" va cung mo mot luot. Diem noi tiep
        // hoa la compute() tren chi muc phu — test nay la thu do no.
        aiTraVe(mat(MA_CU_DAN, 0.47, 0.99));
        int soLuong = 8;
        CountDownLatch batDau = new CountDownLatch(1);
        CountDownLatch xong = new CountDownLatch(soLuong);
        ConcurrentLinkedQueue<String> thuDuoc = new ConcurrentLinkedQueue<>();
        ExecutorService boBom = Executors.newFixedThreadPool(soLuong);
        try {
            for (int i = 0; i < soLuong; i++) {
                boBom.submit(() -> {
                    try {
                        batDau.await();
                        thuDuoc.add(quet("CONG_DONG_NGUOI", "IN"));
                    } catch (Exception e) {
                        // Nuot de assert duoi day bao loi that: thieu mot id la thay ngay.
                    } finally {
                        xong.countDown();
                    }
                });
            }
            batDau.countDown();
            assertThat(xong.await(10, TimeUnit.SECONDS)).isTrue();
        } finally {
            boBom.shutdownNow();
        }

        assertThat(thuDuoc).hasSize(soLuong);
        assertThat(thuDuoc).containsOnly(thuDuoc.peek());
        assertThat(dangCho()).hasSize(1);
    }

    @Test
    @DisplayName("dung lai luot cho thi GIU NGUYEN diem cua khung dau — anh bao ve nhin la anh do")
    void dung_lai_thi_giu_nguyen_diem_cua_khung_dau() {
        // Khung 1: 0.47. Khung 2: 0.52 — van vung giua, nhung la mot khoanh khac khac.
        doReturn(List.of(mat(MA_CU_DAN, 0.47, 0.99)))
                .doReturn(List.of(mat(MA_CU_DAN, 0.52, 0.91)))
                .when(service).goiAiNhanDang(any(), anyString());

        String p1 = quet("CONG_BAO_VE", "IN");
        assertThat(quet("CONG_BAO_VE", "IN")).isEqualTo(p1);
        var kq = service.xacNhan(UUID.fromString(p1), true, UUID.randomUUID());

        // Nhat ky va man hinh deu phai mang diem cua khung DA SINH RA luot cho nay.
        assertThat(kq.similarity()).isEqualTo(0.47);
        assertThat(kq.liveness()).isEqualTo(0.99);
        assertThat(daGhi().getMatchScore()).isEqualTo(0.47f);
    }

    @Test
    void denied_tu_dong_goi_canh_bao_voi_dung_event_da_ghi() {
        when(events.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        aiTraVe(mat(null, 0.0, 0.99));

        service.nhanDang(ANH, "khung.jpg", "CONG_CHINH", "IN");

        verify(alerts).tuEventAnToan(argThat(e -> "DENIED".equals(e.getDecision())
                && AccessEvent.IDENTIFIER_UNKNOWN.equals(e.getIdentifier())));
    }

    @Test
    void bao_ve_tu_choi_van_qua_canh_bao_classifier_tu_bo_qua() {
        when(events.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        aiTraVe(mat(MA_CU_DAN, 0.47, 0.99));
        String pendingId = service.nhanDang(ANH, "khung.jpg", "CONG_CHINH", "IN").get(0).pendingId();

        service.xacNhan(UUID.fromString(pendingId), false, UUID.randomUUID());

        // Moi dong ghi deu qua tuEventAnToan; AlertClassifier moi la noi bo qua quyet dinh cua bao ve.
        verify(alerts).tuEventAnToan(argThat(e -> e.getOperatorId() != null && "DENIED".equals(e.getDecision())));
    }

    // --- mo cua tu dong (spec 2026-10-18) ---------------------------------

    @Test
    void allowed_ghi_dong_moi_thi_phat_LuotDuocVao_mot_lan_cho_ca_luot() {
        aiTraVe(mat(MA_CU_DAN, 0.91, 0.99));

        service.nhanDang(ANH, "khung.jpg", "SANH_A", "IN");
        service.nhanDang(ANH, "khung.jpg", "SANH_A", "IN");

        verify(publisher, times(1)).publishEvent(new LuotDuocVao("SANH_A", "IN"));
    }

    @Test
    void denied_va_pending_khong_phat_LuotDuocVao() {
        aiTraVe(mat(null, 0.10, 0.99), mat(MA_CU_DAN, 0.45, 0.99));

        service.nhanDang(ANH, "khung.jpg", "SANH_A", "IN");

        verify(publisher, never()).publishEvent(any(LuotDuocVao.class));
    }

    @Test
    void bao_ve_cho_vao_thi_phat_LuotDuocVao_chan_thi_khong() {
        aiTraVe(mat(MA_CU_DAN, 0.45, 0.99));
        String choVao = quet("SANH_A", "IN");
        service.xacNhan(UUID.fromString(choVao), true, UUID.randomUUID());
        verify(publisher, times(1)).publishEvent(new LuotDuocVao("SANH_A", "IN"));

        aiTraVe(mat(MA_CU_DAN_HAI, 0.45, 0.99));
        String chan = quet("SANH_B", "IN");
        service.xacNhan(UUID.fromString(chan), false, UUID.randomUUID());
        verify(publisher, never()).publishEvent(new LuotDuocVao("SANH_B", "IN"));
    }
}
