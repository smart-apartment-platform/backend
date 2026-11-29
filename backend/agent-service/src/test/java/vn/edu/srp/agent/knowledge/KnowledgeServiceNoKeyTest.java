package vn.edu.srp.agent.knowledge;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import vn.edu.srp.agent.config.AgentProperties;

class KnowledgeServiceNoKeyTest {

    private final KnowledgeService svc = new KnowledgeService(mock(JdbcTemplate.class),
            texts -> { throw new AssertionError("khong duoc goi embedding"); },
            new AgentProperties("http://x", 1000, 5, 30, 20, 10, 5, 0.5, "m", ""), "");

    @Test
    void napDuocBangLexicalFallbackKhiThieuKhoa() {
        assertThatCode(() -> svc.replace("a.md", "# A\nx", "admin")).doesNotThrowAnyException();
    }

    @Test
    void cauHoiRongVanTraVeRong() {
        assertThat(svc.search(" ")).isEmpty();
    }
}
