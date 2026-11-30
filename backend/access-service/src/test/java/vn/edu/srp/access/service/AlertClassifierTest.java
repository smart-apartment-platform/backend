package vn.edu.srp.access.service;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import vn.edu.srp.access.entity.AccessEvent;

/** Bang phan loai o spec 2026-10-06 muc 3, tung dong mot. */
class AlertClassifierTest {

    private final AlertClassifier classifier = new AlertClassifier();
    private static final UUID BAO_VE = UUID.randomUUID();

    @Test
    void choPhepThiKhongCanhBao() {
        AccessEvent e = AccessEvent.faceScan("r1", "A", "A1-101", "IN", "ALLOWED", null, 0.9f, "G", null);
        assertThat(classifier.phanLoai(e)).isEmpty();
    }

    @Test
    void matKhongNhanRaLaNguoiLaMucCao() {
        AccessEvent e = AccessEvent.faceScan(null, null, null, "IN", "DENIED", "diem thap", 0.1f, "G", null);
        assertThat(classifier.phanLoai(e)).contains(new AlertClassifier.PhanLoai("NGUOI_LA", "CAO"));
    }

    @Test
    void tuChoiViAnhGiaLaCanhBaoAnhGiaMucCao() {
        String lyDo = FaceDecision.LY_DO_NGHI_NGO_ANH_GIA + " (liveness 0.0106)";
        AccessEvent cuDan = AccessEvent.faceScan("r1", "A", "A1-101", "IN", "DENIED", lyDo, 0.9f, "G", null);
        AccessEvent khongRo = AccessEvent.faceScan(null, null, null, "IN", "DENIED", lyDo, 0.1f, "G", null);
        assertThat(classifier.phanLoai(cuDan)).contains(new AlertClassifier.PhanLoai("ANH_GIA", "CAO"));
        assertThat(classifier.phanLoai(khongRo)).contains(new AlertClassifier.PhanLoai("ANH_GIA", "CAO"));
    }

    @Test
    void matCuDanDaBietBiTuChoiLaKhongDuQuyen() {
        AccessEvent e = AccessEvent.faceScan("r1", "A", "A1-101", "IN", "DENIED", "het hieu luc", 0.9f, "G", null);
        assertThat(classifier.phanLoai(e)).contains(new AlertClassifier.PhanLoai("KHONG_DU_QUYEN", "TRUNG_BINH"));
    }

    @Test
    void baoVeTuBamTuChoiMatThiKhongCanhBao() {
        AccessEvent e = AccessEvent.faceScan("r1", "A", "A1-101", "IN", "DENIED",
                "bao ve tu choi sau khi doi chieu", 0.5f, "G", BAO_VE);
        assertThat(classifier.phanLoai(e)).isEmpty();
    }

    @Test
    void quetMaKhachBiTuChoiLaKhongDuQuyen() {
        AccessEvent e = AccessEvent.refuse("ABC", null, null, "IN", "G", BAO_VE, "khong tim thay ma");
        assertThat(classifier.phanLoai(e)).contains(new AlertClassifier.PhanLoai("KHONG_DU_QUYEN", "TRUNG_BINH"));
    }

    @Test
    void xacMinhBienSoTuChoiLaXeChuaDangKy() {
        AccessEvent e = new AccessEvent("VEHICLE", "Phuong tien chua xac minh", "51H-99999", null,
                "MANUAL", "IN", "DENIED", "Khong tim thay", BAO_VE);
        assertThat(classifier.phanLoai(e)).contains(new AlertClassifier.PhanLoai("XE_CHUA_DANG_KY", "TRUNG_BINH"));
    }

    @Test
    void xacMinhCccdTuChoiLaKhongDuQuyen() {
        AccessEvent e = new AccessEvent("RESIDENT", "Cu dan chua xac minh", "079123456789", null,
                "MANUAL", "IN", "DENIED", "Khong tim thay", BAO_VE);
        assertThat(classifier.phanLoai(e)).contains(new AlertClassifier.PhanLoai("KHONG_DU_QUYEN", "TRUNG_BINH"));
    }

    @Test
    void doiTuongKhacKhongCanhBao() {
        AccessEvent e = new AccessEvent("STAFF", "Nhan vien", "NV01", null,
                "MANUAL", "IN", "DENIED", "x", BAO_VE);
        assertThat(classifier.phanLoai(e)).isEmpty();
    }
}
