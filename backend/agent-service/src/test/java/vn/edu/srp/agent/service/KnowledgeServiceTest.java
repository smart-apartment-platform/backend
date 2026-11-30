package vn.edu.srp.agent.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.JdbcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import vn.edu.srp.agent.config.AgentProperties;
import vn.edu.srp.agent.exception.AgentException;

@JdbcTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({KnowledgeService.class, KnowledgeServiceTest.Cfg.class})
@TestPropertySource(properties = {
        "spring.datasource.url=${TEST_DB_URL:jdbc:postgresql://localhost:55432/srp_agent_test}?currentSchema=agent",
        // Cung bien voi application.yml, de CI tro sang user cua DB test (DB_USER/DB_PASSWORD).
        "spring.datasource.username=${DB_USER:agent_user}", "spring.datasource.password=${DB_PASSWORD:agent_dev}",
        "spring.flyway.schemas=agent", "spring.flyway.default-schema=agent",
        "AGENT_EMBEDDING_API_KEY=test-key"})
class KnowledgeServiceTest {

    /** Vector gia: chieu 0 = co chu "bơi", chieu 1 = co chu "gym", con lai 0. Chu "LOI" → nem loi. */
    @TestConfiguration
    static class Cfg {
        @Bean AgentProperties props() { return new AgentProperties("http://x", 1000, 5, 30, 20, 10, 5, 0.65, "m", ""); }
        @Bean KnowledgeService.Embedder embedder() {
            return texts -> texts.stream().map(t -> {
                if (t.contains("LOI")) throw new IllegalStateException("embedding loi");
                float[] v = new float[768];
                v[0] = t.toLowerCase().contains("bơi") ? 1f : 0f;
                v[1] = t.toLowerCase().contains("gym") ? 1f : 0f;
                v[2] = 0.01f;
                return v;
            }).toList();
        }
    }

    @Autowired KnowledgeService svc;
    @Autowired JdbcTemplate jdbc;
    @Autowired AgentProperties props;

    @BeforeEach
    void xoa() { jdbc.update("DELETE FROM knowledge_version"); }

    @Test
    void napThayTronGoiVaTim() {
        svc.replace("v1.md", "# Nội quy\n## Hồ bơi\nMở 6:00.\n## Phòng gym\nMở 5:30.", "admin");
        assertThat(svc.search("hồ bơi mấy giờ mở").get(0).headingPath()).endsWith("Hồ bơi");
        svc.replace("v2.md", "# Nội quy mới\n## Phòng gym\nMở 7:00.", "admin");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM knowledge_version WHERE active", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM knowledge_chunk", Integer.class)).isEqualTo(1);
        assertThat(svc.search("hồ bơi")).isEmpty();
    }

    @Test
    void tieuDeVaTenFileQuaDaiBiCat() {
        svc.replace("f".repeat(300) + ".md", "# " + "H".repeat(600) + "\nNội dung bơi", "admin");
        assertThat(jdbc.queryForObject("SELECT max(length(heading_path)) FROM knowledge_chunk", Integer.class)).isEqualTo(500);
        assertThat(jdbc.queryForObject("SELECT length(file_name) FROM knowledge_version WHERE active", Integer.class)).isEqualTo(200);
    }

    @Test
    void timKiemEmbeddingLoiThanh503() {
        svc.replace("v1.md", "# A\n## Hồ bơi\nMở 6:00.", "admin");
        assertThatThrownBy(() -> svc.search("LOI"))
                .isInstanceOfSatisfying(vn.edu.srp.agent.exception.AgentException.class, e -> {
                    assertThat(e.status().value()).isEqualTo(503);
                    assertThat(e.getMessage()).doesNotContain("embedding loi");
                });
    }

    @Test
    void fileRongKhongMatKhoCu() {
        svc.replace("v1.md", "# A\n## Hồ bơi\nMở 6:00.", "admin");
        assertThatThrownBy(() -> svc.replace("trong.md", "   ", "admin")).isInstanceOf(RuntimeException.class);
        assertThat(svc.search("bơi")).isNotEmpty();
    }

    @Test
    void thieuKhoaDungLexicalFallbackVaGhiCheDoLocal() {
        KnowledgeService local = new KnowledgeService(jdbc,
                texts -> { throw new AssertionError("khong duoc goi embedding"); }, props, "");

        local.replace("local.md", "# Nội quy\n## Hồ bơi\nMở 6:00.", "admin");

        assertThat(local.search("hồ bơi mấy giờ")).singleElement()
                .satisfies(hit -> {
                    assertThat(hit.headingPath()).endsWith("Hồ bơi");
                    assertThat(hit.content()).contains("Mở 6:00");
                    assertThat(hit.score()).isGreaterThanOrEqualTo(0.5);
                });
        assertThat(jdbc.queryForObject("SELECT embedding_mode FROM knowledge_version WHERE active", String.class))
                .isEqualTo("LOCAL");
    }

    @Test
    void lexicalKhongNhanLamThuKyTrongCauHoiDoanhThuLaThuCungVaDangKy() {
        KnowledgeService local = new KnowledgeService(jdbc,
                texts -> { throw new AssertionError("khong duoc goi embedding"); }, props, "");
        local.replace("noi-quy.md", """
                # Nội quy
                ## Thú cưng
                Cư dân nuôi thú cưng phải đăng ký với ban quản lý.
                ## Thi công sửa chữa
                Cư dân phải đăng ký thi công trước 3 ngày.
                """, "admin");

        assertThat(local.search("doanh thu kỳ này")).isEmpty();
        assertThat(local.search("doanh thu tháng này")).isEmpty();
    }

    @Test
    void embeddingLoiKhongMatKhoCu() {
        svc.replace("v1.md", "# A\n## Hồ bơi\nMở 6:00.", "admin");
        assertThatThrownBy(() -> svc.replace("v2.md", "# B\n## Hồ bơi\nMở 6:00.\n## X\nLOI", "admin"))
                .isInstanceOf(IllegalStateException.class);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM knowledge_version", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT file_name FROM knowledge_version WHERE active", String.class)).isEqualTo("v1.md");
        assertThat(svc.search("bơi")).isNotEmpty();
    }

    @Test
    void overviewLietKeHienTaiVaLichSu() {
        svc.replace("v1.md", "# A\nx", "admin");
        svc.replace("v2.md", "# A\ny", "admin");
        var o = svc.overview();
        assertThat((List<?>) o.get("current")).hasSize(1);
        assertThat((List<?>) o.get("history")).hasSize(2);
    }

    @Test
    void invalidRemoteVectorsDoNotReplaceActiveKnowledge() {
        svc.replace("valid.md", "# Hồ bơi\nMở 6:00.", "admin");
        for (List<float[]> invalid : List.of(List.<float[]>of(), List.of(new float[10]), List.of(new float[768]), List.of(new float[]{Float.NaN}))) {
            KnowledgeService broken = new KnowledgeService(jdbc, texts -> invalid, props, "test-key");
            assertThatThrownBy(() -> broken.replace("broken.md", "# Gym\nMở 7:00.", "admin"))
                    .isInstanceOf(vn.edu.srp.agent.exception.AgentException.class);
            assertThat(jdbc.queryForObject("SELECT file_name FROM knowledge_version WHERE active", String.class)).isEqualTo("valid.md");
        }
    }
}
