package vn.edu.srp.agent.tools;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.springframework.ai.tool.annotation.Tool;
import vn.edu.srp.agent.action.QuanLyTools;
import vn.edu.srp.agent.action.WriteTools;
import vn.edu.srp.agent.knowledge.KnowledgeTools;
import vn.edu.srp.agent.web.RequestUser;

/**
 * Ten tool khai bao o HAI noi (luat quyen trong ToolCatalog.RULES va @Tool(name) trong tung lop).
 * Go sai mot ben thi tool lang le bien mat khoi moi vai tro — test nay bat loi do.
 */
class ToolCatalogConsistencyTest {

    private static Set<String> tenTrongCode() {
        return Stream.of(ResidentTools.class, SecurityTools.class, ManagerTools.class, AdminTools.class,
                        WriteTools.class, QuanLyTools.class, KnowledgeTools.class)
                .flatMap(c -> Arrays.stream(c.getDeclaredMethods()))
                .filter(m -> m.isAnnotationPresent(Tool.class))
                .map(m -> m.getAnnotation(Tool.class).name())
                .collect(Collectors.toSet());
    }

    private static Set<String> choPhep(Set<String> roles, Set<String> perms) {
        return ToolCatalog.RULES.allowedNames(new RequestUser(UUID.randomUUID(), roles, perms, "Bearer x"));
    }

    @Test
    void moiToolTrongCodeDeuCoLuatQuyenVaNguocLai() {
        assertThat(ToolCatalog.RULES.map().keySet()).containsExactlyInAnyOrderElementsOf(tenTrongCode());
        assertThat(tenTrongCode()).hasSize(42);
    }

    @Test
    void soToolNapMoiLuotTheoVaiTro() {
        assertThat(choPhep(Set.of("RESIDENT"), Set.of())).hasSize(12);
        assertThat(choPhep(Set.of("SECURITY"), Set.of())).hasSize(11);
        assertThat(choPhep(Set.of("MANAGER"), Set.of())).hasSize(23);
        // Gateway mo rong ADMIN thanh ADMIN,MANAGER,SECURITY.
        assertThat(choPhep(Set.of("ADMIN", "MANAGER", "SECURITY"), Set.of())).hasSize(31);
        assertThat(choPhep(Set.of("SECURITY"), Set.of("REQUEST_MANAGE"))).hasSize(14);
        assertThat(choPhep(Set.of("MANAGER"), Set.of("INCIDENT_HANDLE"))).hasSize(25);
        // Quan ly duoc cap PATROL_CONFIG moi thay tool soan ca truc/phan cong ca.
        assertThat(choPhep(Set.of("MANAGER"), Set.of("PATROL_CONFIG")))
                .hasSize(26).contains("soan_phan_cong_ca_truc", "soan_huy_phan_cong_ca", "soan_tao_ca_truc");
        assertThat(choPhep(Set.of("MANAGER"), Set.of())).doesNotContain("soan_phan_cong_ca_truc");
    }
}
