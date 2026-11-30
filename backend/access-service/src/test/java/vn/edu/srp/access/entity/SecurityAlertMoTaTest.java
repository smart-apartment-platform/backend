package vn.edu.srp.access.entity;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;

import org.junit.jupiter.api.Test;

/** mo_ta canh bao hien cho bao ve: ly do ma khong dau → tieng Viet co dau, note cua access_event giu nguyen. */
class SecurityAlertMoTaTest {

    @Test
    void lyDoQuetMaDichSangCoDau() {
        assertThat(SecurityAlert.moTaHienThi("ma da duoc su dung")).isEqualTo("Mã đã được dùng để vào");
        assertThat(SecurityAlert.moTaHienThi("thieu ma")).isEqualTo("Thiếu mã");
        assertThat(SecurityAlert.moTaHienThi("da ghi ra roi")).isEqualTo("Khách đã được ghi ra");
    }

    @Test
    void lyDoQuetMatDichTheoTienToGiuSo() {
        assertThat(SecurityAlert.moTaHienThi("khong nhan ra khuon mat nay")).isEqualTo("Không nhận ra khuôn mặt này");
        assertThat(SecurityAlert.moTaHienThi("nghi ngo anh gia (liveness 0.2500)"))
                .isEqualTo("Nghi ngờ ảnh giả (liveness 0.2500)");
        assertThat(SecurityAlert.moTaHienThi("diem giong nhau qua thap (0.1200)"))
                .isEqualTo("Điểm giống nhau quá thấp (0.1200)");
    }

    @Test
    void lyDoLaHoacRongThiGiuNguyenHoacMacDinh() {
        assertThat(SecurityAlert.moTaHienThi("Không tìm thấy cư dân đang cư trú với số CCCD này."))
                .isEqualTo("Không tìm thấy cư dân đang cư trú với số CCCD này.");
        assertThat(SecurityAlert.moTaHienThi(null)).isEqualTo("Bị từ chối tại cổng");
        assertThat(SecurityAlert.moTaHienThi("  ")).isEqualTo("Bị từ chối tại cổng");
    }

    @Test
    void canhBaoDichMoTaNhungNoteSuKienVanLaMa() {
        AccessEvent e = AccessEvent.refuse("ABC123", "TEST Khach E2E", "A1-502", "IN", "CONG_CHINH", null,
                "ma da duoc su dung");
        SecurityAlert a = new SecurityAlert("KHONG_DU_QUYEN", "TRUNG_BINH", e, Instant.now());
        assertThat(a.getMoTa()).isEqualTo("Mã đã được dùng để vào");
        assertThat(e.getNote()).isEqualTo("ma da duoc su dung");
    }
}
