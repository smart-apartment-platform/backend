package vn.edu.srp.access.event;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import vn.edu.srp.access.entity.VisitorRead;
import vn.edu.srp.access.repository.VisitorReadRepository;

/** Cung khuon ApartmentEventListenerTest ben billing-service. */
class VisitorEventListenerTest {

    VisitorReadRepository repo = mock(VisitorReadRepository.class);
    VisitorEventListener listener = new VisitorEventListener(repo,
            new com.fasterxml.jackson.databind.ObjectMapper());

    private static String msg(String eventType, String status) {
        String statusField = status == null ? "" : ",\"status\":\"" + status + "\"";
        return """
            {"eventType":"%s","aggregateId":"x","schemaVersion":1,
             "data":{"code":"A7K2M9QX3RTV","fullName":"Nguyen Van Khach","apartmentCode":"A1-101",
                     "plateNumber":"29A-123.45","validFrom":"2026-09-11T08:00:00Z",
                     "validTo":"2026-09-11T17:00:00Z"%s}}
            """.formatted(eventType, statusField);
    }

    private static VisitorRead existing(String status) {
        return new VisitorRead("A7K2M9QX3RTV", "Ten Cu", "A1-101", null,
                Instant.parse("2026-09-11T08:00:00Z"), Instant.parse("2026-09-11T17:00:00Z"), status);
    }

    @Test
    @DisplayName("visitor.invited: tao moi visitor_read voi status tu payload")
    void invited_createsNewWithStatus() {
        when(repo.findById("A7K2M9QX3RTV")).thenReturn(Optional.empty());

        listener.onMessage(msg("visitor.invited", "CHO_DUYET"));

        verify(repo).save(argThat(v ->
                v.getCode().equals("A7K2M9QX3RTV")
                        && v.getFullName().equals("Nguyen Van Khach")
                        && v.getApartmentCode().equals("A1-101")
                        && v.getPlateNumber().equals("29A-123.45")
                        && v.getValidFrom().equals(Instant.parse("2026-09-11T08:00:00Z"))
                        && v.getValidTo().equals(Instant.parse("2026-09-11T17:00:00Z"))
                        && v.getStatus().equals("CHO_DUYET")));
    }

    @Test
    @DisplayName("visitor.approved: cap nhat hang co san sang HIEU_LUC, khong nhan doi")
    void approved_updatesExisting() {
        VisitorRead row = existing("CHO_DUYET");
        when(repo.findById("A7K2M9QX3RTV")).thenReturn(Optional.of(row));

        listener.onMessage(msg("visitor.approved", "HIEU_LUC"));

        assertThat(row.getStatus()).isEqualTo("HIEU_LUC");
        assertThat(row.getFullName()).isEqualTo("Nguyen Van Khach");
        verify(repo).save(row);
        verify(repo, never()).save(argThat(v -> v != row));
    }

    @Test
    @DisplayName("visitor.cancelled cho ma chua tung thay: tao hang DA_HUY (payload da du summary)")
    void cancelledUnknownCode_createsCancelledRow() {
        when(repo.findById("A7K2M9QX3RTV")).thenReturn(Optional.empty());

        listener.onMessage(msg("visitor.cancelled", "DA_HUY"));

        verify(repo).save(argThat(v -> v.getStatus().equals("DA_HUY")));
    }

    @Test
    @DisplayName("trang thai ket thuc (DA_HUY/TU_CHOI) khong bi hoi sinh boi ban tin giao lai")
    void terminalStatusIsNotResurrected() {
        VisitorRead row = existing("DA_HUY");
        when(repo.findById("A7K2M9QX3RTV")).thenReturn(Optional.of(row));

        listener.onMessage(msg("visitor.approved", "HIEU_LUC"));

        assertThat(row.getStatus()).isEqualTo("DA_HUY");
    }

    @Test
    @DisplayName("ban tin cu khong co status: invited -> HIEU_LUC, cancelled -> DA_HUY")
    void legacyMessageWithoutStatus() {
        when(repo.findById("A7K2M9QX3RTV")).thenReturn(Optional.empty());
        listener.onMessage(msg("visitor.invited", null));
        verify(repo).save(argThat(v -> v.getStatus().equals("HIEU_LUC")));

        VisitorRead row = existing("HIEU_LUC");
        when(repo.findById("A7K2M9QX3RTV")).thenReturn(Optional.of(row));
        listener.onMessage(msg("visitor.cancelled", null));
        assertThat(row.getStatus()).isEqualTo("DA_HUY");
    }

    @Test
    @DisplayName("message hong: nuot loi, khong nem ra ngoai")
    void brokenMessage_isSwallowed() {
        assertThatCode(() -> listener.onMessage("khong phai json")).doesNotThrowAnyException();
        verify(repo, never()).save(any());
    }

    @Test
    @DisplayName("event mang quaDem/cccdKhach: luu co")
    void overnightFlagsStored() {
        when(repo.findById("A7K2M9QX3RTV")).thenReturn(Optional.empty());
        String m = msg("visitor.invited", "CHO_DUYET").replace("\"status\"", "\"quaDem\":true,\"cccdKhach\":\"001234567890\",\"status\"");

        listener.onMessage(m);

        verify(repo).save(argThat(v -> v.isOvernight() && "001234567890".equals(v.getGuestIdCard())));
    }

    @Test
    @DisplayName("event cu thieu quaDem: mac dinh false")
    void legacyEventDefaultsToNotOvernight() {
        when(repo.findById("A7K2M9QX3RTV")).thenReturn(Optional.empty());

        listener.onMessage(msg("visitor.invited", "CHO_DUYET"));

        verify(repo).save(argThat(v -> !v.isOvernight() && v.getGuestIdCard() == null));
    }

    private static String fixture(String name) throws Exception {
        return java.nio.file.Files.readString(java.nio.file.Path.of("src/test/resources/fixtures", name));
    }

    @Test
    @DisplayName("fixture dung chung voi residence (qua dem): listener doc dung")
    void sharedFixtureOvernight() throws Exception {
        when(repo.findById("A7K2M9QX3RTV")).thenReturn(Optional.empty());

        listener.onMessage(fixture("visitor-invited-qua-dem.json"));

        verify(repo).save(argThat(v -> v.isOvernight() && "001234567890".equals(v.getGuestIdCard())
                && v.getValidTo().equals(Instant.parse("2026-09-14T08:00:00Z"))));
    }

    @Test
    @DisplayName("fixture event cu thieu quaDem/cccdKhach: false/null")
    void sharedFixtureLegacy() throws Exception {
        when(repo.findById("A7K2M9QX3RTV")).thenReturn(Optional.empty());

        listener.onMessage(fixture("visitor-invited-cu.json"));

        verify(repo).save(argThat(v -> !v.isOvernight() && v.getGuestIdCard() == null));
    }
}
