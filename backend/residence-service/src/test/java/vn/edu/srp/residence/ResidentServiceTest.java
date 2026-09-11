package vn.edu.srp.residence;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import vn.edu.srp.common.outbox.OutboxRecorder;
import vn.edu.srp.residence.dto.CreateResidentRequest;
import vn.edu.srp.residence.dto.UpdateResidentRequest;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Kiem thu nghiep vu cu dan.
 *
 * <p>Ngoai rang buoc du lieu, bo test nay giu hai cam ket kien truc: moi thay doi deu ghi
 * mot su kien vao outbox (muc 5.5), va "chuyen di" la su kien RIENG chu khong lan vao
 * "cap nhat" — access-service can phan biet de thu hoi quyen ra vao.
 */
@ExtendWith(MockitoExtension.class)
class ResidentServiceTest {

    @Mock ResidentRepository residents;
    @Mock ApartmentRepository apartments;
    @Mock OutboxRecorder outbox;
    @Mock ApartmentService apartmentService;
    @InjectMocks ResidentService residentService;

    private Resident hoa;

    @BeforeEach
    void setUp() {
        // Mac dinh: can ho co trong danh muc. Rieng test "ma can ho khong ton tai" tu doi lai.
        lenient().when(apartments.existsByCode(any())).thenReturn(true);
        hoa = new Resident("Nguyen Thi Hoa", "A1", "A1-101", "0901111111", "hoa@srp.local",
                "001234567890", "FEMALE", "ACTIVE", LocalDate.of(2022, 3, 15), null);
    }

    private static CreateResidentRequest createRequest(String idCard, String gender, String status) {
        return new CreateResidentRequest("Nguyen Van A", "A1", "A1-101", "0901111111",
                "a@srp.local", idCard, gender, status, LocalDate.of(2024, 1, 1), null);
    }

    private static UpdateResidentRequest updateStatusRequest(String status) {
        return new UpdateResidentRequest(null, null, null, null, null, null, status, null, null);
    }

    private static UpdateResidentRequest updateApartmentCodeRequest(String apartmentCode) {
        return new UpdateResidentRequest(null, null, apartmentCode, null, null, null, null, null, null);
    }

    private static UpdateResidentRequest updatePhoneRequest(String phone) {
        return new UpdateResidentRequest(null, null, null, phone, null, null, null, null, null);
    }

    @Nested
    @DisplayName("Tao cu dan")
    class Create {

        @Test
        @DisplayName("ghi ban ghi VA su kien resident.registered trong cung transaction")
        void savesWithEvent() {
            when(residents.existsByIdCard("001234567890")).thenReturn(false);
            when(residents.save(any(Resident.class))).thenAnswer(i -> i.getArgument(0));

            residentService.create(createRequest("001234567890", "FEMALE", "ACTIVE"));

            ArgumentCaptor<ResidentEvent> captor = ArgumentCaptor.forClass(ResidentEvent.class);
            verify(outbox).record(captor.capture());
            assertThat(captor.getValue().eventType()).isEqualTo("resident.registered");
            assertThat(captor.getValue().topic()).isEqualTo("resident.events");
        }

        @Test
        @DisplayName("CCCD da ton tai -> 409, khong ghi gi")
        void duplicateIdCard() {
            when(residents.existsByIdCard("001234567890")).thenReturn(true);

            assertThatThrownBy(() -> residentService.create(createRequest("001234567890", "FEMALE", "ACTIVE")))
                    .isInstanceOf(ApiException.class)
                    .hasMessage("CCCD nay da co trong danh ba");

            verify(residents, never()).save(any());
            verify(outbox, never()).record(any());
        }

        @Test
        @DisplayName("gioi tinh la -> 400, chan truoc khi cham database")
        void invalidGender() {
            assertThatThrownBy(() -> residentService.create(createRequest("001234567890", "KHAC", "ACTIVE")))
                    .isInstanceOf(ApiException.class)
                    .hasMessageContaining("gioi tinh khong hop le");

            verify(residents, never()).existsByIdCard(any());
        }

        @Test
        @DisplayName("trang thai la -> 400")
        void invalidStatus() {
            assertThatThrownBy(() -> residentService.create(createRequest("001234567890", "MALE", "DANG_NGHI")))
                    .isInstanceOf(ApiException.class)
                    .hasMessageContaining("trang thai khong hop le");
        }

        @Test
        @DisplayName("ma can ho khong co trong danh muc -> 400, khong ghi gi")
        void unknownApartmentCode() {
            when(apartments.existsByCode("Z9-999")).thenReturn(false);

            assertThatThrownBy(() -> residentService.create(new CreateResidentRequest(
                    "X", "Z9", "Z9-999", null, null, "001234567890", "MALE", "ACTIVE",
                    LocalDate.of(2024, 1, 1), null)))
                    .isInstanceOf(ApiException.class)
                    .hasMessageContaining("khong co trong danh muc");

            verify(residents, never()).save(any());
            verify(outbox, never()).record(any());
        }

        @Test
        @DisplayName("so dien thoai rong luu thanh null, khong luu chuoi rong")
        void blankPhoneBecomesNull() {
            when(residents.existsByIdCard(any())).thenReturn(false);
            when(residents.save(any(Resident.class))).thenAnswer(i -> i.getArgument(0));

            var result = residentService.create(new CreateResidentRequest("X", "A1", "A1-101", "  ",
                    "  ", "001234567890", "MALE", "ACTIVE", LocalDate.of(2024, 1, 1), null));

            assertThat(result.phone()).isNull();
            assertThat(result.email()).isNull();
        }
    }

    @Nested
    @DisplayName("Cap nhat")
    class Update {

        @Test
        @DisplayName("doi sang MOVED_OUT -> su kien resident.deactivated, KHONG phai updated")
        void movingOutIsASeparateEvent() {
            when(residents.findById(hoa.getId())).thenReturn(Optional.of(hoa));

            residentService.update(hoa.getId(),
                    new UpdateResidentRequest(null, null, null, null, null, null, "MOVED_OUT", null, null));

            ArgumentCaptor<ResidentEvent> captor = ArgumentCaptor.forClass(ResidentEvent.class);
            verify(outbox).record(captor.capture());
            assertThat(captor.getValue().eventType()).isEqualTo("resident.deactivated");
        }

        @Test
        @DisplayName("da MOVED_OUT roi ma gui lai MOVED_OUT -> chi la updated, khong bao chuyen di lan nua")
        void doesNotReemitMoveOut() {
            hoa.setStatus("MOVED_OUT");
            when(residents.findById(hoa.getId())).thenReturn(Optional.of(hoa));

            residentService.update(hoa.getId(),
                    new UpdateResidentRequest(null, null, null, null, null, null, "MOVED_OUT", null, null));

            ArgumentCaptor<ResidentEvent> captor = ArgumentCaptor.forClass(ResidentEvent.class);
            verify(outbox).record(captor.capture());
            assertThat(captor.getValue().eventType()).isEqualTo("resident.updated");
        }

        @Test
        @DisplayName("chi gui mot truong -> cac truong con lai giu nguyen")
        void partialUpdate() {
            when(residents.findById(hoa.getId())).thenReturn(Optional.of(hoa));

            var result = residentService.update(hoa.getId(),
                    new UpdateResidentRequest("Nguyen Thi Hoa B", null, null, null, null, null, null, null, null));

            assertThat(result.fullName()).isEqualTo("Nguyen Thi Hoa B");
            assertThat(result.block()).isEqualTo("A1");
            assertThat(result.apartmentCode()).isEqualTo("A1-101");
            assertThat(result.idCard()).isEqualTo("001234567890");
        }

        @Test
        @DisplayName("khong tim thay -> 404")
        void notFound() {
            UUID id = UUID.randomUUID();
            when(residents.findById(id)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> residentService.update(id,
                    new UpdateResidentRequest("X", null, null, null, null, null, null, null, null)))
                    .isInstanceOf(ApiException.class)
                    .extracting(e -> ((ApiException) e).getStatus())
                    .isEqualTo(HttpStatus.NOT_FOUND);
        }
    }

    @Test
    @DisplayName("xoa -> phat resident.deleted (KHONG phai deactivated) va payload ghi MOVED_OUT")
    void deleteEmitsEvent() {
        when(residents.findById(hoa.getId())).thenReturn(Optional.of(hoa));

        residentService.delete(hoa.getId());

        ArgumentCaptor<ResidentEvent> captor = ArgumentCaptor.forClass(ResidentEvent.class);
        verify(outbox).record(captor.capture());
        assertThat(captor.getValue().eventType()).isEqualTo("resident.deleted");
        // Ban ghi da bien mat: de status ACTIVE thi consumer mirror theo data.status se
        // danh dau nguoi vua bi xoa la dang hoat dong va khong bao gio thu hoi quyen.
        assertThat(captor.getValue().data().toString()).contains("MOVED_OUT");
        verify(residents).delete(hoa);
    }

    @Nested
    @DisplayName("Quyen xem danh ba")
    class ViewPermission {

        @Test
        @DisplayName("ADMIN va MANAGER xem duoc")
        void allowedRoles() {
            when(residents.findAllBy(any())).thenReturn(
                    new PageImpl<>(List.of(hoa), PageRequest.of(0, 20), 1));

            assertThat(residentService.list("ADMIN", null, null).items()).hasSize(1);
            assertThat(residentService.list("MANAGER,RESIDENT", null, null).items()).hasSize(1);
        }

        @Test
        @DisplayName("cu dan KHONG duoc dump CCCD ca toa nha -> 403")
        void residentBlocked() {
            assertThatThrownBy(() -> residentService.list("RESIDENT", null, null))
                    .isInstanceOf(ApiException.class)
                    .extracting(e -> ((ApiException) e).getStatus())
                    .isEqualTo(HttpStatus.FORBIDDEN);

            verify(residents, never()).findAllBy(any());
        }

        @Test
        @DisplayName("header vai tro rong hoac null -> 403, khong mac dinh cho qua")
        void missingRole() {
            assertThatThrownBy(() -> residentService.list(null, null, null)).isInstanceOf(ApiException.class);
            assertThatThrownBy(() -> residentService.list("", null, null)).isInstanceOf(ApiException.class);
        }
    }

    @Test
    @DisplayName("MOVED_OUT -> ACTIVE phat resident.reactivated, doi xung voi deactivated")
    void reactivationEmitsSeparateEvent() {
        hoa.setStatus("MOVED_OUT");
        when(residents.findById(hoa.getId())).thenReturn(Optional.of(hoa));

        residentService.update(hoa.getId(),
                new UpdateResidentRequest(null, null, null, null, null, null, "ACTIVE", null, null));

        ArgumentCaptor<ResidentEvent> captor = ArgumentCaptor.forClass(ResidentEvent.class);
        verify(outbox).record(captor.capture());
        assertThat(captor.getValue().eventType()).isEqualTo("resident.reactivated");
    }

    @Test
    @DisplayName("quay lai nhung ma can ho cu da bi xoa khoi danh muc -> 400, khong phat su kien")
    void reactivationWithDeletedApartmentCodeIsBlocked() {
        // Request khong gui apartmentCode nen nhanh kiemTraMaCanHo o dau update() (chi chay
        // khi req.apartmentCode() != null) se bo qua — day chinh la ke ho: can ho co the da
        // bi xoa trong luc nguoi nay MOVED_OUT (xoa can chi chan neu con cu dan ACTIVE).
        hoa.setStatus("MOVED_OUT");
        when(residents.findById(hoa.getId())).thenReturn(Optional.of(hoa));
        when(apartments.existsByCode("A1-101")).thenReturn(false);

        assertThatThrownBy(() -> residentService.update(hoa.getId(),
                new UpdateResidentRequest(null, null, null, null, null, null, "ACTIVE", null, null)))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus())
                .isEqualTo(HttpStatus.BAD_REQUEST);

        verify(outbox, never()).record(any());
    }

    @Nested
    @DisplayName("dong bo trang thai can ho")
    class SyncApartmentStatus {

        @Test
        void creatingResidentSyncsCorrectApartment() {
            when(residents.save(any(Resident.class))).thenAnswer(i -> i.getArgument(0));

            residentService.create(createRequest("001111111111", "MALE", "ACTIVE"));

            verify(apartmentService).syncStatus("A1-101");

            // Chi verify() khong bat duoc thu tu: phai flush truoc khi dong bo, vi
            // dongBoTrangThai dem cu dan bang COUNT — ban ghi vua save chua xuong DB
            // thi cau dem se thieu chinh nguoi vua them.
            InOrder order = inOrder(residents, apartmentService);
            order.verify(residents).save(any(Resident.class));
            order.verify(residents).flush();
            order.verify(apartmentService).syncStatus("A1-101");
        }

        @Test
        void deletingResidentSyncsTheirApartment() {
            when(residents.findById(any())).thenReturn(Optional.of(hoa));

            residentService.delete(UUID.randomUUID());

            verify(apartmentService).syncStatus("A1-101");

            // Chi verify() khong bat duoc thu tu: phai xoa VA flush truoc khi dong bo, vi
            // dongBoTrangThai dem cu dan ACTIVE bang COUNT — ban ghi vua xoa con nam trong DB
            // thi cau dem van tinh nham nguoi nay, can ho se bi ket OCCUPIED vinh vien.
            InOrder order = inOrder(residents, apartmentService);
            order.verify(residents).delete(any(Resident.class));
            order.verify(residents).flush();
            order.verify(apartmentService).syncStatus("A1-101");
        }

        @Test
        void movingOutTriggersSync() {
            when(residents.findById(any())).thenReturn(Optional.of(hoa));

            residentService.update(UUID.randomUUID(), updateStatusRequest("MOVED_OUT"));

            verify(apartmentService).syncStatus("A1-101");
        }

        @Test
        void changingApartmentCodeSyncsBothApartments() {
            // Nhanh de quen nhat: can cu co the thanh VACANT va can moi thanh OCCUPIED.
            // Chi dong bo mot ben la de lai mot can sai trang thai vinh vien.
            when(residents.findById(any())).thenReturn(Optional.of(hoa));

            residentService.update(UUID.randomUUID(), updateApartmentCodeRequest("A1-202"));

            verify(apartmentService).syncStatus("A1-101");
            verify(apartmentService).syncStatus("A1-202");
        }

        @Test
        void changingPhoneDoesNotSync() {
            when(residents.findById(any())).thenReturn(Optional.of(hoa));

            residentService.update(UUID.randomUUID(), updatePhoneRequest("0909999999"));

            verify(apartmentService, never()).syncStatus(any());
        }
    }
}
