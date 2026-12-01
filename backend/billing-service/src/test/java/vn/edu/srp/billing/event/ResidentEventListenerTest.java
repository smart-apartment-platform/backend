package vn.edu.srp.billing.event;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.mockito.ArgumentCaptor;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import vn.edu.srp.billing.entity.ResidentRead;
import vn.edu.srp.billing.repository.ResidentReadRepository;

class ResidentEventListenerTest {

    ResidentReadRepository repo = mock(ResidentReadRepository.class);
    ResidentEventListener listener = new ResidentEventListener(repo, new ObjectMapper());

    String event(String eventType, String userId, String apartmentCode, String status) {
        return """
               {"eventType":"%s","data":{"residentId":"%s","userId":%s,
                "fullName":"Nguyen Van A","apartmentCode":"%s","status":"%s"}}
               """.formatted(eventType, UUID.randomUUID(), userId == null ? "null" : "\"" + userId + "\"",
                             apartmentCode, status);
    }

    @Test
    @DisplayName("resident.registered -> luu ban doc cuc bo")
    void registered_savesLocalRead() {
        UUID userId = UUID.randomUUID();
        when(repo.findById(userId)).thenReturn(Optional.empty());

        listener.onMessage(event("resident.registered", userId.toString(), "A1-101", "ACTIVE"));

        ArgumentCaptor<ResidentRead> captor = ArgumentCaptor.forClass(ResidentRead.class);
        verify(repo).save(captor.capture());
        assertThat(captor.getValue().getApartmentCode()).isEqualTo("A1-101");
        assertThat(captor.getValue().getUserId()).isEqualTo(userId);
    }

    @Test
    @DisplayName("resident.updated doi can ho -> cap nhat ban ghi da co")
    void apartmentChanged_updatesExisting() {
        UUID userId = UUID.randomUUID();
        ResidentRead existing = new ResidentRead(userId, UUID.randomUUID(), "A1-101", "Nguyen Van A", "ACTIVE");
        when(repo.findById(userId)).thenReturn(Optional.of(existing));

        listener.onMessage(event("resident.updated", userId.toString(), "B2-202", "ACTIVE"));

        assertThat(existing.getApartmentCode()).isEqualTo("B2-202");
        verify(repo).save(existing);
    }

    @Test
    @DisplayName("resident.deleted -> xoa ban doc cuc bo")
    void deleted_removesLocalRead() {
        UUID userId = UUID.randomUUID();
        when(repo.existsById(userId)).thenReturn(true);

        listener.onMessage(event("resident.deleted", userId.toString(), "A1-101", "MOVED_OUT"));

        verify(repo).deleteById(userId);
        verify(repo, never()).save(any());
    }

    @Test
    @DisplayName("su kien khong co userId (ho so tao tay) -> bo qua, khong vo consumer")
    void missingUserId_isSkipped() {
        listener.onMessage(event("resident.registered", null, "A1-101", "ACTIVE"));

        verify(repo, never()).save(any());
        verify(repo, never()).deleteById(any());
    }

    @Test
    @DisplayName("resident.email_changed (khong co apartmentCode) -> khong ghi de can ho thanh rong")
    void emailChanged_doesNotWipeApartment() {
        UUID userId = UUID.randomUUID();
        ResidentRead existing = new ResidentRead(userId, UUID.randomUUID(), "A1-502", "Nguyen Van A", "ACTIVE");
        when(repo.findById(userId)).thenReturn(Optional.of(existing));

        listener.onMessage("""
                {"eventType":"resident.email_changed","data":{"residentId":"%s","userId":"%s","email":"a@b.vn"}}
                """.formatted(UUID.randomUUID(), userId));

        assertThat(existing.getApartmentCode()).isEqualTo("A1-502");
        assertThat(existing.getFullName()).isEqualTo("Nguyen Van A");
        verify(repo, never()).save(any());
    }

    @Test
    @DisplayName("message rac -> nuot loi, khong nem ra chan consumer group")
    void garbageMessage_doesNotThrow() {
        assertThatCode(() -> listener.onMessage("{khong-phai-json"))
                .doesNotThrowAnyException();

        verify(repo, never()).save(any());
    }
}
