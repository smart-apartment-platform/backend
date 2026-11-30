package vn.edu.srp.residence.service;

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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import vn.edu.srp.residence.exception.ApiException;
import vn.edu.srp.residence.entity.Household;
import vn.edu.srp.residence.entity.HouseholdInvite;
import vn.edu.srp.residence.repository.HouseholdInviteRepository;
import vn.edu.srp.residence.entity.HouseholdMember;
import vn.edu.srp.residence.dto.HouseholdPortalDto;
import vn.edu.srp.residence.repository.HouseholdRepository;
import vn.edu.srp.residence.entity.Resident;
import vn.edu.srp.residence.event.ResidentEvent;
import vn.edu.srp.residence.entity.ResidentNotification;
import vn.edu.srp.residence.repository.ResidentNotificationRepository;
import vn.edu.srp.residence.repository.ResidentRepository;

/** Chu ho moi thanh vien tao tai khoan: ma moi lien ket tai khoan moi voi ho so co san. */
@ExtendWith(MockitoExtension.class)
class HouseholdInviteServiceTest {

    @Mock HouseholdInviteRepository invites;
    @Mock ResidentRepository residents;
    @Mock HouseholdRepository households;
    @Mock ResidentNotificationRepository notifications;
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

    private static final LocalDate DOB = LocalDate.of(2010, 1, 1);

    /** Thanh vien khong tai khoan trong ho, co ma con han. */
    private Resident conCoMa(HouseholdInvite[] ra, Instant han) {
        Resident con = cuDan("Nguyen Van Be", null);
        thanhVien(con, false, "CHILD");
        lenient().when(households.findByResidentIdAndStatus(con.getId(), "APPROVED")).thenReturn(java.util.List.of(ho));
        HouseholdInvite moi = new HouseholdInvite("ABCD2345EF", con.getId(), chuHoUserId, han);
        lenient().when(invites.findById("ABCD2345EF")).thenReturn(Optional.of(moi));
        ra[0] = moi;
        return con;
    }

    @Test
    void ma_hop_le_va_dung_ngay_sinh_gan_user_id_va_bao_chu_ho() {
        HouseholdInvite[] moi = new HouseholdInvite[1];
        Resident con = conCoMa(moi, Instant.now().plus(Duration.ofDays(1)));
        UUID userMoi = UUID.randomUUID();
        when(invites.dungMa(eq("ABCD2345EF"), any())).thenReturn(1);
        when(residents.ganUserIdNeuTrong(con.getId(), userMoi)).thenReturn(1);

        String loi = service.lienKet(" abcd2345ef ", userMoi, DOB);

        assertThat(loi).isNull();
        verify(residents).ganUserIdNeuTrong(con.getId(), userMoi);
        verify(outbox).record(any(ResidentEvent.class));
        ArgumentCaptor<ResidentNotification> tb = ArgumentCaptor.forClass(ResidentNotification.class);
        verify(notifications).save(tb.capture());
        assertThat(tb.getValue().getUserId()).isEqualTo(chuHoUserId);
        assertThat(tb.getValue().getContent()).contains("Nguyen Van Be").contains("mã mời");
    }

    @Test
    void sai_ngay_sinh_thi_khong_lien_ket_va_khong_danh_dau_ma() {
        HouseholdInvite[] moi = new HouseholdInvite[1];
        conCoMa(moi, Instant.now().plus(Duration.ofDays(1)));

        assertThat(service.lienKet("ABCD2345EF", UUID.randomUUID(), LocalDate.of(2011, 1, 1))).contains("ngay sinh");
        assertThat(service.lienKet("ABCD2345EF", UUID.randomUUID(), null)).contains("ngay sinh");
        verify(invites, never()).dungMa(any(), any());
        verify(residents, never()).ganUserIdNeuTrong(any(), any());
    }

    @Test
    void thua_cuoc_dung_ma_thi_khong_lien_ket() {
        HouseholdInvite[] moi = new HouseholdInvite[1];
        conCoMa(moi, Instant.now().plus(Duration.ofDays(1)));
        when(invites.dungMa(eq("ABCD2345EF"), any())).thenReturn(0);

        assertThat(service.lienKet("ABCD2345EF", UUID.randomUUID(), DOB)).isNotNull();
        verify(residents, never()).ganUserIdNeuTrong(any(), any());
        verify(outbox, never()).record(any());
    }

    @Test
    void ho_so_vua_bi_gan_tai_khoan_khac_thi_tra_lai_ma() {
        HouseholdInvite[] moi = new HouseholdInvite[1];
        Resident con = conCoMa(moi, Instant.now().plus(Duration.ofDays(1)));
        when(invites.dungMa(eq("ABCD2345EF"), any())).thenReturn(1);
        when(residents.ganUserIdNeuTrong(eq(con.getId()), any())).thenReturn(0);

        assertThat(service.lienKet("ABCD2345EF", UUID.randomUUID(), DOB)).isNotNull();
        verify(invites).traMa("ABCD2345EF");
        verify(outbox, never()).record(any());
    }

    @Test
    void ma_het_han_thi_khong_lien_ket() {
        HouseholdInvite[] moi = new HouseholdInvite[1];
        conCoMa(moi, Instant.now().minusSeconds(5));

        assertThat(service.lienKet("ABCD2345EF", UUID.randomUUID(), DOB)).isNotNull();
        verify(invites, never()).dungMa(any(), any());
    }

    @Test
    void ma_da_dung_thi_khong_lien_ket() {
        HouseholdInvite[] moi = new HouseholdInvite[1];
        conCoMa(moi, Instant.now().plus(Duration.ofDays(1)));
        moi[0].markUsed(Instant.now());

        assertThat(service.lienKet("ABCD2345EF", UUID.randomUUID(), DOB)).isNotNull();
        verify(invites, never()).dungMa(any(), any());
    }

    @Test
    void ma_khong_ton_tai_thi_khong_lien_ket() {
        when(invites.findById("ZZZZZZZZZZ")).thenReturn(Optional.empty());

        assertThat(service.lienKet("ZZZZZZZZZZ", UUID.randomUUID(), DOB)).isNotNull();
        verify(invites, never()).dungMa(any(), any());
    }

    @Test
    void chu_ho_tao_ma_cho_thanh_vien_can_khac_thi_404() {
        Household hoKhac = new Household("A1-202", LocalDate.of(2023, 1, 1), "APPROVED");
        HouseholdMember la = new HouseholdMember("Le Van C", false, "CHILD", DOB, null, null);
        la.setResidentId(UUID.randomUUID());
        hoKhac.addMember(la);

        assertThatThrownBy(() -> service.taoMa(chuHoUserId, la.getId()))
                .satisfies(t -> assertThat(status(t)).isEqualTo(404));
        verify(invites, never()).save(any());
    }

    @Test
    void kiem_tra_truoc_dang_ky_hop_le_thi_null_va_khong_danh_dau_ma() {
        HouseholdInvite[] moi = new HouseholdInvite[1];
        conCoMa(moi, Instant.now().plus(Duration.ofDays(1)));

        assertThat(service.kiemTra(" abcd2345ef ", DOB)).isNull();
        verify(invites, never()).dungMa(any(), any());
        verify(residents, never()).ganUserIdNeuTrong(any(), any());
    }

    @Test
    void kiem_tra_sai_ngay_sinh_va_ma_khong_ton_tai_tra_cung_mot_cau() {
        HouseholdInvite[] moi = new HouseholdInvite[1];
        conCoMa(moi, Instant.now().plus(Duration.ofDays(1)));
        when(invites.findById("ZZZZZZZZZZ")).thenReturn(Optional.empty());

        String saiNgay = service.kiemTra("ABCD2345EF", LocalDate.of(2004, 11, 30));
        assertThat(saiNgay).isEqualTo("ma moi hoac ngay sinh khong dung");
        assertThat(service.kiemTra("ZZZZZZZZZZ", DOB)).isEqualTo(saiNgay);
    }

    @Test
    void kiem_tra_ma_het_han_hoac_da_dung_thi_bao_ro() {
        HouseholdInvite[] moi = new HouseholdInvite[1];
        conCoMa(moi, Instant.now().minusSeconds(5));
        assertThat(service.kiemTra("ABCD2345EF", DOB)).contains("het han");

        moi[0].markUsed(Instant.now());
        assertThat(service.kiemTra("ABCD2345EF", DOB)).contains("da duoc su dung");
    }
}
