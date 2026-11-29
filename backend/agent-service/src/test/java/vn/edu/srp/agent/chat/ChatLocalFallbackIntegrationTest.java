package vn.edu.srp.agent.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.util.UUID;

import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import vn.edu.srp.agent.conversation.ConversationDoc;
import vn.edu.srp.agent.conversation.MessageDoc;

/** Chat noi bo van tra loi duoc noi quy khi chua cap khoa LLM; khong goi nha cung cap AI. */
@SpringBootTest
@AutoConfigureMockMvc
class ChatLocalFallbackIntegrationTest {

    static final String USER_ID = "9f5e5c4a-4b8e-4e50-9f4f-5f4f9f8f1a11";
    static MockWebServer gateway = new MockWebServer();

    @BeforeAll
    static void start() throws IOException {
        gateway.start();
        gateway.enqueue(new MockResponse().setResponseCode(200).setHeader("Content-Type", "application/json")
                .setBody("{\"userId\":\"" + USER_ID + "\",\"username\":\"resident-local\",\"fullName\":\"Cư Dân Local\",\"roles\":[\"RESIDENT\"],\"aiAgentEnabled\":true}"));
    }

    @AfterAll
    static void stop() throws IOException { gateway.shutdown(); }

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        // Bean Spring AI can khoi tao voi key gia; srp.agent.llm-api-key van rong de
        // ChatService khong bao gio goi nha cung cap trong test fallback.
        r.add("spring.ai.openai.api-key", () -> "test-only-not-called");
        r.add("srp.agent.llm-api-key", () -> "");
        r.add("srp.agent.gateway-url", () -> gateway.url("/").toString().replaceAll("/$", ""));
        r.add("spring.datasource.url", () -> System.getenv().getOrDefault("TEST_DB_URL", "jdbc:postgresql://localhost:55432/srp_agent_test") + "?currentSchema=agent");
        r.add("spring.data.mongodb.uri", () -> "mongodb://localhost:" + System.getenv().getOrDefault("MONGO_PORT", "57017") + "/srp_agent_test");
        r.add("spring.data.redis.port", () -> System.getenv().getOrDefault("REDIS_PORT", "56379"));
        r.add("spring.data.redis.database", () -> "7");
    }

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired MongoTemplate mongo;
    @Autowired StringRedisTemplate redis;

    @BeforeEach
    void seedLocalKnowledge() {
        mongo.remove(Query.query(Criteria.where("userId").is(UUID.fromString(USER_ID))), ConversationDoc.class);
        var keys = redis.keys("agent:rate:" + USER_ID + ":*");
        if (keys != null && !keys.isEmpty()) redis.delete(keys);
        jdbc.update("DELETE FROM knowledge_chunk");
        jdbc.update("DELETE FROM knowledge_version");
        UUID version = UUID.randomUUID();
        jdbc.update("INSERT INTO knowledge_version (id, file_name, uploaded_by, chunk_count, embedding_mode, active) VALUES (?, ?, ?, ?, ?, TRUE)",
                version, "noi-quy-local.md", "admin", 1, "LOCAL");
        jdbc.update("INSERT INTO knowledge_chunk (id, version_id, heading_path, content, embedding) VALUES (?, ?, ?, ?, ?::public.vector)",
                UUID.randomUUID(), version, "Tiện ích › Hồ bơi",
                "Hồ bơi mở cửa từ 6:00 đến 21:00 mỗi ngày.", vectorLiteral());
    }

    @Test
    void traLoiNoiQuyKhongCanLlmVaLuuDuocDeDanhGia() throws Exception {
        var result = mvc.perform(post("/chat").contentType(MediaType.APPLICATION_JSON)
                        .header("X-User-Id", USER_ID).header("X-Roles", "RESIDENT")
                        .header("Authorization", "Bearer local")
                        .content("{\"message\":\"hồ bơi mở cửa mấy giờ\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reply").value(org.hamcrest.Matchers.containsString("6:00 đến 21:00")))
                .andExpect(jsonPath("$.citations[0].headingPath").value("Tiện ích › Hồ bơi"))
                .andExpect(jsonPath("$.messageId").isNotEmpty())
                .andExpect(jsonPath("$.toolsUsed").isEmpty())
                .andReturn();

        assertThat(result.getResponse().getContentAsString()).doesNotContain("chưa được cấu hình");
        assertThat(mongo.find(Query.query(Criteria.where("model").is("LOCAL_KNOWLEDGE")), MessageDoc.class))
                .anyMatch(m -> "ASSISTANT".equals(m.role()) && m.kind() == null);
    }

    private static String vectorLiteral() {
        StringBuilder out = new StringBuilder("[");
        for (int i = 0; i < 768; i++) {
            if (i > 0) out.append(',');
            out.append('0');
        }
        return out.append(']').toString();
    }
}
