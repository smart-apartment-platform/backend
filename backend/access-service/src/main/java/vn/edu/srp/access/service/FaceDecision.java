package vn.edu.srp.access.service;

/**
 * Quyet dinh cho mot khuon mat quet duoc tai cong (spec muc 5).
 *
 * <p>HAM THUAN: khong Spring, khong DB, khong mang. Nho vay bang quyet dinh test
 * duoc bang bang dau vao/ket qua trong vai mili giay, va chuong thuc nghiem cua
 * khoa luan hieu chinh nguong chi phai dung dung mot file.
 *
 * <p>ai-service KHONG ra quyet dinh — no chi tra similarity va liveness tho. Moi
 * chinh sach nam o day.
 */
final class FaceDecision {

    /** CHUA_CHAC: khung liveness thap nhung chua du khung de ket luan anh gia — khong mo cua, khong ghi so. */
    enum KetQua { CHO_PHEP, HOI_BAO_VE, TU_CHOI, CHUA_CHAC }

    /** Ba nguong doc tu application.yml, khong hard-code. */
    record Nguong(double tuDongChoPhep, double hoiBaoVe, double liveness) { }

    record KetLuan(KetQua ketQua, String lyDo) { }

    private FaceDecision() { }

    /** Tien to ly do khi cong vua phat hien anh gia — giao dien bat chu nay de hien canh bao. */
    static final String LY_DO_NGUY_CO_ANH_GIA = "nguy co anh gia";
    /** Tien to ly do khi chinh khung nay bi cham la anh gia — AlertClassifier dua vao day. */
    static final String LY_DO_NGHI_NGO_ANH_GIA = "nghi ngo anh gia";
    /** Tien to ly do cho khung liveness thap LE — chua phai ket luan anh gia, khong sinh canh bao. */
    static final String LY_DO_CHUA_CHAC_MAT_THAT = "chua chac mat that";

    static boolean laAnhGia(double liveness, Nguong nguong) {
        return liveness < nguong.liveness();
    }

    static KetLuan quyetDinh(String residentId, double similarity, double liveness, Nguong nguong) {
        return quyetDinh(residentId, similarity, liveness, nguong, false);
    }

    /**
     * @param vuaCoAnhGia cong nay vua phat hien anh gia: liveness cham TUNG KHUNG nen cung mot
     *        tam anh in luc bi bat luc lot (do thuc te 0.0019 roi 7 giay sau qua 0.60). Trong
     *        khoang do khong tu cho qua — dua bao ve doi chieu.
     */
    static KetLuan quyetDinh(String residentId, double similarity, double liveness, Nguong nguong,
                             boolean vuaCoAnhGia) {
        return quyetDinh(residentId, similarity, liveness, nguong, vuaCoAnhGia, true);
    }

    /**
     * @param anhGiaDaXacNhan khung liveness thap chi bi ket luan anh gia khi cong da gom du
     *        khung thap trong cua so ngan (FaceScanService dem). Nguoi that buoc vao, quay dau
     *        hay nhoe thinh thoang co MOT khung thap le; anh in/man hinh thi thap lien tuc.
     *        Chua xac nhan -> CHUA_CHAC: van khong mo cua, nhung khong canh bao, khong khoa cong.
     */
    static KetLuan quyetDinh(String residentId, double similarity, double liveness, Nguong nguong,
                             boolean vuaCoAnhGia, boolean anhGiaDaXacNhan) {
        if (laAnhGia(liveness, nguong) && !anhGiaDaXacNhan) {
            return new KetLuan(KetQua.CHUA_CHAC, LY_DO_CHUA_CHAC_MAT_THAT
                    + " (liveness " + lamTron(liveness) + "), nhin thang camera");
        }
        KetLuan kl = quyetDinhKhung(residentId, similarity, liveness, nguong);
        if (vuaCoAnhGia && kl.ketQua() == KetQua.CHO_PHEP) {
            return new KetLuan(KetQua.HOI_BAO_VE,
                    LY_DO_NGUY_CO_ANH_GIA + ": cong vua phat hien anh gia, bao ve doi chieu truoc khi cho vao");
        }
        return kl;
    }

    private static KetLuan quyetDinhKhung(String residentId, double similarity, double liveness, Nguong nguong) {
        // Liveness kiem TRUOC similarity. Mot anh in cua cu dan that se cho
        // similarity rat cao, nen xet similarity truoc la lam buoc chong gia
        // thanh vo nghia.
        if (laAnhGia(liveness, nguong)) {
            return new KetLuan(KetQua.TU_CHOI,
                    LY_DO_NGHI_NGO_ANH_GIA + " (liveness " + lamTron(liveness) + ")");
        }
        if (residentId == null) {
            return new KetLuan(KetQua.TU_CHOI, "khong nhan ra khuon mat nay");
        }
        if (similarity >= nguong.tuDongChoPhep()) {
            return new KetLuan(KetQua.CHO_PHEP, null);
        }
        if (similarity >= nguong.hoiBaoVe()) {
            return new KetLuan(KetQua.HOI_BAO_VE,
                    "diem giong nhau chua du chac (" + lamTron(similarity) + ")");
        }
        return new KetLuan(KetQua.TU_CHOI,
                "diem giong nhau qua thap (" + lamTron(similarity) + ")");
    }

    private static String lamTron(double x) {
        return String.format(java.util.Locale.ROOT, "%.4f", x);
    }
}
