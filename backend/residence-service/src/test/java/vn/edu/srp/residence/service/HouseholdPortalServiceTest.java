package vn.edu.srp.residence.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.multipart.MultipartFile;
import vn.edu.srp.common.outbox.OutboxRecorder;
import vn.edu.srp.residence.dto.FaceEnrollResult;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import vn.edu.srp.residence.exception.ApiException;
import vn.edu.srp.residence.entity.Household;
import vn.edu.srp.residence.entity.HouseholdMember;
import vn.edu.srp.residence.dto.HouseholdPortalDto;
import vn.edu.srp.residence.repository.HouseholdRepository;
import vn.edu.srp.residence.entity.Resident;
import vn.edu.srp.residence.repository.ResidentRepository;

/**
 * Chu ho quan ly thanh vien trong so ho: them nguoi khong CCCD, dang ky khuon mat thay,
 * loai thanh vien (xoa vector truoc, roi moi doi DB).
 */
@ExtendWith(MockitoExtension.class)
class HouseholdPortalServiceTest {

    @Mock ResidentRepository residents;
    @Mock HouseholdRepository households;
    @Mock FaceEnrollService faces;
    @Mock OutboxRecorder outbox;
    @Mock PlatformTransactionManager tx;
    @InjectMocks HouseholdPortalService service;

    UUID chuHoUserId = UUID.randomUUID();
    Resident chuHo;
    Household ho;
    HouseholdMember chuHoMember;

    @BeforeEach
    void setUp() {
        chuHo = cuDan("Nguyen Van A", "A1-101", "001234567890");
        chuHo.setUserId(chuHoUserId);
        ho = new Household("A1-101", LocalDate.of(2023, 1, 1), "APPROVED");
        chuHoMember = thanhVien(ho, chuHo, true, null);
        lenient().when(residents.findByUserId(chuHoUserId)).thenReturn(Optional.of(chuHo));
        lenient().when(households.findFirstByApartmentCodeAndStatusOrderByCreatedAtDesc("A1-101", "APPROVED"))
                .thenReturn(Optional.of(ho));
        lenient().when(residents.save(any(Resident.class))).thenAnswer(i -> i.getArgument(0));
        lenient().when(residents.saveAndFlush(any(Resident.class))).thenAnswer(i -> i.getArgument(0));
        lenient().when(households.save(any(Household.class))).thenAnswer(i -> i.getArgument(0));
    }

    private static Resident cuDan(String ten, String can, String cccd) {
        return new Resident(ten, "A1", can, null, null, cccd, "MALE", "ACTIVE", LocalDate.of(2024, 1, 1), null);
    }

    private HouseholdMember thanhVien(Household h, Resident r, boolean laChuHo, String quanHe) {
        HouseholdMember m = new HouseholdMember(r.getFullName(), laChuHo, quanHe, LocalDate.of(2015, 1, 1), null, null);
        m.setResidentId(r.getId());
        h.addMember(m);
        lenient().when(residents.findById(r.getId())).thenReturn(Optional.of(r));
        return m;
    }

    private static HouseholdPortalDto.AddMemberRequest themCon(String cccd) {
        return new HouseholdPortalDto.AddMemberRequest("Nguyen Van Be", "CHILD", LocalDate.of(2018, 3, 3), "MALE", cccd, null);
    }

    private static int status(Throwable t) {
        return ((ApiException) t).getStatus().value();
    }

    private static List<MultipartFile> anh() {
        return List.of(new MockMultipartFile("images", "a.jpg", "image/jpeg", new byte[]{1}));
    }

    @Test
    void xem_ho_gia_dinh_danh_dau_chu_ho_toi_tai_khoan_va_so_anh() {
        Resident con = cuDan("Nguyen Van Be", "A1-101", null);
        con.setFaceEnrolled(4, java.time.Instant.now());
        thanhVien(ho, con, false, "CHILD");
        when(residents.findAllById(any())).thenReturn(List.of(chuHo, con));

        HouseholdPortalDto.View v = service.xem(chuHoUserId);

        assertThat(v.apartmentCode()).isEqualTo("A1-101");
        assertThat(v.laChuHo()).isTrue();
        assertThat(v.members()).hasSize(2);
        HouseholdPortalDto.Member toi = v.members().get(0);
        assertThat(toi.isHead()).isTrue();
        assertThat(toi.laToi()).isTrue();
        assertThat(toi.coTaiKhoan()).isTrue();
        HouseholdPortalDto.Member be = v.members().get(1);
        assertThat(be.laToi()).isFalse();
        assertThat(be.coTaiKhoan()).isFalse();
        assertThat(be.soAnhKhuonMat()).isEqualTo(4);
    }

    @Test
    void chu_ho_them_thanh_vien_khong_cccd_tao_resident_va_member() {
        HouseholdPortalDto.Member m = service.themThanhVien(chuHoUserId, themCon(null));

        ArgumentCaptor<Resident> r = ArgumentCaptor.forClass(Resident.class);
        verify(residents).saveAndFlush(r.capture());
        assertThat(r.getValue().getIdCard()).isNull();
        assertThat(r.getValue().getApartmentCode()).isEqualTo("A1-101");
        assertThat(r.getValue().getBlock()).isEqualTo("A1");
        assertThat(r.getValue().getStatus()).isEqualTo("ACTIVE");
        assertThat(r.getValue().getUserId()).isNull();
        assertThat(r.getValue().getJoinDate()).isEqualTo(LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh")));
        assertThat(ho.getMembers()).hasSize(2);
        HouseholdMember moi = ho.getMembers().get(1);
        assertThat(moi.getResidentId()).isEqualTo(r.getValue().getId());
        assertThat(moi.isHead()).isFalse();
        assertThat(moi.getRelation()).isEqualTo("CHILD");
        assertThat(m.residentId()).isEqualTo(r.getValue().getId());
    }

    @Test
    void nguoi_khong_phai_chu_ho_them_thanh_vien_thi_403() {
        UUID userId = UUID.randomUUID();
        Resident vo = cuDan("Tran Thi B", "A1-101", "001234567891");
        vo.setUserId(userId);
        thanhVien(ho, vo, false, "SPOUSE");
        when(residents.findByUserId(userId)).thenReturn(Optional.of(vo));

        assertThatThrownBy(() -> service.themThanhVien(userId, themCon(null)))
                .satisfies(t -> assertThat(status(t)).isEqualTo(403));
        verify(residents, never()).saveAndFlush(any());
    }

    @Test
    void them_thanh_vien_cccd_da_ton_tai_thi_409() {
        when(residents.existsByIdCard("001234567899")).thenReturn(true);

        assertThatThrownBy(() -> service.themThanhVien(chuHoUserId, themCon("001234567899")))
                .satisfies(t -> assertThat(status(t)).isEqualTo(409));
    }

    @Test
    void them_thanh_vien_quan_he_sai_thi_400() {
        var req = new HouseholdPortalDto.AddMemberRequest("X", "BOSS", LocalDate.of(2018, 3, 3), "MALE", null, null);

        assertThatThrownBy(() -> service.themThanhVien(chuHoUserId, req))
                .satisfies(t -> assertThat(status(t)).isEqualTo(400));
    }

    @Test
    void chu_ho_dang_ky_mat_cho_thanh_vien_can_khac_thi_404() {
        Household hoKhac = new Household("A1-202", LocalDate.of(2023, 1, 1), "APPROVED");
        Resident nguoiLa = cuDan("Le Van C", "A1-202", null);
        HouseholdMember mLa = thanhVien(hoKhac, nguoiLa, false, "CHILD");

        assertThatThrownBy(() -> service.dangKyKhuonMat(chuHoUserId, mLa.getId(), anh(), true))
                .satisfies(t -> assertThat(status(t)).isEqualTo(404));
        verify(faces, never()).dangKy(any(Resident.class), anyList(), any());
    }

    @Test
    void dang_ky_mat_thieu_dong_y_thi_400() {
        Resident con = cuDan("Nguyen Van Be", "A1-101", null);
        HouseholdMember m = thanhVien(ho, con, false, "CHILD");

        assertThatThrownBy(() -> service.dangKyKhuonMat(chuHoUserId, m.getId(), anh(), null))
                .satisfies(t -> assertThat(status(t)).isEqualTo(400));
        assertThatThrownBy(() -> service.dangKyKhuonMat(chuHoUserId, m.getId(), anh(), false))
                .satisfies(t -> assertThat(status(t)).isEqualTo(400));
        verify(faces, never()).dangKy(any(Resident.class), anyList(), any());
    }

    @Test
    void chu_ho_dang_ky_mat_cho_thanh_vien_ghi_dong_y_va_nguoi_dang_ky() {
        Resident con = cuDan("Nguyen Van Be", "A1-101", null);
        HouseholdMember m = thanhVien(ho, con, false, "CHILD");
        FaceEnrollResult kq = new FaceEnrollResult(3, List.of(), 0.8, java.time.Instant.now());
        when(faces.dangKy(eq(con), anyList(), eq(chuHoUserId))).thenReturn(kq);

        assertThat(service.dangKyKhuonMat(chuHoUserId, m.getId(), anh(), true)).isSameAs(kq);
        assertThat(con.getFaceConsentAt()).isNotNull();
    }

    @Test
    void thanh_vien_thuong_khong_dang_ky_mat_cho_nguoi_khac_thi_403() {
        UUID userId = UUID.randomUUID();
        Resident vo = cuDan("Tran Thi B", "A1-101", "001234567891");
        vo.setUserId(userId);
        thanhVien(ho, vo, false, "SPOUSE");
        when(residents.findByUserId(userId)).thenReturn(Optional.of(vo));
        Resident con = cuDan("Nguyen Van Be", "A1-101", null);
        HouseholdMember m = thanhVien(ho, con, false, "CHILD");

        assertThatThrownBy(() -> service.dangKyKhuonMat(userId, m.getId(), anh(), true))
                .satisfies(t -> assertThat(status(t)).isEqualTo(403));
    }

    @Test
    void xoa_thanh_vien_co_tai_khoan_thi_409() {
        Resident vo = cuDan("Tran Thi B", "A1-101", "001234567891");
        vo.setUserId(UUID.randomUUID());
        HouseholdMember m = thanhVien(ho, vo, false, "SPOUSE");

        assertThatThrownBy(() -> service.xoaThanhVien(chuHoUserId, m.getId()))
                .satisfies(t -> assertThat(status(t)).isEqualTo(409));
        verify(faces, never()).xoaEmbedding(any());
    }

    @Test
    void khong_xoa_duoc_chu_ho() {
        assertThatThrownBy(() -> service.xoaThanhVien(chuHoUserId, chuHoMember.getId()))
                .satisfies(t -> assertThat(status(t)).isEqualTo(400));
    }

    @Test
    void xoa_thanh_vien_xoa_embedding_truoc_roi_moved_out() {
        Resident con = cuDan("Nguyen Van Be", "A1-101", null);
        con.setFaceEnrolled(3, java.time.Instant.now());
        HouseholdMember m = thanhVien(ho, con, false, "CHILD");

        service.xoaThanhVien(chuHoUserId, m.getId());

        InOrder thuTu = inOrder(faces, residents);
        thuTu.verify(faces).xoaEmbedding(con.getId());
        thuTu.verify(residents).save(con);
        assertThat(con.getStatus()).isEqualTo("MOVED_OUT");
        assertThat(con.getFaceEnrolledCount()).isZero();
        assertThat(ho.getMembers()).extracting(HouseholdMember::getId).doesNotContain(m.getId());
        verify(outbox).record(any());
    }

    @Test
    void ai_service_loi_khi_xoa_thanh_vien_thi_503_va_khong_doi_db() {
        Resident con = cuDan("Nguyen Van Be", "A1-101", null);
        con.setFaceEnrolled(3, java.time.Instant.now());
        HouseholdMember m = thanhVien(ho, con, false, "CHILD");
        doThrow(new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "ai chet")).when(faces).xoaEmbedding(con.getId());

        assertThatThrownBy(() -> service.xoaThanhVien(chuHoUserId, m.getId()))
                .satisfies(t -> assertThat(status(t)).isEqualTo(503));
        assertThat(con.getStatus()).isEqualTo("ACTIVE");
        assertThat(ho.getMembers()).contains(m);
        verify(residents, never()).save(any());
    }

    @Test
    void ai_service_loi_nhung_thanh_vien_chua_dang_ky_mat_thi_van_xoa_duoc() {
        Resident con = cuDan("Nguyen Van Be", "A1-101", null);
        HouseholdMember m = thanhVien(ho, con, false, "CHILD");
        doThrow(new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "ai chet")).when(faces).xoaEmbedding(con.getId());

        service.xoaThanhVien(chuHoUserId, m.getId());

        assertThat(con.getStatus()).isEqualTo("MOVED_OUT");
        assertThat(ho.getMembers()).extracting(HouseholdMember::getId).doesNotContain(m.getId());
        verify(outbox).record(any());
    }

    // --- IDOR / quyen / trang thai -------------------------------------------------

    private HouseholdMember thanhVienCanKhac() {
        Household hoKhac = new Household("A1-202", LocalDate.of(2023, 1, 1), "APPROVED");
        return thanhVien(hoKhac, cuDan("Le Van C", "A1-202", null), false, "CHILD");
    }

    private UUID voCoTaiKhoan() {
        UUID userId = UUID.randomUUID();
        Resident vo = cuDan("Tran Thi B", "A1-101", "001234567891");
        vo.setUserId(userId);
        thanhVien(ho, vo, false, "SPOUSE");
        when(residents.findByUserId(userId)).thenReturn(Optional.of(vo));
        return userId;
    }

    @Test
    void xoa_thanh_vien_can_khac_thi_404() {
        HouseholdMember la = thanhVienCanKhac();

        assertThatThrownBy(() -> service.xoaThanhVien(chuHoUserId, la.getId()))
                .satisfies(t -> assertThat(status(t)).isEqualTo(404));
        verify(faces, never()).xoaEmbedding(any());
    }

    @Test
    void xoa_khuon_mat_thanh_vien_can_khac_thi_404() {
        HouseholdMember la = thanhVienCanKhac();

        assertThatThrownBy(() -> service.xoaKhuonMat(chuHoUserId, la.getId()))
                .satisfies(t -> assertThat(status(t)).isEqualTo(404));
        verify(faces, never()).xoa(any(Resident.class));
    }

    @Test
    void thanh_vien_co_tai_khoan_khong_xoa_duoc_nguoi_khac_thi_403() {
        UUID userId = voCoTaiKhoan();
        Resident con = cuDan("Nguyen Van Be", "A1-101", null);
        HouseholdMember m = thanhVien(ho, con, false, "CHILD");

        assertThatThrownBy(() -> service.xoaThanhVien(userId, m.getId()))
                .satisfies(t -> assertThat(status(t)).isEqualTo(403));
        assertThatThrownBy(() -> service.xoaKhuonMat(userId, m.getId()))
                .satisfies(t -> assertThat(status(t)).isEqualTo(403));
        verify(faces, never()).xoaEmbedding(any());
    }

    @Test
    void chinh_thanh_vien_xoa_duoc_khuon_mat_cua_minh() {
        UUID userId = voCoTaiKhoan();
        HouseholdMember minh = ho.getMembers().get(1);
        when(faces.xoa(any(Resident.class))).thenReturn(3);

        assertThat(service.xoaKhuonMat(userId, minh.getId())).isEqualTo(3);
    }

    @Test
    void chu_ho_da_chuyen_di_mat_quyen_va_khong_xem_duoc_so_ho() {
        chuHo.setStatus("MOVED_OUT");

        assertThatThrownBy(() -> service.themThanhVien(chuHoUserId, themCon(null)))
                .satisfies(t -> assertThat(status(t)).isEqualTo(403));
        assertThatThrownBy(() -> service.xem(chuHoUserId))
                .satisfies(t -> assertThat(status(t)).isEqualTo(403));
        verify(residents, never()).saveAndFlush(any());
    }

    @Test
    void cccd_trung_do_chay_dong_thoi_thi_409() {
        when(residents.saveAndFlush(any(Resident.class)))
                .thenThrow(new org.springframework.dao.DataIntegrityViolationException("dup"));

        assertThatThrownBy(() -> service.themThanhVien(chuHoUserId, themCon("001234567898")))
                .satisfies(t -> assertThat(status(t)).isEqualTo(409));
    }
}
