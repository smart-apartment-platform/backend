package vn.edu.srp.agent;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import vn.edu.srp.agent.config.AgentProperties;

@SpringBootTest(properties = {
        "spring.datasource.url=${TEST_DB_URL:jdbc:postgresql://localhost:55432/srp_agent_test}?currentSchema=agent",
        "spring.data.mongodb.uri=mongodb://localhost:${MONGO_PORT:57017}/srp_agent_test"
})
class AgentServiceApplicationTests {

    @Autowired
    AgentProperties props;

    @Test
    void contextLoadsVaDocDuCauHinh() {
        assertThat(props.maxToolCalls()).isEqualTo(5);
        assertThat(props.timeoutSeconds()).isEqualTo(30);
        assertThat(props.llmConfigured()).isFalse();
    }
}
