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
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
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

    /** Bao mot danh sach thanh Page de mock repository phan trang. */
    private static Page<Apartment> trang(Apartment... items) {
        return new org.springframework.data.domain.PageImpl<>(List.of(items),
                PageRequest.of(0, 20), items.length);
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
            when(apartments.findAllBy(any())).thenReturn(trang(a1101));
            when(residents.findAllByStatus("ACTIVE")).thenReturn(List.of(
                    cuDan("Nguyen Thi Hoa", "A1-101", "ACTIVE"),
                    cuDan("Tran Van Binh", "A1-202", "ACTIVE")));

            var kq = apartmentService.list(null, null).items();

            assertThat(kq).hasSize(1);
            assertThat(kq.get(0).residentNames()).containsExactly("Nguyen Thi Hoa");
        }

        @Test
        @DisplayName("chi hoi nguoi ACTIVE — nguoi da chuyen di khong bao gio lot vao")
        void chiHoiNguoiDangCuTru() {
            when(apartments.findAllBy(any())).thenReturn(trang(a1101));
            when(residents.findAllByStatus("ACTIVE")).thenReturn(List.of());

            apartmentService.list(null, null);

            // Loc o TRUY VAN chu khong loc trong bo nho: keo ca nguoi da chuyen di ve roi
            // moi bo di la lang phi, va de sot neu ai do quen dieu kien loc.
            verify(residents).findAllByStatus("ACTIVE");
            verify(residents, never()).findAll();
        }

        @Test
        @DisplayName("can trong -> danh sach rong, khong null")
        void canTrong() {
            when(apartments.findAllBy(any())).thenReturn(trang(a1101));
            when(residents.findAllByStatus("ACTIVE")).thenReturn(List.of());

            assertThat(apartmentService.list(null, null).items().get(0).residentNames()).isEmpty();
        }

        @Test
        @DisplayName("liet ke chi dung DUNG HAI truy van, khong N+1")
        void khongNCongMot() {
            when(apartments.findAllBy(any())).thenReturn(trang(
                    a1101,
                    new Apartment("A1-202", "A1", (short) 2, new BigDecimal("80.0"),
                            (short) 3, (short) 2, "OCCUPIED", 4_200_000L, null),
                    new Apartment("B2-305", "B2", (short) 3, new BigDecimal("90.0"),
                            (short) 3, (short) 2, "VACANT", 4_800_000L, null)));
            when(residents.findAllByStatus("ACTIVE")).thenReturn(List.of());

            apartmentService.list(null, null);

            // Ba can ho nhung chi mot lan hoi bang cu dan.
            verify(residents).findAllByStatus("ACTIVE");
            verify(apartments).findAllBy(any());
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
            // create() khong con hoi bang cu dan: can vua tao thi chua the co ai o.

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
            when(residents.findAllByStatus("ACTIVE")).thenReturn(List.of(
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
            // Truy van chi tra nguoi ACTIVE, nen nguoi da chuyen di khong xuat hien o day.
            when(residents.findAllByStatus("ACTIVE")).thenReturn(List.of());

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
        when(residents.findAllByStatus("ACTIVE")).thenReturn(List.of());

        var kq = apartmentService.update(a1101.getId(),
                new UpdateApartmentRequest(null, null, null, null, null, "MAINTENANCE", null, "Sua dien"));

        assertThat(kq.status()).isEqualTo("MAINTENANCE");
        assertThat(kq.note()).isEqualTo("Sua dien");
        assertThat(kq.code()).isEqualTo("A1-101");
        assertThat(kq.monthlyFee()).isEqualTo(3_500_000L);
    }

    @Nested
    @DisplayName("dongBoTrangThai")
    class DongBoTrangThai {

        @Test
        void khongConAiOThiThanhVacantVaPhatSuKien() {
            when(apartments.findByCode("A1-101")).thenReturn(Optional.of(a1101));
            when(residents.countByApartmentCodeAndStatus("A1-101", "ACTIVE")).thenReturn(0L);

            apartmentService.dongBoTrangThai("A1-101");

            assertThat(a1101.getStatus()).isEqualTo("VACANT");
            ArgumentCaptor<ApartmentEvent> bat = ArgumentCaptor.forClass(ApartmentEvent.class);
            verify(outbox).record(bat.capture());
            assertThat(bat.getValue().eventType()).isEqualTo("apartment.updated");
            // TomTat la record nen toString() co ca gia tri cac truong — du de chung minh
            // su kien mang trang thai MOI chu khong phai gia tri cu con nam trong cot.
            assertThat(bat.getValue().data().toString()).contains("VACANT");
        }

        @Test
        void dangBaoTriThiKhongBiDeLen() {
            Apartment baoTri = new Apartment("A1-102", "A1", (short) 1, new BigDecimal("65.0"),
                    (short) 2, (short) 1, "MAINTENANCE", 3_500_000L, null);
            when(apartments.findByCode("A1-102")).thenReturn(Optional.of(baoTri));

            apartmentService.dongBoTrangThai("A1-102");

            assertThat(baoTri.getStatus()).isEqualTo("MAINTENANCE");
            // Trang thai khong doi thi khong duoc phat su kien thua.
            verify(outbox, never()).record(any());
        }

        @Test
        void trangThaiKhongDoiThiKhongPhatSuKien() {
            when(apartments.findByCode("A1-101")).thenReturn(Optional.of(a1101));
            when(residents.countByApartmentCodeAndStatus("A1-101", "ACTIVE")).thenReturn(2L);

            apartmentService.dongBoTrangThai("A1-101");   // a1101 von da la OCCUPIED

            verify(outbox, never()).record(any());
        }

        @Test
        void maCanHoKhongConTrongDanhMucThiBoQua() {
            when(apartments.findByCode("XX-999")).thenReturn(Optional.empty());

            apartmentService.dongBoTrangThai("XX-999");

            verify(outbox, never()).record(any());
        }
    }

    @Test
    void updateGuiStatusOccupiedLenCanTrongVanRaVacant() {
        // Cot status nay chi con mang nghia BAT/TAT bao tri. Gui OCCUPIED cho mot can
        // khong co cu dan nao thi ket qua van phai la VACANT — cot khong ghi tu do duoc nua.
        when(apartments.findById(any())).thenReturn(Optional.of(a1101));
        when(residents.findAllByStatus("ACTIVE")).thenReturn(List.of());

        var r = apartmentService.update(UUID.randomUUID(),
                new UpdateApartmentRequest(null, null, null, null, null, "OCCUPIED", null, null));

        assertThat(r.status()).isEqualTo("VACANT");
    }
}
