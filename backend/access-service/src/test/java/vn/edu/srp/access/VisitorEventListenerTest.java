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
    void invited_tao_moi() {
        when(repo.findById("A7K2M9QX3RTV")).thenReturn(Optional.empty());
        String msg = """
            {"eventType":"visitor.invited","aggregateId":"x","schemaVersion":1,
             "data":{"ma":"A7K2M9QX3RTV","hoTen":"Nguyen Van Khach","apartmentCode":"A1-101",
                     "bienSoXe":"29A-123.45","hieuLucTu":"2026-09-11T08:00:00Z",
                     "hieuLucDen":"2026-09-11T17:00:00Z"}}
            """;

        listener.onMessage(msg);

        verify(repo).save(argThat(v ->
                v.getMa().equals("A7K2M9QX3RTV")
                        && v.getHoTen().equals("Nguyen Van Khach")
                        && v.getApartmentCode().equals("A1-101")
                        && v.getBienSoXe().equals("29A-123.45")
                        && v.getHieuLucTu().equals(Instant.parse("2026-09-11T08:00:00Z"))
                        && v.getHieuLucDen().equals(Instant.parse("2026-09-11T17:00:00Z"))
                        && !v.isDaHuy()));
    }

    @Test
    @DisplayName("visitor.invited hai lan cung ma: cap nhat, khong nhan doi (Kafka at-least-once)")
    void invited_lap_lai_cap_nhat_khong_nhan_doi() {
        VisitorRead cu = new VisitorRead("A7K2M9QX3RTV", "Ten Cu", "A1-101", null,
                Instant.parse("2026-09-11T08:00:00Z"), Instant.parse("2026-09-11T17:00:00Z"));
        when(repo.findById("A7K2M9QX3RTV")).thenReturn(Optional.of(cu));
        String msg = """
            {"eventType":"visitor.invited","data":{"ma":"A7K2M9QX3RTV","hoTen":"Nguyen Van Khach",
                     "apartmentCode":"A1-101","bienSoXe":"29A-123.45",
                     "hieuLucTu":"2026-09-11T08:00:00Z","hieuLucDen":"2026-09-11T17:00:00Z"}}
            """;

        listener.onMessage(msg);

        assertThat(cu.getHoTen()).isEqualTo("Nguyen Van Khach");
        assertThat(cu.getBienSoXe()).isEqualTo("29A-123.45");
        verify(repo).save(cu);
        verify(repo, never()).save(argThat(v -> v != cu));
    }

    @Test
    @DisplayName("visitor.cancelled: dat da_huy=true, khong xoa hang")
    void cancelled_dat_da_huy_khong_xoa() {
        VisitorRead cu = new VisitorRead("A7K2M9QX3RTV", "Nguyen Van Khach", "A1-101", null,
                Instant.parse("2026-09-11T08:00:00Z"), Instant.parse("2026-09-11T17:00:00Z"));
        when(repo.findById("A7K2M9QX3RTV")).thenReturn(Optional.of(cu));
        String msg = """
            {"eventType":"visitor.cancelled","data":{"ma":"A7K2M9QX3RTV","hoTen":"Nguyen Van Khach",
                     "apartmentCode":"A1-101","bienSoXe":null,
                     "hieuLucTu":"2026-09-11T08:00:00Z","hieuLucDen":"2026-09-11T17:00:00Z"}}
            """;

        listener.onMessage(msg);

        assertThat(cu.isDaHuy()).isTrue();
        verify(repo).save(cu);
        verify(repo, never()).deleteById(any());
    }

    @Test
    @DisplayName("visitor.cancelled cho ma chua tung thay: bo qua, khong tao hang moi")
    void cancelled_ma_chua_tung_thay_bo_qua() {
        when(repo.findById("KHONGTONTAI1")).thenReturn(Optional.empty());
        String msg = """
            {"eventType":"visitor.cancelled","data":{"ma":"KHONGTONTAI1","hoTen":"X",
                     "apartmentCode":"A1-101","bienSoXe":null,
                     "hieuLucTu":"2026-09-11T08:00:00Z","hieuLucDen":"2026-09-11T17:00:00Z"}}
            """;

        assertThatCode(() -> listener.onMessage(msg)).doesNotThrowAnyException();

        verify(repo, never()).save(any());
    }

    @Test
    @DisplayName("malformed message: khong nem loi, bo qua va khong luu")
    void malformed_message_khong_nem() {
        assertThatCode(() -> listener.onMessage("{ this is not valid json"))
                .doesNotThrowAnyException();
        verify(repo, never()).save(any());
    }
}
