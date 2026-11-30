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
            Map.entry("tra_noi_quy", r("RESIDENT", "SECURITY", "MANAGER", "ADMIN"))));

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
                       vn.edu.srp.agent.knowledge.KnowledgeTools knowledge) {
        // Chi giu doi tuong co method @Tool (xet lop goc qua AopUtils vi bean co the la proxy); ToolCallbacks.from nem loi neu khong co.
        Object[] coTool = Stream.of(resident, security, manager, admin, write, quanLy, knowledge)
                .filter(o -> Arrays.stream(AopUtils.getTargetClass(o).getMethods())
                        .anyMatch(m -> m.isAnnotationPresent(Tool.class)))
                .toArray();
        this.all = Arrays.asList(ToolCallbacks.from(coTool));
    }

    public Set<String> allowedNames(RequestUser u) {
        return RULES.allowedNames(u);
    }

    public List<ToolCallback> callbacksFor(RequestUser u) {
        Set<String> ok = allowedNames(u);
        return all.stream().filter(cb -> ok.contains(cb.getToolDefinition().name())).toList();
    }
}
