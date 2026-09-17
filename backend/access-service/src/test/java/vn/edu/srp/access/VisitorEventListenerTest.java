package vn.edu.srp.access;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Cung khuon ApartmentEventListenerTest ben billing-service. */
class VisitorEventListenerTest {

    VisitorReadRepository repo = mock(VisitorReadRepository.class);
    VisitorEventListener listener = new VisitorEventListener(repo,
            new com.fasterxml.jackson.databind.ObjectMapper());

    @Test
    @DisplayName("visitor.invited: tao moi visitor_read")
    void invited_createsNew() {
        when(repo.findById("A7K2M9QX3RTV")).thenReturn(Optional.empty());
        String msg = """
            {"eventType":"visitor.invited","aggregateId":"x","schemaVersion":1,
             "data":{"code":"A7K2M9QX3RTV","fullName":"Nguyen Van Khach","apartmentCode":"A1-101",
                     "plateNumber":"29A-123.45","validFrom":"2026-09-11T08:00:00Z",
                     "validTo":"2026-09-11T17:00:00Z"}}
            """;

        listener.onMessage(msg);

        verify(repo).save(argThat(v ->
                v.getCode().equals("A7K2M9QX3RTV")
                        && v.getFullName().equals("Nguyen Van Khach")
                        && v.getApartmentCode().equals("A1-101")
                        && v.getPlateNumber().equals("29A-123.45")
                        && v.getValidFrom().equals(Instant.parse("2026-09-11T08:00:00Z"))
                        && v.getValidTo().equals(Instant.parse("2026-09-11T17:00:00Z"))
                        && !v.isCancelled()));
    }

    @Test
    @DisplayName("visitor.invited hai lan cung ma: cap nhat, khong nhan doi (Kafka at-least-once)")
    void invited_sameCodeTwice_updatesWithoutDuplicating() {
        VisitorRead existing = new VisitorRead("A7K2M9QX3RTV", "Ten Cu", "A1-101", null,
                Instant.parse("2026-09-11T08:00:00Z"), Instant.parse("2026-09-11T17:00:00Z"));
        when(repo.findById("A7K2M9QX3RTV")).thenReturn(Optional.of(existing));
        String msg = """
            {"eventType":"visitor.invited","data":{"code":"A7K2M9QX3RTV","fullName":"Nguyen Van Khach",
                     "apartmentCode":"A1-101","plateNumber":"29A-123.45",
                     "validFrom":"2026-09-11T08:00:00Z","validTo":"2026-09-11T17:00:00Z"}}
            """;

        listener.onMessage(msg);

        assertThat(existing.getFullName()).isEqualTo("Nguyen Van Khach");
        assertThat(existing.getPlateNumber()).isEqualTo("29A-123.45");
        verify(repo).save(existing);
        verify(repo, never()).save(argThat(v -> v != existing));
    }

    @Test
    @DisplayName("visitor.cancelled: dat da_huy=true, khong xoa hang")
    void cancelled_setsCancelledFlagWithoutDeleting() {
        VisitorRead existing = new VisitorRead("A7K2M9QX3RTV", "Nguyen Van Khach", "A1-101", null,
                Instant.parse("2026-09-11T08:00:00Z"), Instant.parse("2026-09-11T17:00:00Z"));
        when(repo.findById("A7K2M9QX3RTV")).thenReturn(Optional.of(existing));
        String msg = """
            {"eventType":"visitor.cancelled","data":{"code":"A7K2M9QX3RTV","fullName":"Nguyen Van Khach",
                     "apartmentCode":"A1-101","plateNumber":null,
                     "validFrom":"2026-09-11T08:00:00Z","validTo":"2026-09-11T17:00:00Z"}}
            """;

        listener.onMessage(msg);

        assertThat(existing.isCancelled()).isTrue();
        verify(repo).save(existing);
        verify(repo, never()).deleteById(any());
    }

    @Test
    @DisplayName("visitor.cancelled cho ma chua tung thay: bo qua, khong tao hang moi")
    void cancelled_unknownCode_skipped() {
        when(repo.findById("KHONGTONTAI1")).thenReturn(Optional.empty());
        String msg = """
            {"eventType":"visitor.cancelled","data":{"code":"KHONGTONTAI1","fullName":"X",
                     "apartmentCode":"A1-101","plateNumber":null,
                     "validFrom":"2026-09-11T08:00:00Z","validTo":"2026-09-11T17:00:00Z"}}
            """;

        assertThatCode(() -> listener.onMessage(msg)).doesNotThrowAnyException();

        verify(repo, never()).save(any());
    }

    @Test
    @DisplayName("malformed message: khong nem loi, bo qua va khong luu")
    void malformedMessage_doesNotThrow() {
        assertThatCode(() -> listener.onMessage("{ this is not valid json"))
                .doesNotThrowAnyException();
        verify(repo, never()).save(any());
    }
}
