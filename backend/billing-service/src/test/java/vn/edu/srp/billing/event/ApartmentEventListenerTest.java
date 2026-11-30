package vn.edu.srp.billing.event;

import org.junit.jupiter.api.*;
import java.util.Optional;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import vn.edu.srp.billing.entity.ApartmentRead;
import vn.edu.srp.billing.repository.ApartmentReadRepository;

class ApartmentEventListenerTest {

    ApartmentReadRepository repo = mock(ApartmentReadRepository.class);
    ApartmentEventListener listener = new ApartmentEventListener(repo,
            new com.fasterxml.jackson.databind.ObjectMapper());

    @Test @DisplayName("registered: tao moi apartment_read")
    void registered_createsNew() {
        when(repo.findById("A1-101")).thenReturn(Optional.empty());
        String msg = """
            {"eventType":"apartment.registered","aggregateId":"x","schemaVersion":1,
             "data":{"apartmentId":"x","code":"A1-101","status":"OCCUPIED","monthlyFee":3500000}}
            """;
        listener.onMessage(msg);
        verify(repo).save(argThat(a ->
            a.getCode().equals("A1-101") && a.getMonthlyFee() == 3_500_000 && a.getStatus().equals("OCCUPIED")
            && a.getBlock().equals("A1")));
    }

    @Test @DisplayName("updated: cap nhat ban ghi cu")
    void updated_updatesExisting() {
        ApartmentRead existing = new ApartmentRead("A1-101","A1",3_500_000,"OCCUPIED");
        when(repo.findById("A1-101")).thenReturn(Optional.of(existing));
        String msg = """
            {"eventType":"apartment.updated","data":{"code":"A1-101","status":"MAINTENANCE","monthlyFee":3500000}}
            """;
        listener.onMessage(msg);
        assertThat(existing.getStatus()).isEqualTo("MAINTENANCE");
        verify(repo).save(existing);
    }

    @Test @DisplayName("malformed message: khong nem loi, bo qua va khong luu")
    void malformedMessage_doesNotThrow() {
        assertThatCode(() -> listener.onMessage("{ this is not valid json"))
                .doesNotThrowAnyException();
        verify(repo, never()).save(any());
    }
}
