package vn.edu.srp.access.util;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class MaCongTest {

    @Test
    void boDauTiengVietKeCaD() {
        assertThat(MaCong.tuTen("Cổng chính")).isEqualTo("CONG_CHINH");
        assertThat(MaCong.tuTen("Đường đi bộ")).isEqualTo("DUONG_DI_BO");
        assertThat(MaCong.tuTen("Lối vào hầm xe")).isEqualTo("LOI_VAO_HAM_XE");
    }

    @Test
    void kyTuLaThanhGachVaGopGach() {
        assertThat(MaCong.tuTen("  Sảnh A -- tòa B2!! ")).isEqualTo("SANH_A_TOA_B2");
        assertThat(MaCong.tuTen("cong_phu")).isEqualTo("CONG_PHU");
    }

    @Test
    void catNamMuoiKyTuVaKhongDeGachCuoi() {
        String ma = MaCong.tuTen("a".repeat(49) + " b");
        assertThat(ma).hasSizeLessThanOrEqualTo(50).isEqualTo("A".repeat(49));
        assertThat(MaCong.tuTen("x".repeat(80))).hasSize(50);
    }

    @Test
    void tenKhongConKyTuNaoThiLaCong() {
        assertThat(MaCong.tuTen("!!!")).isEqualTo("CONG");
    }

    @Test
    void trungThiThemSoTuHai() {
        assertThat(MaCong.sinh("Cổng chính", Set.of()::contains)).isEqualTo("CONG_CHINH");
        assertThat(MaCong.sinh("Cổng chính", Set.of("CONG_CHINH")::contains)).isEqualTo("CONG_CHINH_2");
        assertThat(MaCong.sinh("cổng CHÍNH", Set.of("CONG_CHINH", "CONG_CHINH_2")::contains)).isEqualTo("CONG_CHINH_3");
    }

    @Test
    void trungKhiDaDuNamMuoiThiCatBotDeThemDuoi() {
        String goc = "X".repeat(50);
        String ma = MaCong.sinh(goc, Set.of(goc)::contains);
        assertThat(ma).hasSize(50).endsWith("_2").startsWith("X".repeat(48));
    }
}
