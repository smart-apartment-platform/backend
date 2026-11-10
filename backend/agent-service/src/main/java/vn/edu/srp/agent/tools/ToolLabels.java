package vn.edu.srp.agent.tools;

import java.util.Map;

/** Nhan tieng Viet hien tren stream khi tro ly dang goi tool. */
public final class ToolLabels {

    public static final String GENERIC = "Đang xử lý…";

    private static final Map<String, String> LABELS = Map.ofEntries(
            Map.entry("hoa_don_cua_toi", "Đang tra cứu hóa đơn…"),
            Map.entry("can_ho_cua_toi", "Đang xem thông tin căn hộ…"),
            Map.entry("khach_cua_toi", "Đang tra cứu khách thăm…"),
            Map.entry("don_hang_cua_toi", "Đang tra cứu đơn hàng…"),
            Map.entry("yeu_cau_cua_toi", "Đang tra cứu yêu cầu sửa chữa…"),
            Map.entry("thong_bao_cua_toi", "Đang xem thông báo…"),
            Map.entry("lich_bao_tri", "Đang xem lịch bảo trì…"),
            Map.entry("tien_ich", "Đang xem tiện ích…"),
            Map.entry("soan_dang_ky_khach", "Đang soạn thẻ xác nhận…"),
            Map.entry("soan_yeu_cau_sua_chua", "Đang soạn thẻ xác nhận…"),
            Map.entry("soan_dat_tien_ich", "Đang soạn thẻ xác nhận…"),
            Map.entry("dang_co_mat", "Đang kiểm tra người đang có mặt…"),
            Map.entry("lich_su_ra_vao", "Đang tra cứu lịch sử ra vào…"),
            Map.entry("su_kien_an_ninh", "Đang xem sự kiện an ninh…"),
            Map.entry("khach_theo_can", "Đang tra cứu khách theo căn hộ…"),
            Map.entry("don_hang_cho_giao", "Đang xem đơn hàng chờ giao…"),
            Map.entry("tra_cuu_cu_dan", "Đang tra cứu cư dân…"),
            Map.entry("tra_bien_so", "Đang tra cứu biển số xe…"),
            Map.entry("luot_bi_tu_choi", "Đang xem các lượt bị từ chối…"),
            Map.entry("soan_su_co", "Đang soạn thẻ xác nhận…"),
            Map.entry("can_ho_chua_thanh_toan", "Đang tra cứu căn hộ chưa thanh toán…"),
            Map.entry("doanh_thu", "Đang tổng hợp doanh thu…"),
            Map.entry("yeu_cau_dang_mo", "Đang xem yêu cầu đang mở…"),
            Map.entry("danh_sach_nhan_vien", "Đang xem danh sách nhân viên…"),
            Map.entry("soan_phan_cong", "Đang soạn thẻ xác nhận…"),
            Map.entry("viec_cho_duyet", "Đang xem việc chờ duyệt…"),
            Map.entry("hop_dong_sap_het_han", "Đang xem hợp đồng sắp hết hạn…"),
            Map.entry("soan_thong_bao", "Đang soạn thẻ xác nhận…"),
            Map.entry("cau_hinh_tuan_tra", "Đang xem khu vực và ca trực…"),
            Map.entry("lich_truc", "Đang xem lịch trực…"),
            Map.entry("bao_cao_tuan_tra", "Đang tổng hợp báo cáo tuần tra…"),
            Map.entry("soan_phan_cong_ca_truc", "Đang soạn thẻ xác nhận…"),
            Map.entry("soan_huy_phan_cong_ca", "Đang soạn thẻ xác nhận…"),
            Map.entry("soan_tao_ca_truc", "Đang soạn thẻ xác nhận…"),
            Map.entry("soan_duyet_khach", "Đang soạn thẻ xác nhận…"),
            Map.entry("soan_duyet_dat_tien_ich", "Đang soạn thẻ xác nhận…"),
            Map.entry("soan_duyet_doi_thong_tin", "Đang soạn thẻ xác nhận…"),
            Map.entry("soan_cap_nhat_su_co", "Đang soạn thẻ xác nhận…"),
            Map.entry("soan_lich_bao_tri", "Đang soạn thẻ xác nhận…"),
            Map.entry("thong_ke_tai_khoan", "Đang thống kê tài khoản…"),
            Map.entry("tra_nhat_ky", "Đang tra nhật ký hệ thống…"),
            Map.entry("tra_noi_quy", "Đang tra cứu nội quy…"));

    private ToolLabels() { }

    public static String of(String name) {
        return name == null ? GENERIC : LABELS.getOrDefault(name, GENERIC);
    }
}
