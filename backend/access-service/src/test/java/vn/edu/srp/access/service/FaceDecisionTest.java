package vn.edu.srp.access.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Ham quyet dinh la ham THUAN nen test duoc bang bang dau vao/ket qua, khong can
 * Spring, DB hay mang. Bang nay chinh la spec muc 5 viet lai thanh test.
 */
class FaceDecisionTest {

    private static final FaceDecision.Nguong NGUONG =
            new FaceDecision.Nguong(0.55, 0.40, 0.60);

    private static final String AI_DO = "a1b2c3d4-0000-0000-0000-000000000001";

    @ParameterizedTest(name = "similarity={0} liveness={1} -> {2}")
    @CsvSource({
            // liveness duoi nguong -> TU CHOI bat ke similarity cao den dau
            "0.99, 0.10, TU_CHOI",
            "0.99, 0.59, TU_CHOI",
            "0.55, 0.00, TU_CHOI",
            // liveness dat, xet similarity
            "0.99, 0.95, CHO_PHEP",
            "0.55, 0.95, CHO_PHEP",
            "0.54, 0.95, HOI_BAO_VE",
            "0.40, 0.95, HOI_BAO_VE",
            "0.39, 0.95, TU_CHOI",
            "0.00, 0.95, TU_CHOI",
    })
    void bang_quyet_dinh_theo_spec_muc_5(double similarity, double liveness, String mongDoi) {
        FaceDecision.KetLuan kl = FaceDecision.quyetDinh(AI_DO, similarity, liveness, NGUONG);

        assertThat(kl.ketQua()).isEqualTo(FaceDecision.KetQua.valueOf(mongDoi));
    }

    @Test
    @DisplayName("liveness kiem TRUOC similarity: anh in cua cu dan that cho similarity rat cao")
    void liveness_kiem_truoc_similarity() {
        FaceDecision.KetLuan kl = FaceDecision.quyetDinh(AI_DO, 0.99, 0.05, NGUONG);

        assertThat(kl.ketQua()).isEqualTo(FaceDecision.KetQua.TU_CHOI);
        assertThat(kl.lyDo()).contains("anh gia");
    }

    @Test
    @DisplayName("cong vua co anh gia: khung qua nguong KHONG tu cho qua, chuyen bao ve chot kem canh bao")
    void vua_co_anh_gia_thi_hoi_bao_ve() {
        FaceDecision.KetLuan kl = FaceDecision.quyetDinh(AI_DO, 0.99, 0.95, NGUONG, true);

        assertThat(kl.ketQua()).isEqualTo(FaceDecision.KetQua.HOI_BAO_VE);
        assertThat(kl.lyDo()).startsWith(FaceDecision.LY_DO_NGUY_CO_ANH_GIA);
        // Khong co anh gia gan day thi van tu cho qua nhu cu.
        assertThat(FaceDecision.quyetDinh(AI_DO, 0.99, 0.95, NGUONG, false).ketQua())
                .isEqualTo(FaceDecision.KetQua.CHO_PHEP);
        // Chinh khung anh gia van bi tu choi.
        assertThat(FaceDecision.quyetDinh(AI_DO, 0.99, 0.05, NGUONG, true).ketQua())
                .isEqualTo(FaceDecision.KetQua.TU_CHOI);
    }

    @Test
    @DisplayName("khung liveness thap CHUA du khung xac nhan: chua chac mat that, khong ket luan anh gia")
    void khung_thap_chua_xac_nhan_thi_chua_chac() {
        FaceDecision.KetLuan kl = FaceDecision.quyetDinh(AI_DO, 0.99, 0.05, NGUONG, false, false);

        assertThat(kl.ketQua()).isEqualTo(FaceDecision.KetQua.CHUA_CHAC);
        assertThat(kl.lyDo()).startsWith(FaceDecision.LY_DO_CHUA_CHAC_MAT_THAT);
        // Da du khung xac nhan thi van la tu choi anh gia nhu cu.
        FaceDecision.KetLuan daXacNhan = FaceDecision.quyetDinh(AI_DO, 0.99, 0.05, NGUONG, false, true);
        assertThat(daXacNhan.ketQua()).isEqualTo(FaceDecision.KetQua.TU_CHOI);
        assertThat(daXacNhan.lyDo()).startsWith(FaceDecision.LY_DO_NGHI_NGO_ANH_GIA);
        // Liveness dat thi co xac nhan hay khong cung khong doi ket qua.
        assertThat(FaceDecision.quyetDinh(AI_DO, 0.99, 0.95, NGUONG, false, false).ketQua())
                .isEqualTo(FaceDecision.KetQua.CHO_PHEP);
    }

    @Test
    void khong_nhan_ra_ai_thi_tu_choi_du_liveness_cao() {
        FaceDecision.KetLuan kl = FaceDecision.quyetDinh(null, 0.0, 0.99, NGUONG);

        assertThat(kl.ketQua()).isEqualTo(FaceDecision.KetQua.TU_CHOI);
        assertThat(kl.lyDo()).contains("khong nhan ra");
    }

    @Test
    void moi_ket_qua_tu_choi_deu_co_ly_do_cu_the() {
        assertThat(FaceDecision.quyetDinh(AI_DO, 0.99, 0.1, NGUONG).lyDo()).isNotBlank();
        assertThat(FaceDecision.quyetDinh(AI_DO, 0.10, 0.9, NGUONG).lyDo()).isNotBlank();
        assertThat(FaceDecision.quyetDinh(null, 0.0, 0.9, NGUONG).lyDo()).isNotBlank();
    }
}
