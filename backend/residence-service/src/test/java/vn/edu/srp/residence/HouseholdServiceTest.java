package vn.edu.srp.residence;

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
import static org.mockito.Mockito.when;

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
    @InjectMocks HouseholdService householdService;

    private static HouseholdMemberDto chuHo(String ten) {
        return new HouseholdMemberDto(null, ten, true, null, LocalDate.of(1985, 5, 12), null, null);
    }

    private static HouseholdMemberDto thanhVien(String ten, String quanHe) {
        return new HouseholdMemberDto(null, ten, false, quanHe, LocalDate.of(1987, 8, 22), null, null);
    }

    private static CreateHouseholdRequest yeuCau(HouseholdMemberDto... members) {
        return new CreateHouseholdRequest("A1-101", LocalDate.of(2023, 1, 15), "APPROVED", List.of(members));
    }

    private void canHoTonTaiVaTrong() {
        lenient().when(apartments.existsByCode(any())).thenReturn(true);
        lenient().when(households.existsActiveHousehold(any(), any(), any())).thenReturn(false);
        lenient().when(households.save(any(Household.class))).thenAnswer(i -> i.getArgument(0));
    }

    @Test
    void headNameSuyRaTuThanhVienDuocDanhDauChuHo() {
        canHoTonTaiVaTrong();

        HouseholdResponse r = householdService.create(
                yeuCau(thanhVien("Tran Thi B", "SPOUSE"), chuHo("Nguyen Van A")));

        // Chu ho dung o VI TRI THU HAI trong danh sach — neu code lay phan tu dau tien
        // thay vi tim theo co thi test nay do.
        assertThat(r.headName()).isEqualTo("Nguyen Van A");
    }

    @Test
    void khongCoChuHoThiTuChoi() {
        canHoTonTaiVaTrong();

        assertThatThrownBy(() -> householdService.create(yeuCau(thanhVien("Tran Thi B", "SPOUSE"))))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("chu ho");
    }

    @Test
    void haiChuHoThiTuChoi() {
        canHoTonTaiVaTrong();

        assertThatThrownBy(() -> householdService.create(yeuCau(chuHo("Nguyen Van A"), chuHo("Tran Thi B"))))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("1 chu ho");
    }

    @Test
    void quanHeLaBiTuChoiTruocKhiChamDb() {
        canHoTonTaiVaTrong();

        assertThatThrownBy(() -> householdService.create(yeuCau(chuHo("Nguyen Van A"), thanhVien("Tran Thi B", "BAN_THAN"))))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void chuHoMaCoQuanHeThiTuChoi() {
        canHoTonTaiVaTrong();
        HouseholdMemberDto chuHoCoQuanHe =
                new HouseholdMemberDto(null, "Nguyen Van A", true, "SPOUSE", LocalDate.of(1985, 5, 12), null, null);

        assertThatThrownBy(() -> householdService.create(yeuCau(chuHoCoQuanHe)))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void thanhVienThuongThieuQuanHeThiTuChoi() {
        canHoTonTaiVaTrong();
        HouseholdMemberDto thieu =
                new HouseholdMemberDto(null, "Tran Thi B", false, null, LocalDate.of(1987, 8, 22), null, null);

        assertThatThrownBy(() -> householdService.create(yeuCau(chuHo("Nguyen Van A"), thieu)))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void doiTenChuHoThiHeadNameDoiTheo() {
        canHoTonTaiVaTrong();
        Household h = new Household("A1-101", LocalDate.of(2023, 1, 15), "APPROVED");
        h.addMember(new HouseholdMember("Nguyen Van A", true, null, LocalDate.of(1985, 5, 12), null, null));
        when(households.findById(any())).thenReturn(Optional.of(h));

        HouseholdResponse r = householdService.update(UUID.randomUUID(),
                new UpdateHouseholdRequest(null, null, null, List.of(chuHo("Nguyen Van A Da Sua"))));

        // Day la ly do cot head_name bi bo o Task 1: neu con cot do, doi ten thanh vien
        // ma quen cap nhat cot la co ngay du lieu tu mau thuan. Suy ra tu thanh vien
        // is_head thi khong con duong nao de lech.
        assertThat(r.headName()).isEqualTo("Nguyen Van A Da Sua");
    }
}
