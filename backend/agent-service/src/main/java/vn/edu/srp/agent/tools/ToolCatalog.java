package vn.edu.srp.agent.tools;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.aop.support.AopUtils;
import org.springframework.stereotype.Component;
import vn.edu.srp.agent.web.RequestUser;

/**
 * Ai duoc dung tool nao. LLM CHI thay tool duoc phep trong luot nay (bao ve lop 1); gateway van
 * chan lan nua khi tool goi API (lop 2). ADMIN da duoc gateway mo rong thanh ADMIN,MANAGER,SECURITY.
 */
@Component
public class ToolCatalog {

    record Rule(Set<String> roles, Set<String> perms) {
        boolean allows(RequestUser u) {
            return roles.stream().anyMatch(u::hasRole) || perms.stream().anyMatch(u::hasPerm);
        }
    }

    public static final Rules RULES = new Rules(Map.ofEntries(
            Map.entry("hoa_don_cua_toi", r("RESIDENT")), Map.entry("can_ho_cua_toi", r("RESIDENT")),
            Map.entry("khach_cua_toi", r("RESIDENT")), Map.entry("don_hang_cua_toi", r("RESIDENT")),
            Map.entry("yeu_cau_cua_toi", r("RESIDENT")), Map.entry("thong_bao_cua_toi", r("RESIDENT")),
            Map.entry("lich_bao_tri", r("RESIDENT")), Map.entry("tien_ich", r("RESIDENT")),
            Map.entry("soan_dang_ky_khach", r("RESIDENT")), Map.entry("soan_yeu_cau_sua_chua", r("RESIDENT")),
            Map.entry("soan_dat_tien_ich", r("RESIDENT")),
            Map.entry("dang_co_mat", r("SECURITY", "MANAGER")), Map.entry("lich_su_ra_vao", r("SECURITY", "MANAGER")),
            Map.entry("su_kien_an_ninh", r("SECURITY", "MANAGER")), Map.entry("khach_theo_can", r("SECURITY", "MANAGER")),
            Map.entry("don_hang_cho_giao", r("SECURITY", "MANAGER")), Map.entry("tra_cuu_cu_dan", r("SECURITY")),
            Map.entry("tra_bien_so", r("SECURITY", "MANAGER")), Map.entry("luot_bi_tu_choi", r("SECURITY", "MANAGER")),
            Map.entry("soan_su_co", new Rule(Set.of("SECURITY"), Set.of("INCIDENT_HANDLE"))),
            Map.entry("can_ho_chua_thanh_toan", r("MANAGER")), Map.entry("doanh_thu", r("MANAGER")),
            Map.entry("yeu_cau_dang_mo", new Rule(Set.of("MANAGER"), Set.of("REQUEST_MANAGE"))),
            Map.entry("danh_sach_nhan_vien", new Rule(Set.of("MANAGER"), Set.of("REQUEST_MANAGE", "PATROL_CONFIG"))),
            Map.entry("soan_phan_cong", new Rule(Set.of("MANAGER"), Set.of("REQUEST_MANAGE"))),
            Map.entry("viec_cho_duyet", r("MANAGER")), Map.entry("hop_dong_sap_het_han", r("MANAGER")),
            Map.entry("soan_thong_bao", new Rule(Set.of("MANAGER"), Set.of("NOTIFICATION_SEND"))),
            // Tuan tra: MANAGER chi xem; ghi can ADMIN hoac quyen PATROL_CONFIG (giong luat gateway).
            Map.entry("cau_hinh_tuan_tra", new Rule(Set.of("MANAGER"), Set.of("PATROL_CONFIG"))),
            Map.entry("lich_truc", new Rule(Set.of("MANAGER"), Set.of("PATROL_CONFIG"))),
            Map.entry("bao_cao_tuan_tra", r("MANAGER")),
            Map.entry("soan_phan_cong_ca_truc", new Rule(Set.of("ADMIN"), Set.of("PATROL_CONFIG"))),
            Map.entry("soan_huy_phan_cong_ca", new Rule(Set.of("ADMIN"), Set.of("PATROL_CONFIG"))),
            Map.entry("soan_tao_ca_truc", new Rule(Set.of("ADMIN"), Set.of("PATROL_CONFIG"))),
            Map.entry("soan_duyet_khach", r("MANAGER")), Map.entry("soan_duyet_dat_tien_ich", r("MANAGER")),
            Map.entry("soan_duyet_doi_thong_tin", r("MANAGER")), Map.entry("soan_lich_bao_tri", r("MANAGER")),
            Map.entry("soan_cap_nhat_su_co", new Rule(Set.of("SECURITY"), Set.of("INCIDENT_HANDLE"))),
            Map.entry("thong_ke_tai_khoan", r("ADMIN")), Map.entry("tra_nhat_ky", r("ADMIN")),
            Map.entry("tra_noi_quy", r("RESIDENT", "SECURITY", "MANAGER", "ADMIN")),
            // --- Cu dan (CuDanTools): service loc theo X-User-Id nen chi RESIDENT dung duoc.
            Map.entry("ho_gia_dinh_cua_toi", r("RESIDENT")), Map.entry("cai_dat_thong_bao", r("RESIDENT")),
            Map.entry("lich_su_thanh_toan", r("RESIDENT")),
            Map.entry("soan_huy_khach", r("RESIDENT")), Map.entry("soan_huy_yeu_cau", r("RESIDENT")),
            Map.entry("soan_danh_gia_yeu_cau", r("RESIDENT")), Map.entry("soan_huy_dat_tien_ich", r("RESIDENT")),
            Map.entry("soan_danh_dau_da_doc", r("RESIDENT")), Map.entry("soan_yeu_cau_mang_hang", r("RESIDENT")),
            Map.entry("soan_them_xe", r("RESIDENT")), Map.entry("soan_sua_xe", r("RESIDENT")), Map.entry("soan_xoa_xe", r("RESIDENT")),
            Map.entry("soan_them_thanh_vien", r("RESIDENT")), Map.entry("soan_xoa_thanh_vien", r("RESIDENT")),
            Map.entry("soan_doi_thong_tin", r("RESIDENT")), Map.entry("soan_huy_doi_thong_tin", r("RESIDENT")),
            Map.entry("soan_bao_khan_cap", r("RESIDENT")), Map.entry("soan_huy_khan_cap", r("RESIDENT")),
            Map.entry("soan_cai_dat_thong_bao", r("RESIDENT")),
            // --- Bao ve (BaoVeTools).
            Map.entry("khan_cap_dang_mo", r("SECURITY", "MANAGER")),
            Map.entry("danh_sach_cua", new Rule(Set.of("SECURITY"), Set.of("DOOR_CONTROL", "CAMERA_MANAGE"))),
            Map.entry("mat_cho_xac_nhan", r("SECURITY")), Map.entry("tuan_tra_cua_toi", r("SECURITY")),
            Map.entry("soan_ghi_nhan_buu_kien", new Rule(Set.of("SECURITY"), Set.of("PARCEL_HANDLE"))),
            Map.entry("soan_giao_buu_kien", new Rule(Set.of("SECURITY"), Set.of("PARCEL_HANDLE"))),
            Map.entry("soan_huy_buu_kien", new Rule(Set.of("SECURITY"), Set.of("PARCEL_HANDLE"))),
            Map.entry("soan_xu_ly_canh_bao", new Rule(Set.of("SECURITY"), Set.of("INCIDENT_HANDLE"))),
            Map.entry("soan_xu_ly_khan_cap", r("SECURITY")),
            Map.entry("soan_mo_cua", new Rule(Set.of("SECURITY"), Set.of("DOOR_CONTROL"))),
            Map.entry("soan_ghi_luot_ra_vao", r("SECURITY")), Map.entry("soan_chot_nhan_dien", r("SECURITY")),
            Map.entry("soan_khach_vang_lai", r("SECURITY")), Map.entry("soan_cham_diem_tuan_tra", r("SECURITY")),
            Map.entry("soan_ban_giao_ca", r("SECURITY")), Map.entry("soan_nhan_ban_giao", r("SECURITY")),
            // --- Hoa don (HoaDonTools): billing-service chi cho ADMIN/MANAGER.
            Map.entry("tra_hoa_don", r("MANAGER")), Map.entry("chi_tiet_hoa_don", r("MANAGER")),
            Map.entry("don_gia_loai_phi", r("MANAGER")), Map.entry("soan_tao_hoa_don", r("MANAGER")),
            Map.entry("soan_sua_hoa_don", r("MANAGER")), Map.entry("soan_phat_hanh_hoa_don", r("MANAGER")),
            Map.entry("soan_chay_hoa_don_tu_dong", r("MANAGER")), Map.entry("soan_sua_don_gia", r("MANAGER")),
            Map.entry("soan_ghi_nhan_thanh_toan", r("MANAGER")),
            // --- Quan tri (QuanTriTools): /identity/** chi ADMIN.
            Map.entry("chi_tiet_tai_khoan", r("ADMIN")), Map.entry("danh_muc_quyen", r("ADMIN")),
            Map.entry("soan_sua_tai_khoan", r("ADMIN")), Map.entry("soan_khoa_tro_ly_ai", r("ADMIN")),
            Map.entry("soan_han_muc_ai", r("ADMIN")), Map.entry("soan_dat_quyen", r("ADMIN")),
            Map.entry("diem_kiem_tra", new Rule(Set.of("MANAGER"), Set.of("PATROL_CONFIG"))),
            Map.entry("soan_tao_khu_vuc", new Rule(Set.of("ADMIN"), Set.of("PATROL_CONFIG"))),
            Map.entry("soan_sua_khu_vuc", new Rule(Set.of("ADMIN"), Set.of("PATROL_CONFIG"))),
            Map.entry("soan_xoa_khu_vuc", new Rule(Set.of("ADMIN"), Set.of("PATROL_CONFIG"))),
            Map.entry("soan_tao_diem_kiem_tra", new Rule(Set.of("ADMIN"), Set.of("PATROL_CONFIG"))),
            Map.entry("soan_sua_diem_kiem_tra", new Rule(Set.of("ADMIN"), Set.of("PATROL_CONFIG"))),
            Map.entry("soan_xoa_diem_kiem_tra", new Rule(Set.of("ADMIN"), Set.of("PATROL_CONFIG"))),
            Map.entry("soan_sua_ca_truc", new Rule(Set.of("ADMIN"), Set.of("PATROL_CONFIG"))),
            Map.entry("soan_xoa_ca_truc", new Rule(Set.of("ADMIN"), Set.of("PATROL_CONFIG"))),
            // Cau hinh cong/cua/camera: gateway cho ca SECURITY ghi, nhung agent chi mo cho ADMIN va quyen
            // chi tiet (chat hon gateway) — bao ve thuong khong can, bot tool nap moi luot.
            Map.entry("danh_sach_camera", new Rule(Set.of("SECURITY"), Set.of("CAMERA_MANAGE"))),
            Map.entry("danh_sach_cong_cua", new Rule(Set.of("ADMIN"), Set.of("DOOR_CONTROL", "CAMERA_MANAGE"))),
            Map.entry("soan_tao_cong", new Rule(Set.of("ADMIN"), Set.of("CAMERA_MANAGE"))),
            Map.entry("soan_sua_cong", new Rule(Set.of("ADMIN"), Set.of("CAMERA_MANAGE"))),
            Map.entry("soan_sua_cua", new Rule(Set.of("ADMIN"), Set.of("DOOR_CONTROL"))),
            Map.entry("soan_tao_camera", new Rule(Set.of("ADMIN"), Set.of("CAMERA_MANAGE"))),
            Map.entry("soan_sua_camera", new Rule(Set.of("ADMIN"), Set.of("CAMERA_MANAGE"))),
            // --- Ho so cu tru & van hanh (QuanLyHoSoTools).
            Map.entry("tim_cu_dan", r("MANAGER")), Map.entry("tim_can_ho", r("MANAGER")),
            Map.entry("tim_ho_gia_dinh", r("MANAGER")), Map.entry("tim_hop_dong_thue", r("MANAGER")),
            Map.entry("tim_phuong_tien", r("MANAGER")), Map.entry("lich_bao_tri_toa_nha", r("MANAGER")),
            Map.entry("tien_ich_quan_ly", r("MANAGER")), Map.entry("lich_su_khan_cap", r("SECURITY", "MANAGER")),
            Map.entry("soan_tao_cu_dan", r("MANAGER")), Map.entry("soan_sua_cu_dan", r("MANAGER")),
            Map.entry("soan_dang_ky_tam_tru", r("MANAGER")), Map.entry("soan_tao_can_ho", r("MANAGER")),
            Map.entry("soan_sua_can_ho", r("MANAGER")), Map.entry("soan_tao_ho_gia_dinh", r("MANAGER")),
            Map.entry("soan_sua_ho_gia_dinh", r("MANAGER")), Map.entry("soan_tao_hop_dong_thue", r("MANAGER")),
            Map.entry("soan_sua_hop_dong_thue", r("MANAGER")), Map.entry("soan_cham_dut_hop_dong", r("MANAGER")),
            Map.entry("soan_them_phuong_tien", r("MANAGER")), Map.entry("soan_sua_phuong_tien", r("MANAGER")),
            Map.entry("soan_duyet_phuong_tien", r("MANAGER")),
            Map.entry("soan_trang_thai_yeu_cau", new Rule(Set.of("MANAGER"), Set.of("REQUEST_MANAGE"))),
            Map.entry("soan_huy_lich_bao_tri", r("MANAGER")), Map.entry("soan_sua_tien_ich", r("MANAGER"))));

    private static Rule r(String... roles) {
        return new Rule(Set.of(roles), Set.of());
    }

    public record Rules(Map<String, Rule> map) {
        public Set<String> allowedNames(RequestUser u) {
            return map.entrySet().stream().filter(e -> e.getValue().allows(u)).map(Map.Entry::getKey)
                    .collect(Collectors.toUnmodifiableSet());
        }
    }

    private final List<ToolCallback> all;

    public ToolCatalog(ResidentTools resident, SecurityTools security, ManagerTools manager, AdminTools admin,
                       vn.edu.srp.agent.action.WriteTools write, vn.edu.srp.agent.action.QuanLyTools quanLy,
                       vn.edu.srp.agent.knowledge.KnowledgeTools knowledge, vn.edu.srp.agent.action.CuDanTools cuDan,
                       vn.edu.srp.agent.action.BaoVeTools baoVe, vn.edu.srp.agent.action.HoaDonTools hoaDon,
                       vn.edu.srp.agent.action.QuanTriTools quanTri, vn.edu.srp.agent.action.QuanLyHoSoTools hoSo) {
        // Chi giu doi tuong co method @Tool (xet lop goc qua AopUtils vi bean co the la proxy); ToolCallbacks.from nem loi neu khong co.
        Object[] coTool = Stream.of(resident, security, manager, admin, write, quanLy, knowledge, cuDan, baoVe, hoaDon, quanTri, hoSo)
                .filter(o -> Arrays.stream(AopUtils.getTargetClass(o).getMethods())
                        .anyMatch(m -> m.isAnnotationPresent(Tool.class)))
                .toArray();
        this.all = Arrays.asList(ToolCallbacks.from(coTool));
    }

    public Set<String> allowedNames(RequestUser u) {
        return RULES.allowedNames(u);
    }

    /** Chi tool vai tro duoc phep VA thuoc nhom bo phan loai chon (rong = khong loc theo nhom). */
    public List<ToolCallback> callbacksFor(RequestUser u, Set<ToolGroups.Nhom> nhom) {
        Set<String> ok = ToolGroups.loc(allowedNames(u), nhom);
        return all.stream().filter(cb -> ok.contains(cb.getToolDefinition().name())).toList();
    }
}
