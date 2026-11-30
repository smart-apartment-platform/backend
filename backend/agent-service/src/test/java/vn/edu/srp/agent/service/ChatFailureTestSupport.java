package vn.edu.srp.agent.service;

import java.util.concurrent.TimeUnit;

import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.springframework.test.context.DynamicPropertyRegistry;

/** LLM/gateway gia cho test loi: tin nhan chua "CHAM" → LLM tra cham 3 s, chua "LOI500" → 500. */
final class ChatFailureTestSupport {

    static final String USER_ID = "7a1b2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d";

    private ChatFailureTestSupport() {}

    static void wire(MockWebServer llm, MockWebServer gateway) {
        gateway.setDispatcher(new Dispatcher() {
            @Override public MockResponse dispatch(RecordedRequest r) {
                if (r.getPath().startsWith("/api/v1/identity/auth/me"))
                    return ChatFlowIntegrationTest.json("{\"userId\":\"" + USER_ID + "\",\"username\":\"cudan02\",\"fullName\":\"Cư Dân Hai\",\"roles\":[\"RESIDENT\"],\"aiAgentEnabled\":true}");
                return new MockResponse().setResponseCode(404);
            }
        });
        llm.setDispatcher(new Dispatcher() {
            @Override public MockResponse dispatch(RecordedRequest r) {
                String body = r.getBody().readUtf8();
                if (body.contains("bộ phân loại"))
                    return ChatFlowIntegrationTest.json(ChatFlowIntegrationTest.chat("{\\\"trongPhamVi\\\":true,\\\"loai\\\":null}"));
                // Soan the ngay (kem usage 10+5), roi lan goi sau khi chay tool thi treo (het gio luot).
                if (body.contains("THE_CHAM") && !body.contains("\"role\":\"tool\""))
                    return ChatFlowIntegrationTest.json("{\"id\":\"t\",\"object\":\"chat.completion\",\"created\":1,\"model\":\"m\",\"choices\":[{\"index\":0,"
                            + "\"message\":{\"role\":\"assistant\",\"content\":null,\"tool_calls\":[{\"id\":\"c1\",\"type\":\"function\",\"function\":"
                            + "{\"name\":\"soan_dang_ky_khach\",\"arguments\":\"{\\\"fullName\\\":\\\"Minh\\\",\\\"validFrom\\\":\\\"2026-10-27T18:00:00+07:00\\\","
                            + "\\\"validTo\\\":\\\"2026-10-27T20:00:00+07:00\\\"}\"}}]},\"finish_reason\":\"tool_calls\"}],"
                            + "\"usage\":{\"prompt_tokens\":10,\"completion_tokens\":5,\"total_tokens\":15}}");
                if (body.contains("LOI500")) return new MockResponse().setResponseCode(500).setBody("{\"error\":\"boom\"}");
                return ChatFlowIntegrationTest.json(ChatFlowIntegrationTest.chat("Trả lời muộn."))
                        .setHeadersDelay(3, TimeUnit.SECONDS);
            }
        });
    }

    static void props(DynamicPropertyRegistry r, MockWebServer llm, MockWebServer gateway) {
        r.add("spring.ai.openai.base-url", () -> llm.url("/").toString().replaceAll("/$", ""));
        r.add("spring.ai.openai.chat.completions-path", () -> "/v1/chat/completions");
        r.add("spring.ai.openai.api-key", () -> "test");
        r.add("spring.ai.retry.max-attempts", () -> "1");
        r.add("srp.agent.llm-api-key", () -> "test");
        r.add("srp.agent.fallback-models", () -> "");   // test loi giu hanh vi mot model
        r.add("srp.agent.gateway-url", () -> gateway.url("/").toString().replaceAll("/$", ""));
        r.add("spring.datasource.url", () -> System.getenv().getOrDefault("TEST_DB_URL", "jdbc:postgresql://localhost:55432/srp_agent_test") + "?currentSchema=agent");
        r.add("spring.data.mongodb.uri", () -> "mongodb://localhost:" + System.getenv().getOrDefault("MONGO_PORT", "57017") + "/srp_agent_test");
        r.add("spring.data.redis.port", () -> System.getenv().getOrDefault("REDIS_PORT", "56379"));
        r.add("spring.data.redis.database", () -> "7");
    }
}
