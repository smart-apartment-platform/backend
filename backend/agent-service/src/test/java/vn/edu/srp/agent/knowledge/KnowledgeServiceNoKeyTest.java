package vn.edu.srp.agent.knowledge;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import vn.edu.srp.agent.config.AgentProperties;
import vn.edu.srp.agent.web.AgentException;

class KnowledgeServiceNoKeyTest {

    private final KnowledgeService svc = new KnowledgeService(null,
            texts -> { throw new AssertionError("khong duoc goi embedding"); },
            new AgentProperties("http://x", 1000, 20, 200, 5, 30, 20, 10, 5, 0.5, "m", ""), "");

    @Test
    void napBao503KhiThieuKhoa() {
        assertThatThrownBy(() -> svc.replace("a.md", "# A\nx", "admin"))
                .isInstanceOfSatisfying(AgentException.class, e -> assertThat(e.getMessage()).contains("khóa API embedding"));
    }

    @Test
    void timBao503KemLyDoKhiThieuKhoa() {
        assertThatThrownBy(() -> svc.search("hồ bơi")).isInstanceOfSatisfying(AgentException.class, e -> {
            assertThat(e.status().value()).isEqualTo(503);
            assertThat(e.getMessage()).contains("khóa API embedding");
        });
        assertThat(svc.search(" ")).isEmpty();
    }
}
