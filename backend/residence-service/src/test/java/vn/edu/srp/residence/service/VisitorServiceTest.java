package vn.edu.srp.residence.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.http.HttpStatus;
import vn.edu.srp.common.outbox.OutboxRecorder;
import vn.edu.srp.common.event.Topics;
import vn.edu.srp.common.web.PageResponse;
import vn.edu.srp.residence.dto.CreateVisitorRequest;
import vn.edu.srp.residence.dto.DecideVisitorRequest;
import vn.edu.srp.residence.dto.VisitorResponse;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import vn.edu.srp.residence.exception.ApiException;
import vn.edu.srp.residence.exception.ApiExceptionHandler;
import vn.edu.srp.residence.entity.Resident;
import vn.edu.srp.residence.repository.ResidentNotificationRepository;
import vn.edu.srp.residence.repository.ResidentRepository;
import vn.edu.srp.residence.entity.Visitor;
import vn.edu.srp.residence.event.VisitorEvent;
import vn.edu.srp.residence.repository.VisitorRepository;

/**
 * Kiem thu nghiep vu dang ky, huy va xem luot khach tham.
 *
 * <p>Trong tam: apartmentCode cua RESIDENT PHAI tra tu ho so cu dan, khong duoc tin tu
 * than request (spec muc 6.1) — day la diem cu dan mot can co the dang ky khach vao can
 * khac neu service tin nham.
 */
@ExtendWith(MockitoExtension.class)
class VisitorServiceTest {

    @Mock VisitorRepository visitors;
    @Mock ResidentRepository residents;
    @Mock OutboxRecorder outbox;
    @Mock ResidentNotificationRepository notifications;
    @InjectMocks VisitorService visitorService;

    private final Resident residentA1101 = new Resident(
            "Nguyen Van A", "A1", "A1-101", "0901111111", null,
            "001234567890", "MALE", "ACTIVE", LocalDate.of(2022, 3, 15), null);

    private static CreateVisitorRequest createRequest(String apartmentCode) {
        return new CreateVisitorRequest("Nguyen Van Khach", "0909999999", "51F-12345",
                apartmentCode, Instant.parse("2026-09-11T08:00:00Z"),
                Instant.parse("2026-09-11T18:00:00Z"), null, false, null);
    }

    private static CreateVisitorRequest createRequestWithValidRange(Instant from, Instant to) {
        return new CreateVisitorRequest("Nguyen Van Khach", "0909999999", "51F-12345",
                null, from, to, null, false, null);
    }

    private static Visitor visitorInvitedBy(UUID inviterId) {
        return new Visitor("A7K2M9QX3RTV", "Nguyen Van Khach", null, "51F-12345", "A1-101",
                inviterId, "CU_DAN", Instant.now().minusSeconds(3600),
                Instant.now().plusSeconds(8 * 3600), null); // con hieu luc: luot het han bi chan duyet
    }

    @Test
    void residentRegisterUsesApartmentFromProfile_notFromRequestBody() {
        // Cu dan gui len apartmentCode cua CAN KHAC. Neu service tin than request thi
        // nguoi o A1-101 dang ky duoc khach vao B2-305 — gateway khong chan noi vi no
        // khong doc than request.
        when(residents.findByUserId(any())).thenReturn(Optional.of(residentA1101));

        VisitorResponse r = visitorService.register(
                createRequest("B2-305"), "RESIDENT", UUID.randomUUID());

        assertThat(r.apartmentCode()).isEqualTo("A1-101");
    }

    private static CreateVisitorRequest overnight(String cccd, String from, String to) {
        return new CreateVisitorRequest("Nguyen Van Khach", null, null, null,
                Instant.parse(from), Instant.parse(to), null, true, cccd);
    }

    private void expect400(CreateVisitorRequest req) {
        when(residents.findByUserId(any())).thenReturn(Optional.of(residentA1101));
        assertThatThrownBy(() -> visitorService.register(req, "RESIDENT", UUID.randomUUID()))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        verify(visitors, never()).save(any());
    }

    @Test
    void overnightWithoutOrBadCccdIs400() {
        expect400(overnight(null, "2026-09-11T08:00:00Z", "2026-09-12T08:00:00Z"));
        expect400(overnight("12345", "2026-09-11T08:00:00Z", "2026-09-12T08:00:00Z"));
        expect400(overnight("12345678901a", "2026-09-11T08:00:00Z", "2026-09-12T08:00:00Z"));
    }

    @Test
    void overnightLongerThan7DaysIs400() {
        expect400(overnight("001234567890", "2026-09-11T08:00:00Z", "2026-09-18T08:00:01Z"));
    }

    @Test
    void overnightSameCalendarDayVnIs400() {
        // 01:00Z..16:00Z = 08:00..23:00 gio VN, cung ngay
        expect400(overnight("001234567890", "2026-09-11T01:00:00Z", "2026-09-11T16:00:00Z"));
    }

    @Test
    void overnightCrossesVnMidnightEvenWithinSameUtcDay() {
        // 16:00Z = 23:00 VN ngay 11; 18:00Z = 01:00 VN ngay 12 -> 1 dem
        when(residents.findByUserId(any())).thenReturn(Optional.of(residentA1101));

        VisitorResponse r = visitorService.register(
                overnight("001234567890", "2026-09-11T16:00:00Z", "2026-09-11T18:00:00Z"),
                "RESIDENT", UUID.randomUUID());

        assertThat(r.quaDem()).isTrue();
        assertThat(r.soDem()).isEqualTo(1);
        assertThat(r.cccdKhach()).isEqualTo("001234567890");
    }

    @Test
    void overnightExactly7DaysIsValid() {
        when(residents.findByUserId(any())).thenReturn(Optional.of(residentA1101));

        VisitorResponse r = visitorService.register(
                overnight("001234567890", "2026-09-11T08:00:00Z", "2026-09-18T08:00:00Z"),
                "RESIDENT", UUID.randomUUID());

        assertThat(r.soDem()).isEqualTo(7);
    }

    @Test
    void normalVisitorIgnoresCccdAndHasZeroNights() {
        when(residents.findByUserId(any())).thenReturn(Optional.of(residentA1101));
        CreateVisitorRequest req = new CreateVisitorRequest("Nguyen Van Khach", null, null, null,
                Instant.parse("2026-09-11T08:00:00Z"), Instant.parse("2026-09-11T18:00:00Z"), null, false, "bat ky");

        VisitorResponse r = visitorService.register(req, "RESIDENT", UUID.randomUUID());

        assertThat(r.quaDem()).isFalse();
        assertThat(r.soDem()).isZero();
        assertThat(r.cccdKhach()).isNull();
    }

    @Test
    void residentWithoutProfileGetsClearError() {
        when(residents.findByUserId(any())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> visitorService.register(createRequest(null), "RESIDENT", UUID.randomUUID()))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void guardRegisterRequiresApartmentCode() {
        assertThatThrownBy(() -> visitorService.register(createRequest(null), "SECURITY", null))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void generatedCodeIs12CharsAndUnambiguous() {
        when(residents.findByUserId(any())).thenReturn(Optional.of(residentA1101));

        String code = visitorService.register(createRequest(null), "RESIDENT", UUID.randomUUID()).code();

        assertThat(code).hasSize(12).matches("[ABCDEFGHJKMNPQRSTUVWXYZ23456789]+");
    }

    @Test
    void twoGeneratedCodesDiffer() {
        // Khong chung minh duoc tinh ngau nhien bang mot test, nhung bat duoc loi
        // "sinh ma tu mot seed co dinh" — loi da tung xay ra that trong cac codebase khac.
        when(residents.findByUserId(any())).thenReturn(Optional.of(residentA1101));
        var id = UUID.randomUUID();

        String a = visitorService.register(createRequest(null), "RESIDENT", id).code();
        String b = visitorService.register(createRequest(null), "RESIDENT", id).code();

        assertThat(a).isNotEqualTo(b);
    }

    @Test
    void invalidValidRangeReturnsClear400_notCccdError() {
        // DB CHECK visitor_khoang_hieu_luc se tu choi, nhung neu service khong kiem truoc
        // thi loi DataIntegrityViolationException roi vao ApiExceptionHandler dung chung,
        // tra ve "CCCD da ton tai?" — sai hoan toan cho mot form khong he hoi CCCD.
        when(residents.findByUserId(any())).thenReturn(Optional.of(residentA1101));
        CreateVisitorRequest req = createRequestWithValidRange(
                Instant.parse("2026-09-11T18:00:00Z"), Instant.parse("2026-09-11T08:00:00Z"));

        assertThatThrownBy(() -> visitorService.register(req, "RESIDENT", UUID.randomUUID()))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus())
                .isEqualTo(HttpStatus.BAD_REQUEST);

        verify(visitors, never()).save(any());
        verify(outbox, never()).record(any());
    }

    @Test
    void cancelingSomeoneElsesVisitIsRejected() {
        // Hai cu dan khac nhau. Neu chi kiem "co phai RESIDENT khong" ma khong kiem
        // "co phai luot CUA MINH khong" thi bat ky cu dan nao cung huy duoc ma cua
        // nguoi khac — mot kieu pha hoai im lang, nan nhan chi biet khi bi chan o cong.
        UUID otherUserId = UUID.randomUUID();
        Visitor visit = visitorInvitedBy(otherUserId);
        when(visitors.findById(any())).thenReturn(Optional.of(visit));
        when(residents.findByUserId(any())).thenReturn(Optional.of(residentA1101));

        assertThatThrownBy(() -> visitorService.cancel(visit.getId(), "RESIDENT", UUID.randomUUID()))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus())
                .isEqualTo(HttpStatus.FORBIDDEN);

        assertThat(visit.getStatus()).isEqualTo("CHO_DUYET");
        verify(visitors, never()).cancelIfActive(any());
    }

    @Test
    void guardCancelIsRejected403_notMissingResidentProfileError() {
        // SECURITY khong nam trong danh sach duoc huy (spec 6.1: chi RESIDENT voi luot
        // cua minh, va MANAGER), nhung gateway van cho /visitors/** toi SECURITY (spec
        // 6.3) nen duong nay se bi cham thuc su. Phai chan rieng, khong duoc roi xuong
        // nhanh RESIDENT ben duoi va bao sai "tai khoan chua gan voi ho so cu dan".
        Visitor visit = visitorInvitedBy(UUID.randomUUID());
        when(visitors.findById(visit.getId())).thenReturn(Optional.of(visit));

        assertThatThrownBy(() -> visitorService.cancel(visit.getId(), "SECURITY", null))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus())
                .isEqualTo(HttpStatus.FORBIDDEN);

        assertThat(visit.getStatus()).isEqualTo("CHO_DUYET");
        verify(visitors, never()).cancelIfActive(any());
    }

    @Test
    void managerCancelSetsCancelledAndEmitsVisitorCancelledEvent() {
        // VisitorEvent.daHuy la duong DUY NHAT thu hoi mot ma da phat: neu outbox.record
        // o day bi mat, read model access-service khong bao gio nhan da_huy = true, va
        // ma bi thu hoi van mo duoc cong toi khi het han.
        Visitor visit = visitorInvitedBy(UUID.randomUUID());
        Visitor cancelled = visitorInvitedBy(UUID.randomUUID());
        cancelled.setStatus("DA_HUY");
        when(visitors.findById(visit.getId())).thenReturn(Optional.of(visit), Optional.of(cancelled));
        when(visitors.cancelIfActive(visit.getId())).thenReturn(1);

        visitorService.cancel(visit.getId(), "MANAGER", null);

        verify(visitors).cancelIfActive(visit.getId());
        ArgumentCaptor<VisitorEvent> captor = ArgumentCaptor.forClass(VisitorEvent.class);
        verify(outbox).record(captor.capture());
        assertThat(captor.getValue().eventType()).isEqualTo("visitor.cancelled");
    }

    @Test
    void registerWritesEventToOutbox() {
        when(residents.findByUserId(any())).thenReturn(Optional.of(residentA1101));

        visitorService.register(createRequest(null), "RESIDENT", UUID.randomUUID());

        ArgumentCaptor<VisitorEvent> captor = ArgumentCaptor.forClass(VisitorEvent.class);
        verify(outbox).record(captor.capture());
        assertThat(captor.getValue().eventType()).isEqualTo("visitor.invited");
        assertThat(captor.getValue().topic()).isEqualTo(Topics.VISITOR_EVENTS);
        // Payload phai mang du sau truong Task 3 se doc — thieu mot truong la consumer
        // dung visitor_read sai ma khong ai biet cho toi luc bao ve quet.
        assertThat(captor.getValue().data().toString())
                .contains("A1-101").contains("validFrom").contains("validTo");
    }

    @Test
    void duplicateCodeGeneratesDifferentCodeThenSucceeds() {
        // Khong gian ma 31^12 khien trung gan nhu khong the, nhung "gan nhu" khong phai
        // "khong the" — existsByMa bao trung mot lan phai am tham sinh MA KHAC, khong
        // duoc lap lai cung mot ma (do moi la loi that: sinh lai vo nghia) va khong duoc
        // roi thanh loi vo co cho cu dan.
        when(residents.findByUserId(any())).thenReturn(Optional.of(residentA1101));
        when(visitors.existsByCode(any())).thenReturn(true).thenReturn(false);

        VisitorResponse r = visitorService.register(createRequest(null), "RESIDENT", UUID.randomUUID());

        ArgumentCaptor<String> checkedCodes = ArgumentCaptor.forClass(String.class);
        verify(visitors, times(2)).existsByCode(checkedCodes.capture());
        List<String> codes = checkedCodes.getAllValues();
        // Diem then chot: hai lan kiem PHAI la hai ma KHAC nhau. Neu ai do xoa dong
        // "v.doiMa(generateCode())" trong saveWithUniqueCode, ca hai lan se cung mot ma va dong
        // assert nay se bat duoc — khac voi test cu chi dem so lan goi.
        assertThat(codes.get(0)).isNotEqualTo(codes.get(1));
        assertThat(r.code()).hasSize(12).isEqualTo(codes.get(1));
        verify(visitors, times(1)).save(any());
    }

    @Test
    void duplicateCodeThreeTimesThrowsInsteadOfLoopingForever() {
        when(residents.findByUserId(any())).thenReturn(Optional.of(residentA1101));
        when(visitors.existsByCode(any())).thenReturn(true);

        assertThatThrownBy(() -> visitorService.register(createRequest(null), "RESIDENT", UUID.randomUUID()))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus())
                .isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);

        verify(visitors, times(3)).existsByCode(any());
        verify(visitors, never()).save(any());
    }

    @Test
    void myVisitsOnlyForResident_notManagerOrSecurity() {
        assertThatThrownBy(() -> visitorService.myVisits("MANAGER", UUID.randomUUID(), null, null))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void myVisitsReturnsOwnInvitesPlusWalkInsOfOwnApartment() {
        // Khach do cu dan khac CUNG CAN moi thi khong thay; khach vang lai cua can thi thay,
        // vi nguoi nao trong can cung xac nhan duoc (spec 2026-10-02 muc 5.1).
        UUID userId = UUID.randomUUID();
        when(residents.findByUserId(userId)).thenReturn(Optional.of(residentA1101));
        when(visitors.findMine(eq(residentA1101.getId()), eq("A1-101"), any()))
                .thenReturn(new PageImpl<>(List.of()));

        visitorService.myVisits("RESIDENT", userId, null, null);

        verify(visitors).findMine(eq(residentA1101.getId()), eq("A1-101"), any());
    }

    @Test
    void findAllForManagerAndSecurity_notResident() {
        assertThatThrownBy(() ->
                visitorService.findAll("RESIDENT", null, null, null, null, null, null, null))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void findAllLetsManagerSeeEverything() {
        Visitor visit = visitorInvitedBy(UUID.randomUUID());
        when(visitors.findByFilter(any(), any(), any(), any(), any(), any()))
                .thenReturn(new PageImpl<>(List.of(visit)));

        PageResponse<VisitorResponse> result = visitorService.findAll(
                "MANAGER", "A1-101", null, null, null, null, null, null);

        assertThat(result.items()).hasSize(1);
        assertThat(result.items().get(0).code()).isEqualTo(visit.getCode());
    }

    @Test
    void findAllChoDuyetBoLuotDaHetHan() {
        // Loc "Cho duyet" ma van tra luot da qua gio ket thuc thi quan ly thay nhan "Het han"
        // kem nut Duyet/Tu choi: chan duoi cua khoang hieu luc phai la "bay gio".
        when(visitors.findByFilter(any(), any(), any(), any(), any(), any()))
                .thenReturn(new PageImpl<>(List.of()));
        Instant before = Instant.now();

        visitorService.findAll("MANAGER", null, "CHO_DUYET", "CU_DAN", null, null, null, null);

        ArgumentCaptor<Instant> from = ArgumentCaptor.forClass(Instant.class);
        verify(visitors).findByFilter(isNull(), eq("CHO_DUYET"), eq("CU_DAN"), from.capture(), any(), any());
        assertThat(from.getValue()).isAfterOrEqualTo(before);
    }

    @Test
    void findAllTrangThaiKhacVanThayLuotCu() {
        when(visitors.findByFilter(any(), any(), any(), any(), any(), any()))
                .thenReturn(new PageImpl<>(List.of()));
        Instant from = Instant.parse("2026-01-01T00:00:00Z");

        visitorService.findAll("MANAGER", null, "HIEU_LUC", null, from, null, null, null);
        visitorService.findAll("MANAGER", null, null, null, null, null, null, null);

        verify(visitors).findByFilter(isNull(), eq("HIEU_LUC"), isNull(), eq(from), any(), any());
        verify(visitors).findByFilter(isNull(), isNull(), isNull(),
                argThat(f -> f.isBefore(Instant.parse("2000-01-01T00:00:00Z"))), any(), any());
    }

    @Test
    void managerApprovesExpiredVisit_409() {
        Visitor v = new Visitor("HETHAN000001", "Khach Het Han", null, null, "A1-101",
                UUID.randomUUID(), "CU_DAN", Instant.now().minusSeconds(7200),
                Instant.now().minusSeconds(60), null);
        when(visitors.findById(v.getId())).thenReturn(Optional.of(v));

        assertThatThrownBy(() -> visitorService.decide(v.getId(),
                new DecideVisitorRequest("DUYET", null, null), "MANAGER", UUID.randomUUID()))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus())
                .isEqualTo(HttpStatus.CONFLICT);
        verify(visitors, never()).decideIfPending(any(), any(), any(), any(), any(), any(), any());
    }

    private static Resident activeWithAccount(String name, String cccd) {
        Resident r = new Resident(name, "A1", "A1-101", "0902222222", null,
                cccd, "FEMALE", "ACTIVE", LocalDate.of(2022, 3, 15), null);
        r.setUserId(UUID.randomUUID());
        return r;
    }

    private final Resident residentMovedOut = new Resident(
            "Le Van C", "A1", "A1-101", "0903333333", null,
            "001234567899", "MALE", "MOVED_OUT", LocalDate.of(2020, 1, 1), null);

    @Test
    void guardRegisterSavesOneNotificationPerApartment_notPerResident() {
        when(residents.findAllByApartmentCodeAndStatus("A1-101", "ACTIVE"))
                .thenReturn(List.of(activeWithAccount("Tran Thi B", "001234567891"),
                        activeWithAccount("Pham Van D", "001234567892"), residentA1101));

        visitorService.register(createRequest("A1-101"), "SECURITY", UUID.randomUUID());

        verify(notifications, times(1)).save(argThat(n ->
                n.getUserId() == null
                        && "PERSONAL".equals(n.getAudience())
                        && "VISITOR_CONFIRMATION".equals(n.getType())
                        && "A1-101".equals(n.getApartmentCode())));
        verifyNoMoreInteractions(notifications);
    }

    @Test
    void managerRegisterWalkInAlsoNotifiesApartment() {
        when(residents.findAllByApartmentCodeAndStatus("A1-101", "ACTIVE"))
                .thenReturn(List.of(activeWithAccount("Tran Thi B", "001234567891")));

        visitorService.register(createRequest("A1-101"), "MANAGER", UUID.randomUUID());

        verify(notifications, times(1)).save(argThat(n -> n.getUserId() == null
                && "A1-101".equals(n.getApartmentCode())));
        verifyNoMoreInteractions(notifications);
    }

    @Test
    void guardRegisterSavesNothingWhenNoResidentHasAccount() {
        when(residents.findAllByApartmentCodeAndStatus("A1-101", "ACTIVE"))
                .thenReturn(List.of(residentA1101)); // userId null

        visitorService.register(createRequest("A1-101"), "SECURITY", UUID.randomUUID());

        verify(notifications, never()).save(any());
    }

    @Test
    void movedOutResidentCannotDecideWalkInOfFormerApartment_404() {
        Visitor v = walkIn("A1-101");
        when(visitors.findById(v.getId())).thenReturn(Optional.of(v));
        when(residents.findByUserId(any())).thenReturn(Optional.of(residentMovedOut));

        assertThatThrownBy(() -> visitorService.decide(v.getId(),
                new DecideVisitorRequest("DUYET", null, null), "RESIDENT", UUID.randomUUID()))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus())
                .isEqualTo(HttpStatus.NOT_FOUND);
        verify(visitors, never()).decideIfPending(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void movedOutResidentMyVisitsForbidden_403() {
        when(residents.findByUserId(any())).thenReturn(Optional.of(residentMovedOut));

        assertThatThrownBy(() -> visitorService.myVisits("RESIDENT", UUID.randomUUID(), null, null))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void movedOutResidentRegisterForbidden_403() {
        when(residents.findByUserId(any())).thenReturn(Optional.of(residentMovedOut));

        assertThatThrownBy(() -> visitorService.register(createRequest(null), "RESIDENT", UUID.randomUUID()))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void residentRegisterDoesNotNotify() {
        when(residents.findByUserId(any())).thenReturn(Optional.of(residentA1101));

        visitorService.register(createRequest(null), "RESIDENT", UUID.randomUUID());

        verify(notifications, never()).save(any());
    }

    // ---- decide (spec 2026-10-02 muc 3.1) -------------------------------------------------

    private static Visitor walkIn(String apartmentCode) {
        return new Visitor("WALKIN000001", "Khach Vang Lai", "0908888888", null, apartmentCode,
                null, "BAO_VE", Instant.now().minusSeconds(3600),
                Instant.now().plusSeconds(8 * 3600), null); // con hieu luc: luot het han bi chan duyet
    }

    /** Lan doc dau tra {@code v} (CHO_DUYET); lan doc lai sau UPDATE tra ban da o trang thai {@code after}. */
    private void stubDecideSucceeds(Visitor v, String after) {
        Visitor fresh = new Visitor(v.getCode(), v.getFullName(), v.getPhoneNumber(), v.getPlateNumber(),
                v.getApartmentCode(), v.getInviterId(), v.getCreatedBy(), v.getValidFrom(), v.getValidTo(),
                v.getNote());
        fresh.setStatus(after);
        when(visitors.findById(v.getId())).thenReturn(Optional.of(v), Optional.of(fresh));
        when(visitors.decideIfPending(eq(v.getId()), anyString(), anyString(), any(), any(), any(), any()))
                .thenReturn(1);
    }

    @Test
    void managerApprovesResidentInvite_methodQuanLy_emitsApproved() {
        Visitor v = visitorInvitedBy(UUID.randomUUID());
        stubDecideSucceeds(v, "HIEU_LUC");
        UUID managerUser = UUID.randomUUID();

        VisitorResponse resp = visitorService.decide(v.getId(),
                new DecideVisitorRequest("DUYET", null, null), "MANAGER", managerUser);

        assertThat(resp.status()).isEqualTo("HIEU_LUC");

        verify(visitors).decideIfPending(eq(v.getId()), eq("HIEU_LUC"), eq("QUAN_LY"), eq(managerUser),
                any(), isNull(), isNull());
        verify(outbox).record(argThat(e -> ((VisitorEvent) e).eventType().equals("visitor.approved")));
    }

    @Test
    void residentCannotApproveResidentInvite_403() {
        Visitor v = visitorInvitedBy(UUID.randomUUID());
        when(visitors.findById(v.getId())).thenReturn(Optional.of(v));

        assertThatThrownBy(() -> visitorService.decide(v.getId(),
                new DecideVisitorRequest("DUYET", null, null), "RESIDENT", UUID.randomUUID()))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus())
                .isEqualTo(HttpStatus.FORBIDDEN);
        verify(visitors, never()).decideIfPending(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void guardCannotApproveResidentInvite_403() {
        Visitor v = visitorInvitedBy(UUID.randomUUID());
        when(visitors.findById(v.getId())).thenReturn(Optional.of(v));

        assertThatThrownBy(() -> visitorService.decide(v.getId(),
                new DecideVisitorRequest("DUYET", null, "da goi"), "SECURITY", UUID.randomUUID()))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void residentOfSameApartmentApprovesWalkIn_methodCuDan() {
        Visitor v = walkIn("A1-101");
        stubDecideSucceeds(v, "HIEU_LUC");
        UUID residentUser = UUID.randomUUID();
        when(residents.findByUserId(residentUser)).thenReturn(Optional.of(residentA1101));

        visitorService.decide(v.getId(), new DecideVisitorRequest("DUYET", null, null), "RESIDENT", residentUser);

        verify(visitors).decideIfPending(eq(v.getId()), eq("HIEU_LUC"), eq("CU_DAN"), eq(residentUser),
                any(), isNull(), isNull());
    }

    @Test
    void residentOfOtherApartmentGets404_notLeakingExistence() {
        Visitor v = walkIn("B2-305");
        when(visitors.findById(v.getId())).thenReturn(Optional.of(v));
        when(residents.findByUserId(any())).thenReturn(Optional.of(residentA1101));

        assertThatThrownBy(() -> visitorService.decide(v.getId(),
                new DecideVisitorRequest("DUYET", null, null), "RESIDENT", UUID.randomUUID()))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void guardOverrideRequiresNote_400() {
        Visitor v = walkIn("A1-101");
        when(visitors.findById(v.getId())).thenReturn(Optional.of(v));

        assertThatThrownBy(() -> visitorService.decide(v.getId(),
                new DecideVisitorRequest("DUYET", null, "  "), "SECURITY", UUID.randomUUID()))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void guardOverrideWithNote_methodBaoVeGoiDien_noteSaved() {
        Visitor v = walkIn("A1-101");
        stubDecideSucceeds(v, "HIEU_LUC");

        visitorService.decide(v.getId(), new DecideVisitorRequest("DUYET", null, "da goi chi Lan 0905"),
                "SECURITY", UUID.randomUUID());

        verify(visitors).decideIfPending(eq(v.getId()), eq("HIEU_LUC"), eq("BAO_VE_GOI_DIEN"), any(),
                any(), isNull(), eq("da goi chi Lan 0905"));
    }

    @Test
    void managerCannotDecideWalkIn_403() {
        Visitor v = walkIn("A1-101");
        when(visitors.findById(v.getId())).thenReturn(Optional.of(v));

        assertThatThrownBy(() -> visitorService.decide(v.getId(),
                new DecideVisitorRequest("DUYET", null, null), "MANAGER", UUID.randomUUID()))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void rejectRequiresReason_400() {
        Visitor v = visitorInvitedBy(UUID.randomUUID());
        when(visitors.findById(v.getId())).thenReturn(Optional.of(v));

        assertThatThrownBy(() -> visitorService.decide(v.getId(),
                new DecideVisitorRequest("TU_CHOI", null, null), "MANAGER", UUID.randomUUID()))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void rejectWithReason_statusTuChoi_emitsRejected() {
        Visitor v = visitorInvitedBy(UUID.randomUUID());
        stubDecideSucceeds(v, "TU_CHOI");

        VisitorResponse resp = visitorService.decide(v.getId(),
                new DecideVisitorRequest("TU_CHOI", "khong quen biet", null), "MANAGER", UUID.randomUUID());

        assertThat(resp.status()).isEqualTo("TU_CHOI");

        verify(visitors).decideIfPending(eq(v.getId()), eq("TU_CHOI"), eq("QUAN_LY"), any(), any(),
                eq("khong quen biet"), isNull());
        verify(outbox).record(argThat(e -> ((VisitorEvent) e).eventType().equals("visitor.rejected")));
    }

    // ---- thong bao cho nguoi moi khi quan ly quyet dinh ----------------------------------

    /** Ho so cu dan da gan tai khoan {@code userId}, tra ve khi tim theo {@code residentId}. */
    private void stubInviter(UUID residentId, UUID userId) {
        Resident inviter = new Resident("Nguyen Van A", "A1", "A1-101", "0901111111", null,
                "001234567890", "MALE", "ACTIVE", LocalDate.of(2022, 3, 15), null);
        inviter.setUserId(userId);
        when(residents.findById(residentId)).thenReturn(Optional.of(inviter));
    }

    @Test
    void managerApproves_notifiesOnlyInviterAccount() {
        UUID inviterResident = UUID.randomUUID();
        UUID inviterUser = UUID.randomUUID();
        Visitor v = visitorInvitedBy(inviterResident);
        stubDecideSucceeds(v, "HIEU_LUC");
        stubInviter(inviterResident, inviterUser);

        visitorService.decide(v.getId(), new DecideVisitorRequest("DUYET", null, null), "MANAGER", UUID.randomUUID());

        // userId chu khong apartmentCode: nguoi khac cung can khong can biet ai moi khach.
        verify(notifications).save(argThat(n -> "PERSONAL".equals(n.getAudience())
                && inviterUser.equals(n.getUserId()) && n.getApartmentCode() == null
                && n.getContent().contains("Nguyen Van Khach")));
    }

    @Test
    void managerRejects_notificationCarriesReason() {
        UUID inviterResident = UUID.randomUUID();
        UUID inviterUser = UUID.randomUUID();
        Visitor v = visitorInvitedBy(inviterResident);
        stubDecideSucceeds(v, "TU_CHOI");
        stubInviter(inviterResident, inviterUser);

        visitorService.decide(v.getId(), new DecideVisitorRequest("TU_CHOI", "khong quen biet", null),
                "MANAGER", UUID.randomUUID());

        verify(notifications).save(argThat(n -> inviterUser.equals(n.getUserId())
                && n.getContent().contains("khong quen biet")));
    }

    @Test
    void inviterWithoutAccount_noNotification() {
        UUID inviterResident = UUID.randomUUID();
        Visitor v = visitorInvitedBy(inviterResident);
        stubDecideSucceeds(v, "HIEU_LUC");
        stubInviter(inviterResident, null);

        visitorService.decide(v.getId(), new DecideVisitorRequest("DUYET", null, null), "MANAGER", UUID.randomUUID());

        verifyNoInteractions(notifications);
    }

    @Test
    void residentConfirmsWalkIn_noNotificationToSelf() {
        Visitor v = walkIn("A1-101");
        stubDecideSucceeds(v, "HIEU_LUC");
        UUID residentUser = UUID.randomUUID();
        when(residents.findByUserId(residentUser)).thenReturn(Optional.of(residentA1101));

        visitorService.decide(v.getId(), new DecideVisitorRequest("DUYET", null, null), "RESIDENT", residentUser);

        verifyNoInteractions(notifications);
    }

    @Test
    void invalidDecisionValue_400() {
        Visitor v = visitorInvitedBy(UUID.randomUUID());
        when(visitors.findById(v.getId())).thenReturn(Optional.of(v));

        assertThatThrownBy(() -> visitorService.decide(v.getId(),
                new DecideVisitorRequest("APPROVED", null, null), "MANAGER", UUID.randomUUID()))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void alreadyDecided_409_andNoEvent() {
        Visitor v = visitorInvitedBy(UUID.randomUUID());
        when(visitors.findById(v.getId())).thenReturn(Optional.of(v));
        when(visitors.decideIfPending(any(), any(), any(), any(), any(), any(), any())).thenReturn(0);

        assertThatThrownBy(() -> visitorService.decide(v.getId(),
                new DecideVisitorRequest("DUYET", null, null), "MANAGER", UUID.randomUUID()))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus())
                .isEqualTo(HttpStatus.CONFLICT);
        verify(outbox, never()).record(any());
    }

    // ---- huy: SECURITY chi huy duoc khach vang lai -------------------------------------------

    @Test
    void guardCancelsWalkIn_ok() {
        Visitor v = walkIn("A1-101");
        Visitor cancelled = walkIn("A1-101");
        cancelled.setStatus("DA_HUY");
        when(visitors.findById(v.getId())).thenReturn(Optional.of(v), Optional.of(cancelled));
        when(visitors.cancelIfActive(v.getId())).thenReturn(1);

        visitorService.cancel(v.getId(), "SECURITY", UUID.randomUUID());

        verify(visitors).cancelIfActive(v.getId());
        verify(outbox).record(argThat(e -> ((VisitorEvent) e).eventType().equals("visitor.cancelled")));
    }

    @Test
    void cancelRejectedOrCancelledVisit_409() {
        Visitor v = walkIn("A1-101");
        v.setStatus("TU_CHOI");
        when(visitors.findById(v.getId())).thenReturn(Optional.of(v));
        when(visitors.cancelIfActive(v.getId())).thenReturn(0);

        assertThatThrownBy(() -> visitorService.cancel(v.getId(), "SECURITY", UUID.randomUUID()))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus())
                .isEqualTo(HttpStatus.CONFLICT);
        verify(outbox, never()).record(any());
    }
}
