package vn.edu.srp.agent.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;

import org.junit.jupiter.api.Test;
import vn.edu.srp.agent.config.QuotaProperties.Limits;
import vn.edu.srp.agent.config.QuotaProperties.Quota;

class QuotaPropertiesTest {

    QuotaProperties p = new QuotaProperties(new Limits(10, 50, 50_000), new Limits(20, 200, 200_000));

    @Test
    void cuDanDungHanMucCuDan() {
        assertThat(p.effective(Set.of("RESIDENT"), null, null)).isEqualTo(new Quota(10, 50, 50_000, "ROLE"));
    }

    @Test
    void nhanVienHoacVuaCuDanVuaNhanVienDungHanMucNhanVien() {
        assertThat(p.effective(Set.of("SECURITY"), null, null)).isEqualTo(new Quota(20, 200, 200_000, "ROLE"));
        assertThat(p.effective(Set.of("RESIDENT", "MANAGER"), null, null)).isEqualTo(new Quota(20, 200, 200_000, "ROLE"));
    }

    @Test
    void ghiDeTheoTaiKhoanKhongDoiCuaSo5Phut() {
        assertThat(p.effective(Set.of("RESIDENT"), 7, null)).isEqualTo(new Quota(10, 7, 50_000, "ACCOUNT"));
        assertThat(p.effective(Set.of("ADMIN"), null, 1234)).isEqualTo(new Quota(20, 200, 1234, "ACCOUNT"));
    }
}
