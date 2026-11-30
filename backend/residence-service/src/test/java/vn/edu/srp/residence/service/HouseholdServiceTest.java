package vn.edu.srp.residence.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import vn.edu.srp.residence.dto.CreateHouseholdRequest;
import vn.edu.srp.residence.dto.HouseholdMemberDto;
import vn.edu.srp.residence.dto.HouseholdResponse;
import vn.edu.srp.residence.dto.UpdateHouseholdRequest;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import vn.edu.srp.residence.repository.ApartmentRepository;
import vn.edu.srp.residence.exception.ApiException;
import vn.edu.srp.residence.entity.Household;
import vn.edu.srp.residence.entity.HouseholdMember;
import vn.edu.srp.residence.repository.HouseholdRepository;
import vn.edu.srp.residence.entity.Resident;
import vn.edu.srp.residence.repository.ResidentRepository;

/**
 * Kiem thu nghiep vu ho gia dinh.
 *
 * <p>Trong tam: chu ho la mot CO chu khong phai mot chuoi, va {@code headName} tra ve
 * duoc SUY RA tu thanh vien do — khong con cot luu lap de lech.
 */
@ExtendWith(MockitoExtension.class)
class HouseholdServiceTest {

    @Mock HouseholdRepository households;
    @Mock ApartmentRepository apartments;
    @Mock ResidentRepository residents;
    @Mock HouseholdPortalService householdPortal;
    @InjectMocks HouseholdService householdService;

    private static HouseholdMemberDto head(String name) {
        return new HouseholdMemberDto(null, name, true, null, LocalDate.of(1985, 5, 12), null, null);
    }

    private static HouseholdMemberDto member(String name, String relation) {
        return new HouseholdMemberDto(null, name, false, relation, LocalDate.of(1987, 8, 22), null, null);
    }

    private static CreateHouseholdRequest createRequest(HouseholdMemberDto... members) {
        return new CreateHouseholdRequest("A1-101", LocalDate.of(2023, 1, 15), "APPROVED", List.of(members));
    }

    private void apartmentExistsAndEmpty() {
        lenient().when(apartments.existsByCode(any())).thenReturn(true);
        lenient().when(households.existsActiveHousehold(any(), any(), any())).thenReturn(false);
        lenient().when(households.save(any(Household.class))).thenAnswer(i -> i.getArgument(0));
    }

    @Test
    void headNameDerivedFromMemberMarkedHead() {
        apartmentExistsAndEmpty();

        HouseholdResponse r = householdService.create(
                createRequest(member("Tran Thi B", "SPOUSE"), head("Nguyen Van A")));

        // Chu ho dung o VI TRI THU HAI trong danh sach — neu code lay phan tu dau tien
        // thay vi tim theo co thi test nay do.
        assertThat(r.headName()).isEqualTo("Nguyen Van A");
    }

    @Test
    void noHeadIsRejected() {
        apartmentExistsAndEmpty();

        assertThatThrownBy(() -> householdService.create(createRequest(member("Tran Thi B", "SPOUSE"))))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("chu ho");
    }

    @Test
    void twoHeadsIsRejected() {
        apartmentExistsAndEmpty();

        assertThatThrownBy(() -> householdService.create(createRequest(head("Nguyen Van A"), head("Tran Thi B"))))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("1 chu ho");
    }

    @Test
    void invalidRelationRejectedBeforeTouchingDb() {
        apartmentExistsAndEmpty();

        assertThatThrownBy(() -> householdService.create(createRequest(head("Nguyen Van A"), member("Tran Thi B", "BAN_THAN"))))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void headWithRelationIsRejected() {
        apartmentExistsAndEmpty();
        HouseholdMemberDto headWithRelation =
                new HouseholdMemberDto(null, "Nguyen Van A", true, "SPOUSE", LocalDate.of(1985, 5, 12), null, null);

        assertThatThrownBy(() -> householdService.create(createRequest(headWithRelation)))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void memberMissingRelationIsRejected() {
        apartmentExistsAndEmpty();
        HouseholdMemberDto missingRelation =
                new HouseholdMemberDto(null, "Tran Thi B", false, null, LocalDate.of(1987, 8, 22), null, null);

        assertThatThrownBy(() -> householdService.create(createRequest(head("Nguyen Van A"), missingRelation)))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void renamingHeadUpdatesHeadName() {
        apartmentExistsAndEmpty();
        Household h = new Household("A1-101", LocalDate.of(2023, 1, 15), "APPROVED");
        h.addMember(new HouseholdMember("Nguyen Van A", true, null, LocalDate.of(1985, 5, 12), null, null));
        when(households.findById(any())).thenReturn(Optional.of(h));

        HouseholdResponse r = householdService.update(UUID.randomUUID(),
                new UpdateHouseholdRequest(null, null, null, List.of(head("Nguyen Van A Da Sua"))));

        // Day la ly do cot head_name bi bo o Task 1: neu con cot do, doi ten thanh vien
        // ma quen cap nhat cot la co ngay du lieu tu mau thuan. Suy ra tu thanh vien
        // is_head thi khong con duong nao de lech.
        assertThat(r.headName()).isEqualTo("Nguyen Van A Da Sua");
    }

    private Household hoCoThanhVien(Resident r) {
        Household h = new Household("A1-101", LocalDate.of(2023, 1, 15), "APPROVED");
        h.addMember(new HouseholdMember("Nguyen Van A", true, null, LocalDate.of(1985, 5, 12), null, null));
        HouseholdMember m = new HouseholdMember(r.getFullName(), false, "CHILD", LocalDate.of(2015, 1, 1), null, null);
        m.setResidentId(r.getId());
        h.addMember(m);
        when(households.findById(any())).thenReturn(Optional.of(h));
        lenient().when(residents.findById(r.getId())).thenReturn(Optional.of(r));
        return h;
    }

    private static Resident hoSo() {
        return new Resident("Nguyen Van Be", "A1", "A1-101", null, null, null, "MALE", "ACTIVE", LocalDate.of(2024, 1, 1), null);
    }

    @Test
    void bo_thanh_vien_khong_tai_khoan_thi_xoa_khuon_mat_va_moved_out() {
        apartmentExistsAndEmpty();
        Resident be = hoSo();
        hoCoThanhVien(be);

        householdService.update(UUID.randomUUID(), new UpdateHouseholdRequest(null, null, null, List.of(head("Nguyen Van A"))));

        verify(householdPortal).loaiKhoiSoHo(be);
    }

    @Test
    void bo_thanh_vien_co_tai_khoan_thi_chi_bo_lien_ket() {
        apartmentExistsAndEmpty();
        Resident vo = hoSo();
        vo.setUserId(UUID.randomUUID());
        hoCoThanhVien(vo);

        householdService.update(UUID.randomUUID(), new UpdateHouseholdRequest(null, null, null, List.of(head("Nguyen Van A"))));

        verify(householdPortal, never()).loaiKhoiSoHo(any());
    }

    @Test
    void giu_thanh_vien_theo_resident_id_thi_khong_loai() {
        apartmentExistsAndEmpty();
        Resident be = hoSo();
        hoCoThanhVien(be);
        HouseholdMemberDto giu = new HouseholdMemberDto(null, "Nguyen Van Be", false, "CHILD",
                LocalDate.of(2015, 1, 1), null, null, be.getId());

        householdService.update(UUID.randomUUID(), new UpdateHouseholdRequest(null, null, null, List.of(head("Nguyen Van A"), giu)));

        verify(householdPortal, never()).loaiKhoiSoHo(any());
    }

    @Test
    void bo_khoi_ho_nhung_van_o_ho_approved_khac_thi_khong_loai() {
        apartmentExistsAndEmpty();
        Resident be = hoSo();
        Household h = hoCoThanhVien(be);
        when(households.conOHoKhac(be.getId(), h.getId())).thenReturn(true);

        householdService.update(UUID.randomUUID(), new UpdateHouseholdRequest(null, null, null, List.of(head("Nguyen Van A"))));

        verify(householdPortal, never()).loaiKhoiSoHo(any());
    }

    @Test
    void xoa_ho_thi_thu_hoi_thanh_vien_khong_tai_khoan() {
        Resident be = hoSo();
        Resident vo = hoSo();
        vo.setUserId(UUID.randomUUID());
        Household h = hoCoThanhVien(be);
        HouseholdMember mVo = new HouseholdMember("Vo", false, "SPOUSE", LocalDate.of(1990, 1, 1), null, null);
        mVo.setResidentId(vo.getId());
        h.addMember(mVo);
        lenient().when(residents.findById(vo.getId())).thenReturn(Optional.of(vo));

        householdService.delete(h.getId());

        verify(householdPortal).loaiKhoiSoHo(be);
        verify(householdPortal, never()).loaiKhoiSoHo(vo);
        verify(households).delete(h);
    }

    @Test
    void chuyen_ho_sang_moved_out_thi_thu_hoi_thanh_vien_khong_tai_khoan() {
        apartmentExistsAndEmpty();
        Resident be = hoSo();
        hoCoThanhVien(be);

        householdService.update(UUID.randomUUID(), new UpdateHouseholdRequest(null, null, "MOVED_OUT", null));

        verify(householdPortal).loaiKhoiSoHo(be);
    }
}
