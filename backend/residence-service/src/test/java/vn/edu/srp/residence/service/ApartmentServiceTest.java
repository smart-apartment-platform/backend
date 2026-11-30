package vn.edu.srp.residence.service;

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
import vn.edu.srp.residence.entity.Apartment;
import vn.edu.srp.residence.event.ApartmentEvent;
import vn.edu.srp.residence.repository.ApartmentRepository;
import vn.edu.srp.residence.exception.ApiException;
import vn.edu.srp.residence.entity.Resident;
import vn.edu.srp.residence.repository.ResidentRepository;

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
    void setUp() {
        a1101 = new Apartment("A1-101", "A1", (short) 1, new BigDecimal("65.0"),
                (short) 2, (short) 1, "OCCUPIED", 3_500_000L, null);
    }

    /** Bao mot danh sach thanh Page de mock repository phan trang. */
    private static Page<Apartment> page(Apartment... items) {
        return new org.springframework.data.domain.PageImpl<>(List.of(items),
                PageRequest.of(0, 20), items.length);
    }

    private static Resident resident(String fullName, String apartmentCode, String status) {
        return new Resident(fullName, "A1", apartmentCode, "0901111111", null, "001234567890",
                "FEMALE", status, LocalDate.of(2022, 3, 15), null);
    }

    private static CreateApartmentRequest createRequest(String code, String status) {
        return new CreateApartmentRequest(code, "A1", (short) 1, new BigDecimal("65.0"),
                (short) 2, (short) 1, status, 3_500_000L, null);
    }

    @Nested
    @DisplayName("Pham vi theo vai tro")
    class PhamVi {

        private final UUID userCuDan = UUID.randomUUID();

        @Test
        @DisplayName("cu dan chi nhan ve CAN CUA MINH, khong thay ten nguoi o va phi cua can khac")
        void cuDanChiThayCanMinh() {
            Resident minh = resident("Nguyen Thi Hoa", "A1-101", "ACTIVE");
            minh.setUserId(userCuDan);
            when(residents.findByUserId(userCuDan)).thenReturn(Optional.of(minh));
            when(apartments.findByCode("A1-101")).thenReturn(Optional.of(a1101));
            when(residents.findAllByApartmentCodeAndStatus("A1-101", "ACTIVE")).thenReturn(List.of(minh));

            var result = apartmentService.list("RESIDENT", userCuDan, null, null);

            assertThat(result.items()).extracting("code").containsExactly("A1-101");
            assertThat(result.items().get(0).residentNames()).containsExactly("Nguyen Thi Hoa");
            assertThat(result.total()).isEqualTo(1);
            verify(apartments, never()).findAllBy(any());
            verify(residents, never()).findAllByStatus(any());
        }

        @Test
        @DisplayName("cu dan chua gan ho so / ho so da chuyen di -> danh sach rong")
        void cuDanKhongCoHoSo() {
            when(residents.findByUserId(userCuDan)).thenReturn(Optional.empty());

            var result = apartmentService.list("RESIDENT", userCuDan, null, null);

            assertThat(result.items()).isEmpty();
            assertThat(result.total()).isZero();
        }

        @Test
        @DisplayName("vai tro khac (bao ve) -> 403")
        void baoVeBiChan() {
            assertThatThrownBy(() -> apartmentService.list("SECURITY", UUID.randomUUID(), null, null))
                    .isInstanceOfSatisfying(ApiException.class,
                            e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.FORBIDDEN));
        }

        @Test
        @DisplayName("quan ly kiem them vai tro cu dan van thay toan bo")
        void quanLyThayHet() {
            when(apartments.findAllBy(any())).thenReturn(page(a1101));
            when(residents.findAllByStatus("ACTIVE")).thenReturn(List.of());

            assertThat(apartmentService.list("RESIDENT,MANAGER", UUID.randomUUID(), null, null).items()).hasSize(1);
        }
    }

    @Nested
    @DisplayName("Danh sach nguoi o suy ra tu bang cu dan")
    class Occupants {

        @Test
        @DisplayName("gop dung nguoi theo ma can ho")
        void groupedByApartmentCode() {
            when(apartments.findAllBy(any())).thenReturn(page(a1101));
            when(residents.findAllByStatus("ACTIVE")).thenReturn(List.of(
                    resident("Nguyen Thi Hoa", "A1-101", "ACTIVE"),
                    resident("Tran Van Binh", "A1-202", "ACTIVE")));

            var result = apartmentService.list("MANAGER", null, null, null).items();

            assertThat(result).hasSize(1);
            assertThat(result.get(0).residentNames()).containsExactly("Nguyen Thi Hoa");
        }

        @Test
        @DisplayName("chi hoi nguoi ACTIVE — nguoi da chuyen di khong bao gio lot vao")
        void onlyQueriesActiveResidents() {
            when(apartments.findAllBy(any())).thenReturn(page(a1101));
            when(residents.findAllByStatus("ACTIVE")).thenReturn(List.of());

            apartmentService.list("MANAGER", null, null, null);

            // Loc o TRUY VAN chu khong loc trong bo nho: keo ca nguoi da chuyen di ve roi
            // moi bo di la lang phi, va de sot neu ai do quen dieu kien loc.
            verify(residents).findAllByStatus("ACTIVE");
            verify(residents, never()).findAll();
        }

        @Test
        @DisplayName("can trong -> danh sach rong, khong null")
        void emptyApartment() {
            when(apartments.findAllBy(any())).thenReturn(page(a1101));
            when(residents.findAllByStatus("ACTIVE")).thenReturn(List.of());

            assertThat(apartmentService.list("MANAGER", null, null, null).items().get(0).residentNames()).isEmpty();
        }

        @Test
        @DisplayName("liet ke chi dung DUNG HAI truy van, khong N+1")
        void noNPlusOne() {
            when(apartments.findAllBy(any())).thenReturn(page(
                    a1101,
                    new Apartment("A1-202", "A1", (short) 2, new BigDecimal("80.0"),
                            (short) 3, (short) 2, "OCCUPIED", 4_200_000L, null),
                    new Apartment("B2-305", "B2", (short) 3, new BigDecimal("90.0"),
                            (short) 3, (short) 2, "VACANT", 4_800_000L, null)));
            when(residents.findAllByStatus("ACTIVE")).thenReturn(List.of());

            apartmentService.list("MANAGER", null, null, null);

            // Ba can ho nhung chi mot lan hoi bang cu dan.
            verify(residents).findAllByStatus("ACTIVE");
            verify(apartments).findAllBy(any());
        }
    }

    @Nested
    @DisplayName("Tao can ho")
    class Create {

        @Test
        @DisplayName("ghi ban ghi va su kien apartment.registered")
        void savesWithEvent() {
            when(apartments.existsByCode("A1-101")).thenReturn(false);
            when(apartments.save(any(Apartment.class))).thenAnswer(i -> i.getArgument(0));
            when(residents.findAllByStatus("ACTIVE")).thenReturn(List.of());

            apartmentService.create(createRequest("A1-101", "VACANT"));

            ArgumentCaptor<ApartmentEvent> captor = ArgumentCaptor.forClass(ApartmentEvent.class);
            verify(outbox).record(captor.capture());
            assertThat(captor.getValue().eventType()).isEqualTo("apartment.registered");
            assertThat(captor.getValue().topic()).isEqualTo("apartment.events");
        }

        @Test
        @DisplayName("gui status OCCUPIED nhung can trong -> van ra VACANT")
        void sendsOccupiedButEmptyApartmentStaysVacant() {
            // status trong request chi con la Y DINH bat/tat bao tri (giong update()) —
            // OCCUPIED khong phai MAINTENANCE nen khong bat bao tri, va can chua co ai o
            // thi computeStatus() phai tra VACANT chu khong duoc lay nguyen gia tri gui len.
            when(apartments.existsByCode("A1-101")).thenReturn(false);
            when(apartments.save(any(Apartment.class))).thenAnswer(i -> i.getArgument(0));
            when(residents.findAllByStatus("ACTIVE")).thenReturn(List.of());

            var result = apartmentService.create(createRequest("A1-101", "OCCUPIED"));

            assertThat(result.status()).isEqualTo("VACANT");
        }

        @Test
        @DisplayName("ma can da co cu dan ACTIVE tro toi tu truoc -> tao ra la OCCUPIED")
        void existingActiveResidentMakesCreateOccupied() {
            // Duong di co that qua API cong khai: can X bi xoa (cho phep vi luc do het
            // cu dan ACTIVE), sau do PATCH cu dan R thanh ACTIVE lai tro ve ma X (ResidentService
            // chi kiem apartmentCode khi request THAY DOI no), roi X duoc tao lai. Neu create()
            // mac dinh "chua ai o" thi su kien VACANT bay len billing.apartment_read va can nay
            // bi InvoiceService bo qua luc lap hoa don — mat doanh thu cho toi khi co gi do dong
            // bo lai. Test nay giu cho create() luon hoi bang cu dan truoc khi ket luan.
            when(apartments.existsByCode("A1-101")).thenReturn(false);
            when(apartments.save(any(Apartment.class))).thenAnswer(i -> i.getArgument(0));
            when(residents.findAllByStatus("ACTIVE")).thenReturn(List.of(
                    resident("Nguyen Thi Hoa", "A1-101", "ACTIVE")));

            var result = apartmentService.create(createRequest("A1-101", "VACANT"));

            assertThat(result.status()).isEqualTo("OCCUPIED");
            assertThat(result.residentNames()).containsExactly("Nguyen Thi Hoa");

            ArgumentCaptor<ApartmentEvent> captor = ArgumentCaptor.forClass(ApartmentEvent.class);
            verify(outbox).record(captor.capture());
            assertThat(captor.getValue().data().toString()).contains("OCCUPIED");
        }

        @Test
        @DisplayName("ma can ho da ton tai -> 409, khong ghi gi")
        void duplicateCode() {
            when(apartments.existsByCode("A1-101")).thenReturn(true);

            assertThatThrownBy(() -> apartmentService.create(createRequest("A1-101", "VACANT")))
                    .isInstanceOf(ApiException.class)
                    .hasMessage("ma can ho nay da ton tai");

            verify(apartments, never()).save(any());
            verify(outbox, never()).record(any());
        }

        @Test
        @DisplayName("trang thai la -> 400, chan truoc khi cham database")
        void invalidStatus() {
            assertThatThrownBy(() -> apartmentService.create(createRequest("A1-101", "DANG_SUA")))
                    .isInstanceOf(ApiException.class)
                    .hasMessageContaining("trang thai khong hop le");

            verify(apartments, never()).existsByCode(any());
        }
    }

    @Nested
    @DisplayName("Xoa can ho")
    class Delete {

        @Test
        @DisplayName("dang co nguoi cu tru -> 409, khong xoa")
        void hasOccupants() {
            when(apartments.findById(a1101.getId())).thenReturn(Optional.of(a1101));
            when(residents.findAllByStatus("ACTIVE")).thenReturn(List.of(
                    resident("Nguyen Thi Hoa", "A1-101", "ACTIVE")));

            assertThatThrownBy(() -> apartmentService.delete(a1101.getId()))
                    .isInstanceOf(ApiException.class)
                    .hasMessageContaining("dang co 1 cu dan cu tru");

            verify(apartments, never()).delete(any());
            verify(outbox, never()).record(any());
        }

        @Test
        @DisplayName("chi con nguoi da chuyen di -> cho xoa")
        void onlyMovedOutResidentsRemain() {
            when(apartments.findById(a1101.getId())).thenReturn(Optional.of(a1101));
            // Truy van chi tra nguoi ACTIVE, nen nguoi da chuyen di khong xuat hien o day.
            when(residents.findAllByStatus("ACTIVE")).thenReturn(List.of());

            apartmentService.delete(a1101.getId());

            verify(apartments).delete(a1101);
        }

        @Test
        @DisplayName("khong tim thay -> 404")
        void notFound() {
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
    void partialUpdate() {
        when(apartments.findById(a1101.getId())).thenReturn(Optional.of(a1101));
        when(residents.findAllByStatus("ACTIVE")).thenReturn(List.of());

        var result = apartmentService.update(a1101.getId(),
                new UpdateApartmentRequest(null, null, null, null, null, "MAINTENANCE", null, "Sua dien"));

        assertThat(result.status()).isEqualTo("MAINTENANCE");
        assertThat(result.note()).isEqualTo("Sua dien");
        assertThat(result.code()).isEqualTo("A1-101");
        assertThat(result.monthlyFee()).isEqualTo(3_500_000L);
    }

    @Nested
    @DisplayName("syncStatus")
    class SyncStatus {

        @Test
        void noOccupantsBecomesVacantAndEmitsEvent() {
            when(apartments.findByCodeForUpdate("A1-101")).thenReturn(Optional.of(a1101));
            when(residents.countByApartmentCodeAndStatus("A1-101", "ACTIVE")).thenReturn(0L);

            apartmentService.syncStatus("A1-101");

            assertThat(a1101.getStatus()).isEqualTo("VACANT");
            ArgumentCaptor<ApartmentEvent> captor = ArgumentCaptor.forClass(ApartmentEvent.class);
            verify(outbox).record(captor.capture());
            assertThat(captor.getValue().eventType()).isEqualTo("apartment.updated");
            // TomTat la record nen toString() co ca gia tri cac truong. Kiem tra nay chi
            // chung minh su kien mang dung gia tri MOI cua truong hop nay (VACANT) — no
            // KHONG phan biet duoc voi viec doc lai a.getStatus(), vi cot da duoc ghi VACANT
            // truoc khi su kien duoc dung; muon phan biet phai xem test o update() ben duoi,
            // noi cot va payload co the mang hai gia tri khac nhau.
            assertThat(captor.getValue().data().toString()).contains("VACANT");
        }

        @Test
        void underMaintenanceIsNotOverridden() {
            Apartment underMaintenance = new Apartment("A1-102", "A1", (short) 1, new BigDecimal("65.0"),
                    (short) 2, (short) 1, "MAINTENANCE", 3_500_000L, null);
            when(apartments.findByCodeForUpdate("A1-102")).thenReturn(Optional.of(underMaintenance));
            // Co ca cu dan ACTIVE cung khong duoc de len MAINTENANCE — day moi la truong
            // hop van hanh thuc te (can dang sua nhung dan chua don di het). Neu bo stub nay
            // Mockito tra mac dinh 0, va test chi chung minh duoc "MAINTENANCE thang khi
            // khong ai o" — tam thuong hon nhieu.
            when(residents.countByApartmentCodeAndStatus("A1-102", "ACTIVE")).thenReturn(2L);

            apartmentService.syncStatus("A1-102");

            assertThat(underMaintenance.getStatus()).isEqualTo("MAINTENANCE");
            // Trang thai khong doi thi khong duoc phat su kien thua.
            verify(outbox, never()).record(any());
        }

        @Test
        void unchangedStatusDoesNotEmitEvent() {
            when(apartments.findByCodeForUpdate("A1-101")).thenReturn(Optional.of(a1101));
            when(residents.countByApartmentCodeAndStatus("A1-101", "ACTIVE")).thenReturn(2L);

            apartmentService.syncStatus("A1-101");   // a1101 von da la OCCUPIED

            verify(outbox, never()).record(any());
        }

        @Test
        void unknownApartmentCodeIsSkipped() {
            when(apartments.findByCodeForUpdate("XX-999")).thenReturn(Optional.empty());

            apartmentService.syncStatus("XX-999");

            verify(outbox, never()).record(any());
        }
    }

    @Test
    void updateSendingOccupiedToEmptyApartmentStaysVacant() {
        // Cot status nay chi con mang nghia BAT/TAT bao tri. Gui OCCUPIED cho mot can
        // khong co cu dan nao thi ket qua van phai la VACANT — cot khong ghi tu do duoc nua.
        when(apartments.findById(any())).thenReturn(Optional.of(a1101));
        when(residents.findAllByStatus("ACTIVE")).thenReturn(List.of());

        var r = apartmentService.update(UUID.randomUUID(),
                new UpdateApartmentRequest(null, null, null, null, null, "OCCUPIED", null, null));

        assertThat(r.status()).isEqualTo("VACANT");
    }

    @Test
    void updateEventCarriesComputedValueNotStoredColumn() {
        // Bug ma commit truoc sua: code cu lam a.setStatus(req.status()) roi dung
        // a.getStatus() de dung su kien — gui OCCUPIED cho mot can trong thi ca cot lan
        // payload deu mang "OCCUPIED", va billing.apartment_read tin theo do de chon can
        // lap hoa don. Test nay do DUNG cai bat bien con lai: status trong request chi la
        // Y DINH, su kien phat ra phai mang gia tri SUY RA. Dat lai a.setStatus(req.status())
        // vao update() la test do ngay.
        //
        // Test nay KHONG phan biet duoc viec summary() nhan tham so hay doc a.getStatus() —
        // da thu nghiem: tra summary() ve doc a.getStatus() thi ca 19 test van xanh. Ly do la
        // moi duong goi deu ghi cot TRUOC khi dung su kien, nen hai cach doc cho cung gia tri.
        // Tham so cua summary() la phong thu chieu sau cho tuong lai (neu ai do dao thu tu, hoac
        // them duong goi dung su kien truoc khi ghi cot), khong phai mot thay doi hanh vi.
        when(apartments.findById(any())).thenReturn(Optional.of(a1101));
        when(residents.findAllByStatus("ACTIVE")).thenReturn(List.of());

        apartmentService.update(UUID.randomUUID(),
                new UpdateApartmentRequest(null, null, null, null, null, "OCCUPIED", null, null));

        ArgumentCaptor<ApartmentEvent> captor = ArgumentCaptor.forClass(ApartmentEvent.class);
        verify(outbox).record(captor.capture());
        String payload = captor.getValue().data().toString();
        assertThat(payload).contains("VACANT");
        assertThat(payload).doesNotContain("OCCUPIED");
    }
}
