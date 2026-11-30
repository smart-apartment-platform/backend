package vn.edu.srp.residence.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.http.HttpStatus;
import vn.edu.srp.residence.dto.CreateParcelRequest;
import vn.edu.srp.residence.dto.ParcelResponse;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import vn.edu.srp.residence.exception.ApiException;
import vn.edu.srp.residence.entity.Parcel;
import vn.edu.srp.residence.repository.ParcelRepository;
import vn.edu.srp.residence.entity.Resident;
import vn.edu.srp.residence.entity.ResidentNotification;
import vn.edu.srp.residence.repository.ResidentNotificationRepository;
import vn.edu.srp.residence.repository.ResidentRepository;

/**
 * Nghiep vu don hang ship. Trong tam: cu dan chi thay va xac nhan duoc don CUA MINH, thong bao
 * di dung MOT nguoi (apartment_code = null, neu khong ca can se thay — xem findVisible).
 */
@ExtendWith(MockitoExtension.class)
class ParcelServiceTest {

    @Mock ParcelRepository parcels;
    @Mock ResidentRepository residents;
    @Mock ResidentNotificationRepository notifications;
    @InjectMocks ParcelService service;

    private final UUID guardId = UUID.randomUUID();
    private final UUID residentUserId = UUID.randomUUID();

    private Resident resident(String status, UUID userId) {
        Resident r = new Resident("Tran Thi Nhan", "A1", "A1-101", "0901000001", null,
                "001234567890", "FEMALE", status, LocalDate.of(2024, 1, 1), null);
        r.setUserId(userId);
        return r;
    }

    private Parcel parcel() {
        return new Parcel(resident("ACTIVE", residentUserId), 3, "Shopee", guardId);
    }

    private static ApiException apiError(Runnable call) {
        try {
            call.run();
        } catch (ApiException e) {
            return e;
        }
        throw new AssertionError("expected ApiException");
    }

    // --- recipients ---------------------------------------------------------------------

    @Test
    void recipients_guardSearchesWithLowercasedLikePattern() {
        Resident r = resident("ACTIVE", residentUserId);
        when(residents.searchParcelRecipients(eq("%a1-101%"), any())).thenReturn(List.of(r));

        var found = service.recipients("  A1-101 ", "SECURITY");

        assertThat(found).singleElement().satisfies(x -> {
            assertThat(x.residentId()).isEqualTo(r.getId());
            assertThat(x.phone()).isEqualTo("0901000001");
            assertThat(x.apartmentCode()).isEqualTo("A1-101");
        });
    }

    @Test
    void recipients_blankQueryReturnsEmptyWithoutQuery() {
        assertThat(service.recipients("  ", "SECURITY")).isEmpty();
        verify(residents, never()).searchParcelRecipients(anyString(), any());
    }

    @Test
    void recipients_residentForbidden() {
        assertThat(apiError(() -> service.recipients("a", "RESIDENT")).getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    // --- create -------------------------------------------------------------------------

    @Test
    void create_savesWaitingParcelAndNotifiesOnlyRecipient() {
        Resident r = resident("ACTIVE", residentUserId);
        when(residents.findById(r.getId())).thenReturn(Optional.of(r));
        when(parcels.save(any(Parcel.class))).thenAnswer(inv -> inv.getArgument(0));

        ParcelResponse res = service.create(new CreateParcelRequest(r.getId(), 3, "  "), "SECURITY", guardId);

        assertThat(res.status()).isEqualTo("WAITING");
        assertThat(res.quantity()).isEqualTo(3);
        assertThat(res.note()).isNull();
        assertThat(res.recipientUserId()).isEqualTo(residentUserId);
        ArgumentCaptor<ResidentNotification> n = ArgumentCaptor.forClass(ResidentNotification.class);
        verify(notifications).save(n.capture());
        assertThat(n.getValue().getAudience()).isEqualTo("PERSONAL");
        assertThat(n.getValue().getUserId()).isEqualTo(residentUserId);
        assertThat(n.getValue().getApartmentCode()).isNull();
        assertThat(n.getValue().getType()).isEqualTo("PARCEL_ARRIVED");
        assertThat(n.getValue().getContent()).contains("3 kiện");
    }

    @Test
    void create_movedOutResidentIs422() {
        Resident r = resident("MOVED_OUT", residentUserId);
        when(residents.findById(r.getId())).thenReturn(Optional.of(r));

        assertThat(apiError(() -> service.create(new CreateParcelRequest(r.getId(), 1, null), "SECURITY", guardId))
                .getStatus()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        verify(parcels, never()).save(any());
    }

    @Test
    void create_residentWithoutAccountIs422() {
        Resident r = resident("ACTIVE", null);
        when(residents.findById(r.getId())).thenReturn(Optional.of(r));

        assertThat(apiError(() -> service.create(new CreateParcelRequest(r.getId(), 1, null), "SECURITY", guardId))
                .getStatus()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
    }

    @Test
    void create_unknownResidentIs404() {
        UUID id = UUID.randomUUID();
        when(residents.findById(id)).thenReturn(Optional.empty());

        assertThat(apiError(() -> service.create(new CreateParcelRequest(id, 1, null), "SECURITY", guardId))
                .getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void create_residentRoleForbidden() {
        assertThat(apiError(() -> service.create(new CreateParcelRequest(UUID.randomUUID(), 1, null),
                "RESIDENT", residentUserId)).getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void create_guardWithoutUserIdIs400() {
        assertThat(apiError(() -> service.create(new CreateParcelRequest(UUID.randomUUID(), 1, null),
                "SECURITY", null)).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    // --- list ---------------------------------------------------------------------------

    @Test
    void list_residentSeesOnlyOwnAndNeverCancelled() {
        when(parcels.findForRecipient(eq(residentUserId), eq(List.of("WAITING")), any()))
                .thenReturn(new PageImpl<>(List.of(parcel())));

        var page = service.list("RESIDENT", residentUserId, List.of("WAITING", "CANCELLED"), "ignored", null, null);

        assertThat(page.items()).hasSize(1);
        verify(parcels, never()).findForStaff(any(), any(), any());
    }

    @Test
    void list_residentAskingOnlyCancelledGetsEmptyPage() {
        var page = service.list("RESIDENT", residentUserId, List.of("CANCELLED"), null, null, null);

        assertThat(page.items()).isEmpty();
        verify(parcels, never()).findForRecipient(any(), any(), any());
    }

    @Test
    void list_staffDefaultsToAllStatusesAndLowercasedQuery() {
        when(parcels.findForStaff(eq(List.of("WAITING", "REQUESTED", "PICKED_UP", "CANCELLED")), eq("%b2%"), any()))
                .thenReturn(new PageImpl<>(List.of()));

        service.list("MANAGER", null, null, "B2", null, null);

        verify(parcels).findForStaff(eq(List.of("WAITING", "REQUESTED", "PICKED_UP", "CANCELLED")), eq("%b2%"), any());
    }

    @Test
    void list_staffBlankQueryMeansNoFilter() {
        when(parcels.findForStaff(eq(List.of("REQUESTED")), isNull(), any())).thenReturn(new PageImpl<>(List.of()));

        service.list("SECURITY", guardId, List.of("REQUESTED"), " ", null, null);

        verify(parcels).findForStaff(eq(List.of("REQUESTED")), isNull(), any());
    }

    @Test
    void list_unknownStatusIs400() {
        assertThat(apiError(() -> service.list("SECURITY", guardId, List.of("LOST"), null, null, null))
                .getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void list_otherRoleForbidden() {
        assertThat(apiError(() -> service.list("ACCOUNTANT", null, null, null, null, null))
                .getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    // --- request-pickup -----------------------------------------------------------------

    @Test
    void requestPickup_ownerWhileWaitingSucceeds() {
        Parcel p = parcel();
        when(parcels.requestPickupIfWaiting(eq(p.getId()), eq(residentUserId), any())).thenReturn(1);
        when(parcels.findById(p.getId())).thenReturn(Optional.of(p));

        assertThat(service.requestPickup(p.getId(), "RESIDENT", residentUserId).id()).isEqualTo(p.getId());
        verify(notifications, never()).save(any());
    }

    @Test
    void requestPickup_someoneElsesParcelIs404() {
        Parcel p = parcel();
        UUID stranger = UUID.randomUUID();
        when(parcels.requestPickupIfWaiting(eq(p.getId()), eq(stranger), any())).thenReturn(0);
        when(parcels.findById(p.getId())).thenReturn(Optional.of(p));

        assertThat(apiError(() -> service.requestPickup(p.getId(), "RESIDENT", stranger)).getStatus())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void requestPickup_ownParcelNoLongerWaitingIs409() {
        Parcel p = parcel();
        when(parcels.requestPickupIfWaiting(eq(p.getId()), eq(residentUserId), any())).thenReturn(0);
        when(parcels.findById(p.getId())).thenReturn(Optional.of(p));

        assertThat(apiError(() -> service.requestPickup(p.getId(), "RESIDENT", residentUserId)).getStatus())
                .isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void requestPickup_guardForbidden() {
        assertThat(apiError(() -> service.requestPickup(UUID.randomUUID(), "SECURITY", guardId)).getStatus())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    // --- hand-over / cancel -------------------------------------------------------------

    @Test
    void handOver_notifiesRecipientOnce() {
        Parcel p = parcel();
        when(parcels.handOverIfOpen(eq(p.getId()), eq(guardId), any())).thenReturn(1);
        when(parcels.findById(p.getId())).thenReturn(Optional.of(p));

        service.handOver(p.getId(), "SECURITY", guardId);

        ArgumentCaptor<ResidentNotification> n = ArgumentCaptor.forClass(ResidentNotification.class);
        verify(notifications).save(n.capture());
        assertThat(n.getValue().getUserId()).isEqualTo(residentUserId);
        assertThat(n.getValue().getApartmentCode()).isNull();
        assertThat(n.getValue().getType()).isEqualTo("PARCEL_PICKED_UP");
    }

    @Test
    void handOver_alreadyClosedIs409AndNoNotification() {
        UUID id = UUID.randomUUID();
        when(parcels.handOverIfOpen(eq(id), eq(guardId), any())).thenReturn(0);
        when(parcels.existsById(id)).thenReturn(true);

        assertThat(apiError(() -> service.handOver(id, "SECURITY", guardId)).getStatus()).isEqualTo(HttpStatus.CONFLICT);
        verify(notifications, never()).save(any());
    }

    @Test
    void handOver_unknownIs404() {
        UUID id = UUID.randomUUID();
        when(parcels.handOverIfOpen(eq(id), eq(guardId), any())).thenReturn(0);
        when(parcels.existsById(id)).thenReturn(false);

        assertThat(apiError(() -> service.handOver(id, "SECURITY", guardId)).getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void handOver_residentForbidden() {
        assertThat(apiError(() -> service.handOver(UUID.randomUUID(), "RESIDENT", residentUserId)).getStatus())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void cancel_waitingSucceedsWithoutNotification() {
        Parcel p = parcel();
        when(parcels.cancelIfWaiting(eq(p.getId()), eq(guardId), any())).thenReturn(1);
        when(parcels.findById(p.getId())).thenReturn(Optional.of(p));

        service.cancel(p.getId(), "SECURITY", guardId);

        verify(notifications, never()).save(any());
    }

    @Test
    void cancel_requestedIs409() {
        UUID id = UUID.randomUUID();
        when(parcels.cancelIfWaiting(eq(id), eq(guardId), any())).thenReturn(0);
        when(parcels.existsById(id)).thenReturn(true);

        assertThat(apiError(() -> service.cancel(id, "SECURITY", guardId)).getStatus()).isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void cancel_managerForbidden() {
        assertThatThrownBy(() -> service.cancel(UUID.randomUUID(), "MANAGER", UUID.randomUUID()))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
    }
}
