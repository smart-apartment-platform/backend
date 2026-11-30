package vn.edu.srp.access.event;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import vn.edu.srp.access.entity.BillingOverdueRead;
import vn.edu.srp.access.repository.BillingOverdueReadRepository;

class BillingEventListenerTest {

    BillingOverdueReadRepository repo = mock(BillingOverdueReadRepository.class);
    BillingEventListener listener = new BillingEventListener(repo, new ObjectMapper());

    private static String message(String eventType, String status) {
        return """
                {"eventType":"%s","aggregateId":"invoice-1","schemaVersion":1,
                 "data":{"invoiceId":"invoice-1","apartmentCode":"A1-101",
                          "period":"2026-11","amount":120000,"status":"%s"}}
                """.formatted(eventType, status);
    }

    @Test
    @DisplayName("invoice.overdue tao read model de chan xe theo can ho")
    void overdueCreatesReadModel() {
        when(repo.findById("invoice-1")).thenReturn(Optional.empty());

        listener.onMessage(message("invoice.overdue", "OVERDUE"));

        verify(repo).save(argThat(row -> row.getInvoiceId().equals("invoice-1")
                && row.getApartmentCode().equals("A1-101")
                && row.getPeriod().equals("2026-11")));
    }

    @Test
    @DisplayName("invoice.overdue lap lai upsert idempotent, khong tao dong thu hai")
    void overdueDuplicateRefreshesSameRow() {
        BillingOverdueRead row = new BillingOverdueRead("invoice-1", "A1-101", "2026-10", Instant.EPOCH);
        when(repo.findById("invoice-1")).thenReturn(Optional.of(row));

        listener.onMessage(message("invoice.overdue_reminder", "OVERDUE"));

        assertThat(row.getPeriod()).isEqualTo("2026-11");
        assertThat(row.getUpdatedAt()).isAfter(Instant.EPOCH);
        verify(repo).save(row);
    }

    @Test
    @DisplayName("payment.received PAID xoa read model de mo lai quyen vao bai")
    void paidDeletesReadModel() {
        listener.onMessage(message("payment.received", "PAID"));

        verify(repo).deleteById("invoice-1");
        verify(repo, never()).save(any());
    }

    @Test
    @DisplayName("invoice.cancelled cung xoa read model cong no")
    void cancelledDeletesReadModel() {
        listener.onMessage(message("invoice.cancelled", "CANCELLED"));

        verify(repo).deleteById("invoice-1");
    }

    @Test
    @DisplayName("payment chua PAID khong tu y mo lai quyen")
    void partialOrPendingPaymentDoesNotClearDebt() {
        listener.onMessage(message("payment.received", "UNPAID"));

        verify(repo, never()).deleteById(any());
        verify(repo, never()).save(any());
    }

    @Test
    @DisplayName("message hong khong lam dung consumer group")
    void brokenMessageIsSwallowed() {
        assertThatCode(() -> listener.onMessage("not-json")).doesNotThrowAnyException();
        verifyNoInteractions(repo);
    }
}
