package vn.edu.srp.access.util;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RtspUrlsTest {

    @Test
    void cheMatKhau() {
        assertThat(RtspUrls.che("rtsp://admin1:abc123@192.168.1.50:554/stream2"))
                .isEqualTo("rtsp://admin1:***@192.168.1.50:554/stream2");
    }

    @Test
    void matKhauCoACongVanCheDu() {
        assertThat(RtspUrls.che("rtsp://u:p@ss@10.0.0.5/stream1")).isEqualTo("rtsp://u:***@10.0.0.5/stream1");
    }

    @Test
    void khongCoMatKhauGiuNguyen() {
        assertThat(RtspUrls.che("rtsp://10.0.0.5/live")).isEqualTo("rtsp://10.0.0.5/live");
        assertThat(RtspUrls.che(null)).isNull();
    }

    @Test
    void guiLaiDauSaoThiGiuMatKhauCu() {
        assertThat(RtspUrls.giuMatKhau("rtsp://admin1:***@192.168.1.51:554/stream2",
                "rtsp://admin1:abc123@192.168.1.50:554/stream2"))
                .isEqualTo("rtsp://admin1:abc123@192.168.1.51:554/stream2");
    }

    @Test
    void guiMatKhauMoiThiDungMatKhauMoi() {
        assertThat(RtspUrls.giuMatKhau("rtsp://admin1:moi@h/s", "rtsp://admin1:cu@h/s")).isEqualTo("rtsp://admin1:moi@h/s");
    }

    @Test
    void conCheKhiMatKhauLaDauSao() {
        assertThat(RtspUrls.conChe("rtsp://admin1:***@h:554/s")).isTrue();
        assertThat(RtspUrls.conChe("rtsp://admin1:abc@h:554/s")).isFalse();
        assertThat(RtspUrls.conChe("rtsp://h:554/s")).isFalse();
        assertThat(RtspUrls.conChe(null)).isFalse();
    }

    @Test
    void maHoaTaiKhoanKhiMatKhauCoKyTuDacBiet() {
        assertThat(RtspUrls.maHoaTaiKhoan("rtsp://admin:a?b#c@d+e f@10.0.0.5:554/s?x=1"))
                .isEqualTo("rtsp://admin:a%3Fb%23c%40d%2Be%20f@10.0.0.5:554/s?x=1");
        // Da ma hoa san thi khong ma hoa hai lan; khong co tai khoan thi giu nguyen.
        assertThat(RtspUrls.maHoaTaiKhoan("rtsp://admin:a%3Fb@h/s")).isEqualTo("rtsp://admin:a%3Fb@h/s");
        assertThat(RtspUrls.maHoaTaiKhoan("rtsp://h:554/s")).isEqualTo("rtsp://h:554/s");
    }
}
