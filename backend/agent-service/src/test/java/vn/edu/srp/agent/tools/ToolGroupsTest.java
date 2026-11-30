package vn.edu.srp.agent.tools;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import vn.edu.srp.agent.tools.ToolGroups.Nhom;
import vn.edu.srp.agent.dto.RequestUser;

class ToolGroupsTest {

    private static Set<String> choPhep(String... roles) {
        return ToolCatalog.RULES.allowedNames(new RequestUser(UUID.randomUUID(), Set.of(roles), Set.of(), "Bearer x"));
    }

    private static final Set<String> ADMIN = choPhep("ADMIN", "MANAGER", "SECURITY");

    @Test
    void moiToolDeuThuocItNhatMotNhomVaTenTrongNhomDeuCoThat() {
        Set<String> tatCa = ToolCatalog.RULES.map().keySet();
        Set<String> khongNhom = new HashSet<>(tatCa);
        khongNhom.removeAll(ToolGroups.NHOM_CUA_TOOL.keySet());
        khongNhom.removeAll(ToolGroups.LUON);
        assertThat(khongNhom).as("tool khong thuoc nhom nao se bien mat khi loc").isEmpty();
        assertThat(tatCa).containsAll(ToolGroups.NHOM_CUA_TOOL.keySet()).containsAll(ToolGroups.LUON);
    }

    @Test
    void khongChonNhomHoacQuaNhieuNhomThiNapDu() {
        assertThat(ToolGroups.loc(ADMIN, Set.of())).isEqualTo(ADMIN);
        assertThat(ToolGroups.loc(ADMIN, EnumSet.of(Nhom.PHI, Nhom.KHACH, Nhom.HO_SO, Nhom.AN_NINH))).isEqualTo(ADMIN);
    }

    @Test
    void locTheoNhomVanTrongPhamViVaiTro() {
        Set<String> phi = ToolGroups.loc(choPhep("MANAGER"), EnumSet.of(Nhom.PHI));
        assertThat(phi).contains("tra_hoa_don", "soan_ghi_nhan_thanh_toan", "tra_noi_quy")
                .doesNotContain("tim_cu_dan", "lich_truc", "hoa_don_cua_toi");
        // Bao ve hoi phi: billing chan bao ve, loc nhom khong duoc mo them tool.
        assertThat(ToolGroups.loc(choPhep("SECURITY"), EnumSet.of(Nhom.PHI))).doesNotContain("tra_hoa_don", "doanh_thu");
    }

    @Test
    void baoKhanCapLuonCoChoCuDanDuPhanLoaiNham() {
        assertThat(ToolGroups.loc(choPhep("RESIDENT"), EnumSet.of(Nhom.TIEN_ICH))).contains("soan_bao_khan_cap", "tien_ich");
    }

    @Test
    void parseBoMaLaKhongPhanBietHoaThuong() {
        assertThat(ToolGroups.parse(List.of("phi", " KHACH ", "LA"))).containsExactlyInAnyOrder(Nhom.PHI, Nhom.KHACH);
        assertThat(ToolGroups.parse(null)).isEmpty();
    }

    /** Muc dich cua loc: ADMIN chon toi da 3 nhom van nap it hon han so voi 102 tool khi khong loc. */
    @Test
    void adminBaNhomLonNhatVanItHonNuaSoTool() {
        int max = 0;
        Nhom[] ns = Nhom.values();
        for (int i = 0; i < ns.length; i++)
            for (int j = i + 1; j < ns.length; j++)
                for (int k = j + 1; k < ns.length; k++)
                    max = Math.max(max, ToolGroups.loc(ADMIN, EnumSet.of(ns[i], ns[j], ns[k])).size());
        assertThat(max).isLessThan(ADMIN.size() / 2 + 20);
        assertThat(ToolGroups.loc(ADMIN, EnumSet.of(Nhom.PHI)).size()).isLessThanOrEqualTo(15);
    }
}
