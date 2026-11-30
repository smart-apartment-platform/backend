package vn.edu.srp.agent.tools;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import vn.edu.srp.agent.exception.GatewayCallException;
import vn.edu.srp.agent.dto.RequestUser;
import vn.edu.srp.agent.exception.AgentException;

class ToolSupportTest {

    private ToolContext ctx(int max) {
        var turn = new TurnContext(new RequestUser(UUID.randomUUID(), Set.of("RESIDENT"), Set.of(), "Bearer x"), "c1", max);
        return new ToolContext(Map.of(ToolSupport.CONTEXT_KEY, turn));
    }

    @Test
    void ghiLogVaTraJson() {
        var c = ctx(5);
        String out = ToolSupport.run(c, "hoa_don_cua_toi", "{}", () -> Map.of("totalDue", 100));
        assertThat(out).contains("\"totalDue\":100");
        assertThat(ToolSupport.turn(c).logs()).singleElement().extracting("status").isEqualTo("OK");
    }

    @Test
    void loi403ThanhCauKhongCoQuyen() {
        String out = ToolSupport.run(ctx(5), "doanh_thu", "{}", () -> { throw new GatewayCallException(403, "x"); });
        assertThat(out).contains("Bạn không có quyền xem thông tin này");
    }

    @Test
    void loiCoKyTuDacBietVanLaJsonHopLe() throws Exception {
        String out = ToolSupport.run(ctx(5), "x", "{}", () -> { throw new GatewayCallException(400, "sai \"ngay\" \\ dong\nmoi"); });
        var n = new com.fasterxml.jackson.databind.ObjectMapper().readTree(out);
        assertThat(n.path("loi").asText()).isEqualTo("Yêu cầu chưa hợp lệ: sai \"ngay\" \\ dong\nmoi");
    }

    @Test
    void loiNghiepVuTiengVietDuocBaoLaiChoLlm() {
        String out = ToolSupport.run(ctx(5), "tra_noi_quy", "{}", () -> {
            throw new vn.edu.srp.agent.exception.AgentException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE, "Chưa cấu hình khóa API embedding.");
        });
        assertThat(out).contains("Chưa cấu hình khóa API embedding.");
    }

    @Test
    void vuotSoLanGoiTool() {
        var c = ctx(1);
        ToolSupport.run(c, "a", "{}", () -> "ok");
        String out = ToolSupport.run(c, "b", "{}", () -> "ok");
        assertThat(out).contains("vượt giới hạn");
        assertThat(ToolSupport.turn(c).logs()).extracting("status").containsExactly("OK", "TU_CHOI");
    }

    @Test
    void luotDaHuyThiKhongChayTool() {
        var c = ctx(5);
        ToolSupport.turn(c).cancel();
        String out = ToolSupport.run(c, "hoa_don_cua_toi", "{}", () -> { throw new AssertionError("khong duoc goi"); });
        assertThat(out).contains("hết thời gian");
        assertThat(ToolSupport.turn(c).logs()).isEmpty();
    }
}
