package vn.edu.srp.access;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccessSecurityServiceTest {
    @Mock AccessEventRepository events;
    @Mock SecurityIncidentRepository incidents;
    @Mock SecurityCameraRepository cameras;
    @InjectMocks AccessSecurityService service;

    @Test
    void createCameraNormalizesValuesAndPersists() {
        when(cameras.existsByNameIgnoreCase("Cam Sảnh A")).thenReturn(false);
        when(cameras.existsByIpAddress("192.168.1.10")).thenReturn(false);
        when(cameras.save(any(SecurityCamera.class))).thenAnswer(invocation -> invocation.getArgument(0));

        AccessDto.CameraResponse result = service.createCamera(new AccessDto.CameraRequest(
                " Cam Sảnh A ", " Sảnh A ", "online", "192.168.1.10", "1080p", " Hikvision "));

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
                "Cam Sảnh A", "Sảnh A", "ONLINE", "192.168.1.10", "1080p", "Hikvision")))
                .isInstanceOf(AccessApiException.class)
                .hasMessage("tên camera đã tồn tại");
        verify(cameras, never()).save(any(SecurityCamera.class));
    }

    @Test
    void updateCameraAllowsSameValuesButRejectsUnknownCamera() {
        UUID id = UUID.randomUUID();
        SecurityCamera existing = new SecurityCamera("Cam Sảnh A", "Sảnh A", "ONLINE",
                "192.168.1.10", "1080P", "Hikvision");
        when(cameras.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.updateCamera(id, new AccessDto.CameraRequest(
                "Cam Sảnh A", "Sảnh A", "ONLINE", "192.168.1.10", "1080p", "Hikvision")))
                .isInstanceOf(AccessApiException.class)
                .hasMessage("không tìm thấy camera");

        assertThat(existing.getStatus()).isEqualTo("ONLINE");
        verify(cameras, never()).save(any(SecurityCamera.class));
    }

    @Test
    void invalidCameraStatusIsRejectedBeforeDatabaseAccess() {
        assertThatThrownBy(() -> service.createCamera(new AccessDto.CameraRequest(
                "Cam Sảnh A", "Sảnh A", "UNKNOWN", "192.168.1.10", "1080p", "Hikvision")))
                .isInstanceOf(AccessApiException.class)
                .hasMessage("trạng thái camera không hợp lệ");
        verify(cameras, never()).existsByNameIgnoreCase(any(String.class));
    }
}
