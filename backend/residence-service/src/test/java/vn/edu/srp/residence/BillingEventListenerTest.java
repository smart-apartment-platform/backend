package vn.edu.srp.residence;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.mockito.ArgumentCaptor;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class BillingEventListenerTest {

    ResidentNotificationRepository notifications = mock(ResidentNotificationRepository.class);
    ProcessedEventRepository processed = mock(ProcessedEventRepository.class);
    BillingEventListener listener = new BillingEventListener(new ObjectMapper(), notifications, processed);

    static String event(String type, String invoiceId, String apartmentCode) {
        return """
               {"aggregateId":"%s","eventType":"%s","schemaVersion":1,
                "data":{"invoiceId":"%s","apartmentCode":"%s","period":"2026-09","amount":1326750,
                        "status":"UNPAID","dueDate":"2026-09-15"}}
               """.formatted(invoiceId, type, invoiceId, apartmentCode);
    }

    ResidentNotification savedNotification() {
        var captor = ArgumentCaptor.forClass(ResidentNotification.class);
        verify(notifications).save(captor.capture());
        return captor.getValue();
    }

    @Test @DisplayName("invoice.issued -> thong bao PERSONAL ca can, type HOA_DON, ghi processed_event")
    void issued_taoThongBaoCanHo() {
        String id = UUID.randomUUID().toString();

        listener.handle(event("invoice.issued", id, "A1-101"));

        ResidentNotification n = savedNotification();
        assertThat(n.getAudience()).isEqualTo("PERSONAL");
        assertThat(n.getUserId()).isNull();
        assertThat(n.getApartmentCode()).isEqualTo("A1-101");
        assertThat(n.getType()).isEqualTo("HOA_DON");
        assertThat(n.getTitle()).contains("09/2026");
        assertThat(n.getContent()).contains("1.326.750 đ").contains("15/09/2026");
        var captor = ArgumentCaptor.forClass(ProcessedEvent.class);
        var order = inOrder(notifications, processed);
        order.verify(notifications).save(any());
        order.verify(processed).save(captor.capture());
        assertThat(captor.getValue().getEventId()).isEqualTo("invoice.issued:" + id);
    }

    @Test @DisplayName("invoice.due_soon va invoice.overdue -> moi loai mot thong bao")
    void dueSoon_overdue() {
        String id = UUID.randomUUID().toString();
        listener.handle(event("invoice.due_soon", id, "A1-101"));
        listener.handle(event("invoice.overdue", id, "A1-101"));

        var captor = ArgumentCaptor.forClass(ResidentNotification.class);
        verify(notifications, times(2)).save(captor.capture());
        assertThat(captor.getAllValues().get(0).getTitle()).containsIgnoringCase("sắp đến hạn");
        assertThat(captor.getAllValues().get(1).getTitle()).containsIgnoringCase("quá hạn");
        var ids = ArgumentCaptor.forClass(ProcessedEvent.class);
        verify(processed, times(2)).save(ids.capture());
        // due_soon kem han: doi han thi billing nhac lai, khong bi coi la event lap
        assertThat(ids.getAllValues().get(0).getEventId()).isEqualTo("invoice.due_soon:" + id + ":2026-09-15");
        assertThat(ids.getAllValues().get(1).getEventId()).isEqualTo("invoice.overdue:" + id);
    }

    @Test @DisplayName("event lap (da co processed_event) -> bo qua, khong tao thong bao")
    void eventLap_boQua() {
        String id = UUID.randomUUID().toString();
        when(processed.existsById("invoice.issued:" + id)).thenReturn(true);

        listener.handle(event("invoice.issued", id, "A1-101"));

        verify(notifications, never()).save(any());
        verify(processed, never()).save(any());
    }

    @Test @DisplayName("payment.received va loai la -> bo qua")
    void loaiKhac_boQua() {
        listener.handle(event("payment.received", UUID.randomUUID().toString(), "A1-101"));
        verifyNoInteractions(notifications);
    }

    @Test @DisplayName("payload hong -> khong nem ra ngoai consumer")
    void payloadHong_khongNem() {
        assertThatCode(() -> listener.handle("{khong phai json")).doesNotThrowAnyException();
        verifyNoInteractions(notifications);
    }
}
