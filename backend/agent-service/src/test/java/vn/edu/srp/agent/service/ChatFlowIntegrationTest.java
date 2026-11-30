package vn.edu.srp.agent.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class ChatFlowIntegrationTest {

    static final String USER_ID = "3f2b8c1e-9a4d-4e5f-8b6a-1c2d3e4f5a6b";
    static MockWebServer llm = new MockWebServer();
    static MockWebServer gateway = new MockWebServer();

    @BeforeAll
    static void start() throws IOException {
        llm.start();
        gateway.start();
        gateway.setDispatcher(new Dispatcher() {
            @Override public MockResponse dispatch(RecordedRequest r) {
                boolean khoa = "Bearer khoa".equals(r.getHeader("Authorization"));
                if (r.getPath().startsWith("/api/v1/identity/auth/me"))
                    return json("{\"userId\":\"" + USER_ID + "\",\"username\":\"cudan01\",\"fullName\":\"Cư Dân\",\"roles\":[\"RESIDENT\"],\"aiAgentEnabled\":"
                            + !khoa + "}");
                if (r.getPath().startsWith("/api/v1/billing/invoices/toi"))
                    return json("{\"apartmentCode\":\"C3-210\",\"totalDue\":3500000,\"page\":{\"items\":[]}}");
                return new MockResponse().setResponseCode(404);
            }
        });
        // 1) phan loai: trong pham vi; 2) LLM goi tool; 3) LLM tra loi cuoi
        llm.enqueue(json(chat("{\\\"trongPhamVi\\\":true,\\\"loai\\\":null}")));
        llm.enqueue(json("""
                {"id":"1","object":"chat.completion","created":1,"model":"gemini-2.5-flash","choices":[{"index":0,
                 "message":{"role":"assistant","content":null,"tool_calls":[{"id":"call_1","type":"function",
                 "function":{"name":"hoa_don_cua_toi","arguments":"{\\"status\\":\\"UNPAID\\"}"}}]},
                 "finish_reason":"tool_calls"}],"usage":{"prompt_tokens":10,"completion_tokens":5,"total_tokens":15}}"""));
        llm.enqueue(json(chat("Bạn còn phải trả 3.500.000đ.")));
    }

    @AfterAll
    static void stop() throws IOException { llm.shutdown(); gateway.shutdown(); }

    static MockResponse json(String body) { return new MockResponse().setBody(body).addHeader("Content-Type", "application/json"); }

    static String chat(String content) {
        return "{\"id\":\"x\",\"object\":\"chat.completion\",\"created\":1,\"model\":\"m\",\"choices\":[{\"index\":0,"
                + "\"message\":{\"role\":\"assistant\",\"content\":\"" + content + "\"},\"finish_reason\":\"stop\"}],"
                + "\"usage\":{\"prompt_tokens\":10,\"completion_tokens\":5,\"total_tokens\":15}}";
    }

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        r.add("spring.ai.openai.base-url", () -> llm.url("/").toString().replaceAll("/$", ""));
        r.add("spring.ai.openai.chat.completions-path", () -> "/v1/chat/completions");
        r.add("spring.ai.openai.api-key", () -> "test");
        r.add("srp.agent.llm-api-key", () -> "test");
        r.add("srp.agent.gateway-url", () -> gateway.url("/").toString().replaceAll("/$", ""));
        r.add("spring.datasource.url", () -> System.getenv().getOrDefault("TEST_DB_URL", "jdbc:postgresql://localhost:55432/srp_agent_test") + "?currentSchema=agent");
        r.add("spring.data.mongodb.uri", () -> "mongodb://localhost:" + System.getenv().getOrDefault("MONGO_PORT", "57017") + "/srp_agent_test");
        r.add("spring.data.redis.port", () -> System.getenv().getOrDefault("REDIS_PORT", "56379"));
        r.add("spring.data.redis.database", () -> "7");
    }

    @Autowired MockMvc mvc;
    @Autowired StringRedisTemplate redis;

    @BeforeEach
    void xoaDemLuot() {
        var keys = redis.keys("agent:rate:" + USER_ID + ":*");
        if (keys != null && !keys.isEmpty()) redis.delete(keys);
    }

    @Test
    void cuDanHoiNoPhiGoiToolVaTraLoi() throws Exception {
        mvc.perform(post("/chat").contentType(MediaType.APPLICATION_JSON)
                        .header("X-User-Id", USER_ID).header("X-Roles", "RESIDENT")
                        .header("Authorization", "Bearer tok")
                        .content("{\"message\":\"tôi còn nợ bao nhiêu\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reply").value("Bạn còn phải trả 3.500.000đ."))
                .andExpect(jsonPath("$.toolsUsed[0]").value("hoa_don_cua_toi"))
                .andExpect(jsonPath("$.refused").value(false))
                .andExpect(jsonPath("$.messageId").isNotEmpty());

        RecordedRequest phanLoai = llm.takeRequest(1, TimeUnit.SECONDS);
        RecordedRequest goiTool = llm.takeRequest(1, TimeUnit.SECONDS);
        RecordedRequest cuoi = llm.takeRequest(1, TimeUnit.SECONDS);
        assertThat(phanLoai).isNotNull();
        assertThat(cuoi).isNotNull();
        // LLM chi thay tool duoc phep cho RESIDENT.
        String body = goiTool.getBody().readUtf8();
        assertThat(body).contains("hoa_don_cua_toi").doesNotContain("doanh_thu").doesNotContain("tra_cuu_cu_dan");
        assertThat(cuoi.getBody().readUtf8()).contains("C3-210");
    }

    @Test
    void biKhoaTroLyAiThi403VaKhongGoiLlm() throws Exception {
        int truoc = llm.getRequestCount();
        mvc.perform(post("/chat").contentType(MediaType.APPLICATION_JSON)
                        .header("X-User-Id", USER_ID).header("X-Roles", "RESIDENT")
                        .header("Authorization", "Bearer khoa")
                        .content("{\"message\":\"tôi còn nợ bao nhiêu\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("Tài khoản của bạn đã bị khóa trợ lý AI."));
        assertThat(llm.getRequestCount()).isEqualTo(truoc);
    }
}
