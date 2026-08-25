package vn.edu.srp.residence;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import vn.edu.srp.common.outbox.OutboxRecorder;
import vn.edu.srp.residence.dto.CreateApartmentRequest;
import vn.edu.srp.residence.dto.UpdateApartmentRequest;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Kiem thu nghiep vu can ho.
 *
 * <p>Trong tam la hai cam ket thiet ke: danh sach nguoi o duoc SUY RA tu bang resident
 * (khong luu lap), va khong duoc xoa can ho dang co nguoi cu tru.
 */
@ExtendWith(MockitoExtension.class)
class ApartmentServiceTest {

    @Mock ApartmentRepository apartments;
    @Mock ResidentRepository residents;
    @Mock OutboxRecorder outbox;
    @InjectMocks ApartmentService apartmentService;

    private Apartment a1101;

    @BeforeEach
    void chuanBi() {
        a1101 = new Apartment("A1-101", "A1", (short) 1, new BigDecimal("65.0"),
                (short) 2, (short) 1, "OCCUPIED", 3_500_000L, null);
    }

    private static Resident cuDan(String hoTen, String maCan, String trangThai) {
        return new Resident(hoTen, "A1", maCan, "0901111111", null, "001234567890",
                "FEMALE", trangThai, LocalDate.of(2022, 3, 15), null);
    }

    private static CreateApartmentRequest yeuCauTao(String code, String status) {
        return new CreateApartmentRequest(code, "A1", (short) 1, new BigDecimal("65.0"),
                (short) 2, (short) 1, status, 3_500_000L, null);
    }

    @Nested
    @DisplayName("Danh sach nguoi o suy ra tu bang cu dan")
    class NguoiO {

        @Test
        @DisplayName("gop dung nguoi theo ma can ho")
        void gopTheoMaCan() {
            when(apartments.findAllByOrderByCodeAsc()).thenReturn(List.of(a1101));
            when(residents.findAllByOrderByCreatedAtDesc()).thenReturn(List.of(
                    cuDan("Nguyen Thi Hoa", "A1-101", "ACTIVE"),
                    cuDan("Tran Van Binh", "A1-202", "ACTIVE")));

            var kq = apartmentService.list();

            assertThat(kq).hasSize(1);
            assertThat(kq.get(0).residentNames()).containsExactly("Nguyen Thi Hoa");
        }

        @Test
        @DisplayName("KHONG tinh nguoi da chuyen di — day dung la loi cua ban mock cu")
        void bpQuaNguoiDaChuyenDi() {
            when(apartments.findAllByOrderByCodeAsc()).thenReturn(List.of(a1101));
            when(residents.findAllByOrderByCreatedAtDesc()).thenReturn(List.of(
                    cuDan("Nguoi Da Chuyen Di", "A1-101", "MOVED_OUT")));

            assertThat(apartmentService.list().get(0).residentNames()).isEmpty();
        }

        @Test
        @DisplayName("can trong -> danh sach rong, khong null")
        void canTrong() {
            when(apartments.findAllByOrderByCodeAsc()).thenReturn(List.of(a1101));
            when(residents.findAllByOrderByCreatedAtDesc()).thenReturn(List.of());

            assertThat(apartmentService.list().get(0).residentNames()).isEmpty();
        }

        @Test
        @DisplayName("liet ke chi dung DUNG HAI truy van, khong N+1")
        void khongNCongMot() {
            when(apartments.findAllByOrderByCodeAsc()).thenReturn(List.of(
                    a1101,
                    new Apartment("A1-202", "A1", (short) 2, new BigDecimal("80.0"),
                            (short) 3, (short) 2, "OCCUPIED", 4_200_000L, null),
                    new Apartment("B2-305", "B2", (short) 3, new BigDecimal("90.0"),
                            (short) 3, (short) 2, "VACANT", 4_800_000L, null)));
            when(residents.findAllByOrderByCreatedAtDesc()).thenReturn(List.of());

            apartmentService.list();

            // Ba can ho nhung chi mot lan hoi bang cu dan.
            verify(residents).findAllByOrderByCreatedAtDesc();
            verify(apartments).findAllByOrderByCodeAsc();
        }
    }

    @Nested
    @DisplayName("Tao can ho")
    class Tao {

        @Test
        @DisplayName("ghi ban ghi va su kien apartment.registered")
        void ghiKemSuKien() {
            when(apartments.existsByCode("A1-101")).thenReturn(false);
            when(apartments.save(any(Apartment.class))).thenAnswer(i -> i.getArgument(0));
            when(residents.findAllByOrderByCreatedAtDesc()).thenReturn(List.of());

            apartmentService.create(yeuCauTao("A1-101", "VACANT"));

            ArgumentCaptor<ApartmentEvent> sk = ArgumentCaptor.forClass(ApartmentEvent.class);
            verify(outbox).record(sk.capture());
            assertThat(sk.getValue().eventType()).isEqualTo("apartment.registered");
            assertThat(sk.getValue().topic()).isEqualTo("apartment.events");
        }

        @Test
        @DisplayName("ma can ho da ton tai -> 409, khong ghi gi")
        void trungMa() {
            when(apartments.existsByCode("A1-101")).thenReturn(true);

            assertThatThrownBy(() -> apartmentService.create(yeuCauTao("A1-101", "VACANT")))
                    .isInstanceOf(ApiException.class)
                    .hasMessage("ma can ho nay da ton tai");

            verify(apartments, never()).save(any());
            verify(outbox, never()).record(any());
        }

        @Test
        @DisplayName("trang thai la -> 400, chan truoc khi cham database")
        void trangThaiLa() {
            assertThatThrownBy(() -> apartmentService.create(yeuCauTao("A1-101", "DANG_SUA")))
                    .isInstanceOf(ApiException.class)
                    .hasMessageContaining("trang thai khong hop le");

            verify(apartments, never()).existsByCode(any());
        }
    }

    @Nested
    @DisplayName("Xoa can ho")
    class Xoa {

        @Test
        @DisplayName("dang co nguoi cu tru -> 409, khong xoa")
        void dangCoNguoiO() {
            when(apartments.findById(a1101.getId())).thenReturn(Optional.of(a1101));
            when(residents.findAllByOrderByCreatedAtDesc()).thenReturn(List.of(
                    cuDan("Nguyen Thi Hoa", "A1-101", "ACTIVE")));

            assertThatThrownBy(() -> apartmentService.delete(a1101.getId()))
                    .isInstanceOf(ApiException.class)
                    .hasMessageContaining("dang co 1 cu dan cu tru");

            verify(apartments, never()).delete(any());
            verify(outbox, never()).record(any());
        }

        @Test
        @DisplayName("chi con nguoi da chuyen di -> cho xoa")
        void chiConNguoiDaChuyenDi() {
            when(apartments.findById(a1101.getId())).thenReturn(Optional.of(a1101));
            when(residents.findAllByOrderByCreatedAtDesc()).thenReturn(List.of(
                    cuDan("Nguoi Cu", "A1-101", "MOVED_OUT")));

            apartmentService.delete(a1101.getId());

            verify(apartments).delete(a1101);
        }

        @Test
        @DisplayName("khong tim thay -> 404")
        void khongTonTai() {
            UUID id = UUID.randomUUID();
            when(apartments.findById(id)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> apartmentService.delete(id))
                    .isInstanceOf(ApiException.class)
                    .extracting(e -> ((ApiException) e).getStatus())
                    .isEqualTo(HttpStatus.NOT_FOUND);
        }
    }

    @Test
    @DisplayName("cap nhat mot phan -> truong khong gui giu nguyen")
    void capNhatMotPhan() {
        when(apartments.findById(a1101.getId())).thenReturn(Optional.of(a1101));
        when(residents.findAllByOrderByCreatedAtDesc()).thenReturn(List.of());

        var kq = apartmentService.update(a1101.getId(),
                new UpdateApartmentRequest(null, null, null, null, null, "MAINTENANCE", null, "Sua dien"));

        assertThat(kq.status()).isEqualTo("MAINTENANCE");
        assertThat(kq.note()).isEqualTo("Sua dien");
        assertThat(kq.code()).isEqualTo("A1-101");
        assertThat(kq.monthlyFee()).isEqualTo(3_500_000L);
    }
}
