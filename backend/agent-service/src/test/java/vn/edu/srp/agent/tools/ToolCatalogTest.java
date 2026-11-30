package vn.edu.srp.agent.tools;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import vn.edu.srp.agent.dto.RequestUser;

class ToolCatalogTest {

    private RequestUser u(Set<String> roles, Set<String> perms) {
        return new RequestUser(UUID.randomUUID(), roles, perms, "Bearer x");
    }

    @Test
    void cuDanChiThayToolCuDan() {
        var names = ToolCatalog.RULES.allowedNames(u(Set.of("RESIDENT"), Set.of()));
        assertThat(names).contains("hoa_don_cua_toi", "khach_cua_toi")
                .doesNotContain("doanh_thu", "lich_su_ra_vao", "thong_ke_tai_khoan");
    }

    @Test
    void baoVeKhongThayDoanhThu() {
        var names = ToolCatalog.RULES.allowedNames(u(Set.of("SECURITY"), Set.of()));
        assertThat(names).contains("lich_su_ra_vao", "tra_cuu_cu_dan").doesNotContain("doanh_thu", "can_ho_chua_thanh_toan");
    }

    @Test
    void baoVeCoQuyenBoSungThayYeuCau() {
        var names = ToolCatalog.RULES.allowedNames(u(Set.of("SECURITY"), Set.of("REQUEST_MANAGE")));
        assertThat(names).contains("yeu_cau_dang_mo", "danh_sach_nhan_vien");
    }

    @Test
    void adminDaMoRongThayHet() {
        var names = ToolCatalog.RULES.allowedNames(u(Set.of("ADMIN", "MANAGER", "SECURITY"), Set.of()));
        assertThat(names).contains("doanh_thu", "lich_su_ra_vao", "thong_ke_tai_khoan", "tra_nhat_ky")
                .doesNotContain("hoa_don_cua_toi");
    }
}
