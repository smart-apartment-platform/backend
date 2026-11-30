package vn.edu.srp.access.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.util.Optional;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import vn.edu.srp.access.exception.AccessApiException;
import vn.edu.srp.access.dto.AccessDto;
import vn.edu.srp.access.entity.AccessEvent;
import vn.edu.srp.access.repository.AccessEventRepository;
import vn.edu.srp.access.repository.BillingOverdueReadRepository;
import vn.edu.srp.access.entity.SecurityCamera;
import vn.edu.srp.access.repository.SecurityCameraRepository;
import vn.edu.srp.access.repository.SecurityIncidentRepository;

@ExtendWith(MockitoExtension.class)
class AccessSecurityServiceTest {
    @Mock AccessEventRepository events;
    @Mock SecurityIncidentRepository incidents;
    @Mock SecurityCameraRepository cameras;
    @Mock BillingOverdueReadRepository overdueInvoices;
    @Mock AlertService alerts;
    @InjectMocks AccessSecurityService service;

    @Test
    void createCameraNormalizesValuesAndPersists() {
        when(cameras.existsByNameIgnoreCase("Cam Sảnh A")).thenReturn(false);
        when(cameras.existsByIpAddress("192.168.1.10")).thenReturn(false);
        when(cameras.save(any(SecurityCamera.class))).thenAnswer(invocation -> invocation.getArgument(0));

        AccessDto.CameraResponse result = service.createCamera(new AccessDto.CameraRequest(
                " Cam Sảnh A ", " Sảnh A ", "online", "192.168.1.10", "1080p", " Hikvision ", null));

        assertThat(result.name()).isEqualTo("Cam Sảnh A");
        assertThat(result.status()).isEqualTo("ONLINE");
        assertThat(result.resolution()).isEqualTo("1080P");
        assertThat(result.brand()).isEqualTo("Hikvision");
        verify(cameras).save(any(SecurityCamera.class));
    }

    @Test
    void duplicateCameraNameIsRejected() {
        when(cameras.existsByNameIgnoreCase("Cam Sảnh A")).thenReturn(true);

        assertThatThrownBy(() -> service.createCamera(new AccessDto.CameraRequest(
                "Cam Sảnh A", "Sảnh A", "ONLINE", "192.168.1.10", "1080p", "Hikvision", null)))
                .isInstanceOf(AccessApiException.class)
                .hasMessage("tên camera đã tồn tại");
        verify(cameras, never()).save(any(SecurityCamera.class));
    }

    @Test
    void updateCameraAllowsSameValuesButRejectsUnknownCamera() {
        UUID id = UUID.randomUUID();
        SecurityCamera existing = new SecurityCamera("Cam Sảnh A", "Sảnh A", "ONLINE",
                "192.168.1.10", "1080P", "Hikvision", null);
        when(cameras.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.updateCamera(id, new AccessDto.CameraRequest(
                "Cam Sảnh A", "Sảnh A", "ONLINE", "192.168.1.10", "1080p", "Hikvision", null)))
                .isInstanceOf(AccessApiException.class)
                .hasMessage("không tìm thấy camera");

        assertThat(existing.getStatus()).isEqualTo("ONLINE");
        verify(cameras, never()).save(any(SecurityCamera.class));
    }

    @Test
    void invalidCameraStatusIsRejectedBeforeDatabaseAccess() {
        assertThatThrownBy(() -> service.createCamera(new AccessDto.CameraRequest(
                "Cam Sảnh A", "Sảnh A", "UNKNOWN", "192.168.1.10", "1080p", "Hikvision", null)))
                .isInstanceOf(AccessApiException.class)
                .hasMessage("trạng thái camera không hợp lệ");
        verify(cameras, never()).existsByNameIgnoreCase(any(String.class));
    }

    // --- accessMethod do client gui khong duoc gia mao phuong thuc do may ghi ---

    /** Dung cho cac ca khong can goi mang xac minh (khong phai RESIDENT/VEHICLE). */
    private static AccessDto.VerifyRequest yeuCau(String accessMethod) {
        return new AccessDto.VerifyRequest("OTHER", "Nguyen Van A", "ID-1", "A-101",
                accessMethod, "IN", "ALLOWED", null);
    }

    @Test
    @DisplayName("client khong tu tao duoc dong FACE_SCAN: match_score se NULL, lam hong du lieu FAR/FRR")
    void faceScanDoClientGuiBiTuChoi() {
        assertThatThrownBy(() -> service.verify(yeuCau("FACE_SCAN"), UUID.randomUUID()))
                .isInstanceOf(AccessApiException.class)
                .hasMessage("phương thức ra vào này chỉ hệ thống được ghi");
        verify(events, never()).save(any(AccessEvent.class));
    }

    @Test
    @DisplayName("chan theo gia tri DA chuan hoa, khong phai chuoi tho")
    void faceScanVietThuongCungBiTuChoi() {
        assertThatThrownBy(() -> service.verify(yeuCau("  face_scan  "), UUID.randomUUID()))
                .isInstanceOf(AccessApiException.class);
        verify(events, never()).save(any(AccessEvent.class));
    }

    @Test
    @DisplayName("GATE_SCAN gia mao se chiem mat o cua ma khach trong index 'mot ma mot lan'")
    void gateScanDoClientGuiBiTuChoi() {
        assertThatThrownBy(() -> service.verify(yeuCau("GATE_SCAN"), UUID.randomUUID()))
                .isInstanceOf(AccessApiException.class);
        verify(events, never()).save(any(AccessEvent.class));
    }

    @Test
    @DisplayName("khach tham khong con xac minh go tay: phai quet ma o tab Khach tham (lat 4)")
    void xacMinhTayKhachThamBiTuChoi() {
        AccessDto.VerifyRequest yeuCau = new AccessDto.VerifyRequest(" visitor ", "Nguyen Van A", "SRP-ABCD1234",
                "A-101", "MANUAL", "IN", "ALLOWED", null);

        assertThatThrownBy(() -> service.verify(yeuCau, UUID.randomUUID()))
                .isInstanceOf(AccessApiException.class)
                .hasMessage("khach tham dung quet ma tai tab Khach tham")
                .satisfies(loi -> assertThat(((AccessApiException) loi).getStatus())
                        .isEqualTo(HttpStatus.BAD_REQUEST));
        verify(events, never()).save(any(AccessEvent.class));
    }

    @Test
    @DisplayName("shipper khong con xac minh ma tay: hang ghi nhan o tab Giao hang (lat 3)")
    void xacMinhTayShipperBiTuChoiTruocMoiKiemTraKhac() {
        // decision/direction sai co chu dich: SHIPPER phai bi chan truoc ca cac kiem tra do
        AccessDto.VerifyRequest yeuCau = new AccessDto.VerifyRequest(" shipper ", "Shopee Express", "DLV-ABCD1234",
                "A-101", "MANUAL", "SIDEWAYS", "MAYBE", null);

        assertThatThrownBy(() -> service.verify(yeuCau, UUID.randomUUID()))
                .isInstanceOf(AccessApiException.class)
                .hasMessage("hang shipper ghi nhan o tab Giao hang")
                .satisfies(loi -> assertThat(((AccessApiException) loi).getStatus())
                        .isEqualTo(HttpStatus.BAD_REQUEST));
        verify(events, never()).save(any(AccessEvent.class));
    }

    @Test
    void phuongThucThuongVanGhiBinhThuong() {
        when(events.save(any(AccessEvent.class))).thenAnswer(i -> i.getArgument(0));

        service.verify(yeuCau("manual"), UUID.randomUUID());

        ArgumentCaptor<AccessEvent> bat = ArgumentCaptor.forClass(AccessEvent.class);
        verify(events).save(bat.capture());
        assertThat(bat.getValue().getAccessMethod()).isEqualTo("MANUAL");
    }

    @Test
    void assistantReportsRecentDeniedEvents() {
        when(events.findTop100ByOrderByOccurredAtDesc()).thenReturn(List.of(
                new AccessEvent("RESIDENT", "Nguyen Van A", "012345678901", "A1-101",
                        "ID_CARD", "IN", "DENIED", "CCCD không khớp", UUID.randomUUID())));

        AccessDto.AssistantResponse result = service.assistant(
                new AccessDto.AssistantRequest("Có bao nhiêu lượt bị từ chối?"));

        assertThat(result.answer()).contains("có 1 lượt bị từ chối");
    }

    @Test
    void verifyBienSoTuChoiGoiCanhBaoTrongCungTransaction() {
        AccessSecurityService spyService = spy(service);
        doReturn(List.of()).when(spyService).vehicleLookup("51H-99999");
        when(events.save(any(AccessEvent.class))).thenAnswer(inv -> inv.getArgument(0));

        spyService.verify(new AccessDto.VerifyRequest("VEHICLE", "", "51H-99999", "", "MANUAL", "IN",
                "ALLOWED", ""), UUID.randomUUID());

        verify(alerts).tuEvent(argThat(e -> "DENIED".equals(e.getDecision()) && "VEHICLE".equals(e.getSubjectType())));
    }

    @Test
    @DisplayName("xe vao bi tu choi neu can ho co hoa don qua han tu billing read model")
    void xeVaoBiChanKhiCongNoQuaHan() {
        AccessSecurityService spyService = spy(service);
        AccessDto.VehicleLookup xe = new AccessDto.VehicleLookup(UUID.randomUUID(), "51H-99999", "CAR",
                "Toyota", "Den", "Nguyen Van A", "A1-101", "APPROVED", java.time.Instant.now(), "WHITE");
        doReturn(List.of(xe)).when(spyService).vehicleLookup("51H-99999");
        when(overdueInvoices.existsByApartmentCode("A1-101")).thenReturn(true);
        when(events.save(any(AccessEvent.class))).thenAnswer(invocation -> invocation.getArgument(0));

        AccessDto.AccessEventResponse result = spyService.verify(new AccessDto.VerifyRequest(
                "VEHICLE", "", "51H-99999", "", "MANUAL", "IN", "ALLOWED", ""), UUID.randomUUID());

        assertThat(result.decision()).isEqualTo("DENIED");
        assertThat(result.note()).contains("hóa đơn quá hạn");
        verify(overdueInvoices).existsByApartmentCode("A1-101");
    }

    @Test
    @DisplayName("xe ra van duoc phep khi dang no de khong nhot xe trong toa")
    void xeRaVanDuocPhepKhiCongNoQuaHan() {
        AccessSecurityService spyService = spy(service);
        AccessDto.VehicleLookup xe = new AccessDto.VehicleLookup(UUID.randomUUID(), "51H-99999", "CAR",
                "Toyota", "Den", "Nguyen Van A", "A1-101", "APPROVED", java.time.Instant.now(), "WHITE");
        doReturn(List.of(xe)).when(spyService).vehicleLookup("51H-99999");
        when(events.save(any(AccessEvent.class))).thenAnswer(invocation -> invocation.getArgument(0));

        AccessDto.AccessEventResponse result = spyService.verify(new AccessDto.VerifyRequest(
                "VEHICLE", "", "51H-99999", "", "MANUAL", "OUT", "ALLOWED", ""), UUID.randomUUID());

        assertThat(result.decision()).isEqualTo("ALLOWED");
        verify(overdueInvoices, never()).existsByApartmentCode(any());
    }
}
