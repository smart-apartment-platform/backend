package vn.edu.srp.agent;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import vn.edu.srp.agent.config.AgentProperties;

/**
 * Khoa API de RONG nhu khi `cp .env.example .env` (bien ton tai nhung ""), ghim trong test de khong
 * phu thuoc shell da export khoa that hay chua: dich vu van phai khoi dong, chat bao "chua cau hinh".
 */
@SpringBootTest(properties = {
        "AGENT_LLM_API_KEY=",
        "AGENT_EMBEDDING_API_KEY=",
        "spring.datasource.url=${TEST_DB_URL:jdbc:postgresql://localhost:55432/srp_agent_test}?currentSchema=agent",
        "spring.data.mongodb.uri=mongodb://localhost:${MONGO_PORT:57017}/srp_agent_test"
})
class AgentServiceApplicationTests {

    @Autowired
    AgentProperties props;
    @Autowired
    Environment env;

    @Test
    void contextLoadsVaDocDuCauHinh() {
        assertThat(props.maxToolCalls()).isEqualTo(5);
        assertThat(props.timeoutSeconds()).isEqualTo(30);
        assertThat(props.llmConfigured()).isFalse();
    }

    @Test
    void khoaRongThiSpringAiNhanGiaTriGiuCho() {
        assertThat(env.getProperty("spring.ai.openai.api-key")).isEqualTo("chua-cau-hinh");
        assertThat(env.getProperty("spring.ai.openai.embedding.api-key")).isEqualTo("chua-cau-hinh");
        assertThat(env.getProperty("srp.agent.llm-api-key")).isEmpty();
    }
}
