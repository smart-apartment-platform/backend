package vn.edu.srp.residence;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import vn.edu.srp.common.outbox.OutboxRecorder;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Chu ho moi thanh vien tao tai khoan: ma moi lien ket tai khoan moi voi ho so co san. */
@ExtendWith(MockitoExtension.class)
class HouseholdInviteServiceTest {

    @Mock HouseholdInviteRepository invites;
    @Mock ResidentRepository residents;
    @Mock HouseholdRepository households;
    @Mock OutboxRecorder outbox;
    @InjectMocks HouseholdInviteService service;

    UUID chuHoUserId = UUID.randomUUID();
    Resident chuHo;
    Household ho;

    @BeforeEach
    void setUp() {
        chuHo = cuDan("Nguyen Van A", "001234567890");
        chuHo.setUserId(chuHoUserId);
        ho = new Household("A1-101", LocalDate.of(2023, 1, 1), "APPROVED");
        thanhVien(chuHo, true, null);
        lenient().when(residents.findByUserId(chuHoUserId)).thenReturn(Optional.of(chuHo));
        lenient().when(households.findFirstByApartmentCodeAndStatusOrderByCreatedAtDesc("A1-101", "APPROVED"))
                .thenReturn(Optional.of(ho));
        lenient().when(invites.save(any(HouseholdInvite.class))).thenAnswer(i -> i.getArgument(0));
        lenient().when(residents.save(any(Resident.class))).thenAnswer(i -> i.getArgument(0));
    }

    private static Resident cuDan(String ten, String cccd) {
        return new Resident(ten, "A1", "A1-101", null, null, cccd, "MALE", "ACTIVE", LocalDate.of(2024, 1, 1), null);
    }

    private HouseholdMember thanhVien(Resident r, boolean laChuHo, String quanHe) {
        HouseholdMember m = new HouseholdMember(r.getFullName(), laChuHo, quanHe, LocalDate.of(2010, 1, 1), null, null);
        m.setResidentId(r.getId());
        ho.addMember(m);
        lenient().when(residents.findById(r.getId())).thenReturn(Optional.of(r));
        return m;
    }

    private static int status(Throwable t) { return ((ApiException) t).getStatus().value(); }

    @Test
    void chu_ho_tao_ma_moi_han_7_ngay_va_vo_hieu_ma_cu() {
        Resident con = cuDan("Nguyen Van Be", null);
        HouseholdMember m = thanhVien(con, false, "CHILD");

        HouseholdPortalDto.Invite kq = service.taoMa(chuHoUserId, m.getId());

        assertThat(kq.code()).hasSizeBetween(8, 12).matches("[A-Z0-9]+");
        assertThat(kq.expiresAt()).isCloseTo(Instant.now().plus(Duration.ofDays(7)), within(Duration.ofMinutes(1)));
        verify(invites).deleteUnusedByResidentId(con.getId());
        ArgumentCaptor<HouseholdInvite> luu = ArgumentCaptor.forClass(HouseholdInvite.class);
        verify(invites).save(luu.capture());
        assertThat(luu.getValue().getResidentId()).isEqualTo(con.getId());
        assertThat(luu.getValue().getCreatedBy()).isEqualTo(chuHoUserId);
    }

    @Test
    void moi_thanh_vien_da_co_tai_khoan_thi_409() {
        Resident vo = cuDan("Tran Thi B", "001234567891");
        vo.setUserId(UUID.randomUUID());
        HouseholdMember m = thanhVien(vo, false, "SPOUSE");

        assertThatThrownBy(() -> service.taoMa(chuHoUserId, m.getId()))
                .satisfies(t -> assertThat(status(t)).isEqualTo(409));
    }

    @Test
    void khong_phai_chu_ho_tao_ma_thi_403() {
        UUID userId = UUID.randomUUID();
        Resident vo = cuDan("Tran Thi B", "001234567891");
        vo.setUserId(userId);
        thanhVien(vo, false, "SPOUSE");
        when(residents.findByUserId(userId)).thenReturn(Optional.of(vo));
        Resident con = cuDan("Nguyen Van Be", null);
        HouseholdMember m = thanhVien(con, false, "CHILD");

        assertThatThrownBy(() -> service.taoMa(userId, m.getId()))
                .satisfies(t -> assertThat(status(t)).isEqualTo(403));
    }

    @Test
    void ma_hop_le_gan_user_id_cho_ho_so_cu_va_danh_dau_da_dung() {
        Resident con = cuDan("Nguyen Van Be", null);
        lenient().when(residents.findById(con.getId())).thenReturn(Optional.of(con));
        HouseholdInvite moi = new HouseholdInvite("ABCD2345EF", con.getId(), chuHoUserId, Instant.now().plus(Duration.ofDays(1)));
        when(invites.findById("ABCD2345EF")).thenReturn(Optional.of(moi));
        UUID userMoi = UUID.randomUUID();

        String loi = service.lienKet(" abcd2345ef ", userMoi);

        assertThat(loi).isNull();
        assertThat(con.getUserId()).isEqualTo(userMoi);
        assertThat(moi.getUsedAt()).isNotNull();
        verify(residents).save(con);
        verify(outbox).record(any(ResidentEvent.class));
    }

    @Test
    void ma_het_han_thi_khong_lien_ket() {
        Resident con = cuDan("Nguyen Van Be", null);
        HouseholdInvite moi = new HouseholdInvite("ABCD2345EF", con.getId(), chuHoUserId, Instant.now().minusSeconds(5));
        when(invites.findById("ABCD2345EF")).thenReturn(Optional.of(moi));

        assertThat(service.lienKet("ABCD2345EF", UUID.randomUUID())).isNotNull();
        assertThat(con.getUserId()).isNull();
        verify(residents, never()).save(any());
    }

    @Test
    void ma_da_dung_thi_khong_lien_ket() {
        Resident con = cuDan("Nguyen Van Be", null);
        HouseholdInvite moi = new HouseholdInvite("ABCD2345EF", con.getId(), chuHoUserId, Instant.now().plus(Duration.ofDays(1)));
        moi.markUsed(Instant.now());
        when(invites.findById("ABCD2345EF")).thenReturn(Optional.of(moi));

        assertThat(service.lienKet("ABCD2345EF", UUID.randomUUID())).isNotNull();
        verify(residents, never()).save(any());
    }

    @Test
    void ma_khong_ton_tai_thi_khong_lien_ket() {
        when(invites.findById("ZZZZZZZZZZ")).thenReturn(Optional.empty());

        assertThat(service.lienKet("ZZZZZZZZZZ", UUID.randomUUID())).isNotNull();
        verify(residents, never()).save(any());
    }
}
