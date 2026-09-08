package vn.edu.srp.billing;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.mockito.ArgumentCaptor;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ResidentEventListenerTest {

    ResidentReadRepository repo = mock(ResidentReadRepository.class);
    ResidentEventListener listener = new ResidentEventListener(repo, new ObjectMapper());

    String suKien(String eventType, String userId, String apartmentCode, String status) {
        return """
               {"eventType":"%s","data":{"residentId":"%s","userId":%s,
                "fullName":"Nguyen Van A","apartmentCode":"%s","status":"%s"}}
               """.formatted(eventType, UUID.randomUUID(), userId == null ? "null" : "\"" + userId + "\"",
                             apartmentCode, status);
    }

    @Test
    @DisplayName("resident.registered -> luu ban doc cuc bo")
    void dang_ky_thi_luu() {
        UUID userId = UUID.randomUUID();
        when(repo.findById(userId)).thenReturn(Optional.empty());

        listener.onMessage(suKien("resident.registered", userId.toString(), "A1-101", "ACTIVE"));

        ArgumentCaptor<ResidentRead> captor = ArgumentCaptor.forClass(ResidentRead.class);
        verify(repo).save(captor.capture());
        assertThat(captor.getValue().getApartmentCode()).isEqualTo("A1-101");
        assertThat(captor.getValue().getUserId()).isEqualTo(userId);
    }

    @Test
    @DisplayName("resident.updated doi can ho -> cap nhat ban ghi da co")
    void doi_can_ho_thi_cap_nhat() {
        UUID userId = UUID.randomUUID();
        ResidentRead cu = new ResidentRead(userId, UUID.randomUUID(), "A1-101", "Nguyen Van A", "ACTIVE");
        when(repo.findById(userId)).thenReturn(Optional.of(cu));

        listener.onMessage(suKien("resident.updated", userId.toString(), "B2-202", "ACTIVE"));

        assertThat(cu.getApartmentCode()).isEqualTo("B2-202");
        verify(repo).save(cu);
    }

    @Test
    @DisplayName("resident.deleted -> xoa ban doc cuc bo")
    void xoa_thi_xoa() {
        UUID userId = UUID.randomUUID();
        when(repo.existsById(userId)).thenReturn(true);

        listener.onMessage(suKien("resident.deleted", userId.toString(), "A1-101", "MOVED_OUT"));

        verify(repo).deleteById(userId);
        verify(repo, never()).save(any());
    }

    @Test
    @DisplayName("su kien khong co userId (ho so tao tay) -> bo qua, khong vo consumer")
    void khong_co_userId_thi_bo_qua() {
        listener.onMessage(suKien("resident.registered", null, "A1-101", "ACTIVE"));

        verify(repo, never()).save(any());
        verify(repo, never()).deleteById(any());
    }

    @Test
    @DisplayName("message rac -> nuot loi, khong nem ra chan consumer group")
    void message_rac_khong_nem() {
        assertThatCode(() -> listener.onMessage("{khong-phai-json"))
                .doesNotThrowAnyException();

        verify(repo, never()).save(any());
    }
}
