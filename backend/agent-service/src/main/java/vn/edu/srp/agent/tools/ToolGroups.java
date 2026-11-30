package vn.edu.srp.agent.tools;

import java.util.Arrays;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Loc tool theo cau hoi: bo phan loai (AiBeans.PROMPT) chon 1-3 nhom viec, luot chat chi nap tool
 * thuoc cac nhom do (trong pham vi vai tro duoc phep). Nap ca tram mo ta moi lan goi LLM vua ton token
 * vua lam model chon nham tool gan nghia.
 *
 * <p>An toan truoc het: khong chon duoc nhom, nhom la, hoac qua {@link #TOI_DA_NHOM} nhom thi nap DU
 * nhu truoc — loc chi duoc lam bot tool, khong bao gio lam mat tool can thiet vi phan loai sai.
 */
public final class ToolGroups {

    /** Chon nhieu hon so nay coi nhu cau hoi tong hop → nap du. */
    public static final int TOI_DA_NHOM = 3;

    public enum Nhom {
        KHACH("khách thăm: đăng ký, duyệt, hủy, khách vãng lai, ai đang ở trong tòa"),
        PHI("phí, hóa đơn, thanh toán, công nợ, doanh thu, đơn giá điện nước"),
        HO_SO("cư dân, căn hộ, hộ gia đình, hợp đồng thuê, xe/phương tiện, đổi thông tin cá nhân"),
        YEU_CAU("yêu cầu sửa chữa/phản ánh, phân công nhân viên xử lý"),
        TIEN_ICH("tiện ích (hồ bơi, gym, phòng họp…) và đặt chỗ"),
        THONG_BAO("thông báo, lịch bảo trì/cắt điện/cắt nước, cài đặt nhận thông báo"),
        BUU_KIEN("đơn hàng, bưu kiện"),
        AN_NINH("ra vào cổng, biển số, sự cố, cảnh báo AI, khẩn cấp, cửa, camera, nhận diện mặt"),
        TUAN_TRA("tuần tra, ca trực, lịch trực, khu vực, điểm kiểm tra, bàn giao ca"),
        TAI_KHOAN("tài khoản, phân quyền, trợ lý AI, nhật ký thao tác");

        public final String moTa;

        Nhom(String moTa) { this.moTa = moTa; }
    }

    /** Luon nap: tra noi quy (hoi chung), bao khan cap (khong duoc de phan loai sai lam mat). */
    static final Set<String> LUON = Set.of("tra_noi_quy", "soan_bao_khan_cap");

    private static final Map<Nhom, List<String>> THEO_NHOM = Map.of(
            Nhom.KHACH, List.of("khach_cua_toi", "khach_theo_can", "dang_co_mat", "viec_cho_duyet",
                    "soan_dang_ky_khach", "soan_huy_khach", "soan_duyet_khach", "soan_khach_vang_lai"),
            Nhom.PHI, List.of("hoa_don_cua_toi", "lich_su_thanh_toan", "can_ho_chua_thanh_toan", "doanh_thu",
                    "tra_hoa_don", "chi_tiet_hoa_don", "don_gia_loai_phi", "soan_tao_hoa_don", "soan_sua_hoa_don",
                    "soan_ghi_nhan_thanh_toan", "soan_phat_hanh_hoa_don", "soan_chay_hoa_don_tu_dong", "soan_sua_don_gia"),
            Nhom.HO_SO, List.of("can_ho_cua_toi", "ho_gia_dinh_cua_toi", "tra_cuu_cu_dan", "hop_dong_sap_het_han",
                    "viec_cho_duyet", "tim_cu_dan", "tim_can_ho", "tim_ho_gia_dinh", "tim_hop_dong_thue", "tim_phuong_tien",
                    "soan_tao_cu_dan", "soan_sua_cu_dan", "soan_dang_ky_tam_tru", "soan_tao_can_ho", "soan_sua_can_ho",
                    "soan_tao_ho_gia_dinh", "soan_sua_ho_gia_dinh", "soan_tao_hop_dong_thue", "soan_sua_hop_dong_thue",
                    "soan_cham_dut_hop_dong", "soan_them_phuong_tien", "soan_sua_phuong_tien", "soan_duyet_phuong_tien",
                    "soan_them_xe", "soan_sua_xe", "soan_xoa_xe", "soan_them_thanh_vien", "soan_xoa_thanh_vien",
                    "soan_doi_thong_tin", "soan_huy_doi_thong_tin", "soan_duyet_doi_thong_tin"),
            Nhom.YEU_CAU, List.of("yeu_cau_cua_toi", "yeu_cau_dang_mo", "danh_sach_nhan_vien", "soan_yeu_cau_sua_chua",
                    "soan_phan_cong", "soan_trang_thai_yeu_cau", "soan_huy_yeu_cau", "soan_danh_gia_yeu_cau"),
            Nhom.TIEN_ICH, List.of("tien_ich", "tien_ich_quan_ly", "viec_cho_duyet", "soan_dat_tien_ich",
                    "soan_duyet_dat_tien_ich", "soan_huy_dat_tien_ich", "soan_sua_tien_ich"),
            Nhom.THONG_BAO, List.of("thong_bao_cua_toi", "lich_bao_tri", "lich_bao_tri_toa_nha", "cai_dat_thong_bao",
                    "soan_thong_bao", "soan_lich_bao_tri", "soan_huy_lich_bao_tri", "soan_danh_dau_da_doc",
                    "soan_cai_dat_thong_bao"),
            Nhom.BUU_KIEN, List.of("don_hang_cua_toi", "don_hang_cho_giao", "soan_ghi_nhan_buu_kien", "soan_giao_buu_kien",
                    "soan_huy_buu_kien", "soan_yeu_cau_mang_hang"),
            Nhom.AN_NINH, List.of("dang_co_mat", "lich_su_ra_vao", "su_kien_an_ninh", "tra_cuu_cu_dan", "tra_bien_so",
                    "luot_bi_tu_choi", "khan_cap_dang_mo", "lich_su_khan_cap", "danh_sach_cua", "mat_cho_xac_nhan",
                    "danh_sach_cong_cua", "danh_sach_camera", "soan_su_co", "soan_cap_nhat_su_co", "soan_xu_ly_canh_bao",
                    "soan_xu_ly_khan_cap", "soan_huy_khan_cap", "soan_mo_cua", "soan_ghi_luot_ra_vao", "soan_chot_nhan_dien",
                    "soan_tao_cong", "soan_sua_cong", "soan_sua_cua", "soan_tao_camera", "soan_sua_camera"),
            Nhom.TUAN_TRA, List.of("cau_hinh_tuan_tra", "lich_truc", "bao_cao_tuan_tra", "tuan_tra_cua_toi", "diem_kiem_tra",
                    "danh_sach_nhan_vien", "soan_cham_diem_tuan_tra", "soan_ban_giao_ca", "soan_nhan_ban_giao",
                    "soan_phan_cong_ca_truc", "soan_huy_phan_cong_ca", "soan_tao_ca_truc", "soan_sua_ca_truc",
                    "soan_xoa_ca_truc", "soan_tao_khu_vuc", "soan_sua_khu_vuc", "soan_xoa_khu_vuc",
                    "soan_tao_diem_kiem_tra", "soan_sua_diem_kiem_tra", "soan_xoa_diem_kiem_tra"),
            Nhom.TAI_KHOAN, List.of("thong_ke_tai_khoan", "tra_nhat_ky", "chi_tiet_tai_khoan", "danh_muc_quyen",
                    "danh_sach_nhan_vien", "soan_sua_tai_khoan", "soan_khoa_tro_ly_ai", "soan_han_muc_ai", "soan_dat_quyen"));

    /** tool → cac nhom chua no. */
    static final Map<String, Set<Nhom>> NHOM_CUA_TOOL;

    static {
        Map<String, Set<Nhom>> m = new HashMap<>();
        THEO_NHOM.forEach((nhom, tools) -> tools.forEach(t -> m.computeIfAbsent(t, k -> EnumSet.noneOf(Nhom.class)).add(nhom)));
        NHOM_CUA_TOOL = Map.copyOf(m);
    }

    private ToolGroups() { }

    /** Ma nhom hop le tu dau ra bo phan loai; ma la bi bo. Rong = khong loc. */
    public static Set<Nhom> parse(Collection<String> codes) {
        if (codes == null) return Set.of();
        Set<String> hopLe = Arrays.stream(Nhom.values()).map(Enum::name).collect(Collectors.toSet());
        return codes.stream().filter(c -> c != null).map(c -> c.trim().toUpperCase(Locale.ROOT))
                .filter(hopLe::contains).map(Nhom::valueOf)
                .collect(Collectors.toCollection(() -> EnumSet.noneOf(Nhom.class)));
    }

    /** Tool duoc nap trong luot: {@code allowed} (theo vai tro) giao voi cac nhom da chon, cong LUON. */
    public static Set<String> loc(Set<String> allowed, Set<Nhom> nhom) {
        if (nhom == null || nhom.isEmpty() || nhom.size() > TOI_DA_NHOM) return allowed;
        return allowed.stream()
                .filter(t -> LUON.contains(t) || NHOM_CUA_TOOL.getOrDefault(t, Set.of()).stream().anyMatch(nhom::contains))
                .collect(Collectors.toUnmodifiableSet());
    }

    /** Danh sach nhom cho prompt phan loai: "- PHI: phi, hoa don…". */
    public static String moTaChoPhanLoai() {
        return Arrays.stream(Nhom.values()).map(n -> "- " + n.name() + ": " + n.moTa).collect(Collectors.joining("\n"));
    }
}
