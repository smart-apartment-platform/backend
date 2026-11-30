package vn.edu.srp.agent.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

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
import vn.edu.srp.agent.config.LlmFallback;

/**
 * Model chinh qua tai (503 khi chat, 429 khi phan loai) → luot van tra loi bang model du phong; loi 400 (do
 * prompt) thi khong doi model. Model goi toi duoc doc tu body request ("model":"...").
 */
@SpringBootTest(properties = {"srp.agent.timeout-seconds=10"})
@AutoConfigureMockMvc
class ChatModelFallbackIntegrationTest {

    static MockWebServer llm = new MockWebServer();
    static MockWebServer gateway = new MockWebServer();
    /** "phanloai:m-chinh", "chat:m-phu"... theo thu tu goi. */
    static final List<String> goi = new CopyOnWriteArrayList<>();

    @BeforeAll
    static void start() throws IOException {
        llm.start();
        gateway.start();
        ChatFailureTestSupport.wire(llm, gateway);   // dung dispatcher gateway; thay dispatcher LLM ben duoi
        llm.setDispatcher(new Dispatcher() {
            @Override public MockResponse dispatch(RecordedRequest r) {
                String body = r.getBody().readUtf8();
                String model = body.contains("\"model\":\"m-phu\"") ? "m-phu" : body.contains("\"model\":\"m-chinh\"") ? "m-chinh" : "?";
                boolean phanLoai = body.contains("bộ phân loại");
                goi.add((phanLoai ? "phanloai:" : "chat:") + model);
                if (body.contains("LOI400")) return new MockResponse().setResponseCode(400).setBody("{\"error\":{\"message\":\"bad\"}}");
                if (model.equals("m-chinh")) {
                    return phanLoai ? new MockResponse().setResponseCode(429).setBody("{\"error\":{\"message\":\"RESOURCE_EXHAUSTED\"}}")
                            : new MockResponse().setResponseCode(503).setBody("{\"error\":{\"message\":\"overloaded\"}}");
                }
                return ChatFlowIntegrationTest.json(ChatFlowIntegrationTest.chat(phanLoai
                        ? "{\\\"trongPhamVi\\\":true,\\\"loai\\\":null}" : "Trả lời từ model phụ."));
            }
        });
    }

    @AfterAll
    static void stop() throws IOException { llm.shutdown(); gateway.shutdown(); }

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        ChatFailureTestSupport.props(r, llm, gateway);
        r.add("spring.ai.openai.chat.options.model", () -> "m-chinh");
        r.add("srp.agent.classifier-model", () -> "m-chinh");
        r.add("srp.agent.fallback-models", () -> "m-phu");
    }

    @Autowired MockMvc mvc;
    @Autowired StringRedisTemplate redis;
    @Autowired LlmFallback fallback;

    @BeforeEach
    void reset() {
        var keys = redis.keys("agent:rate:" + ChatFailureTestSupport.USER_ID + ":*");
        if (keys != null && !keys.isEmpty()) redis.delete(keys);
        fallback.thanhCong("m-chinh");
        fallback.thanhCong("m-phu");
        goi.clear();
    }

    private org.springframework.test.web.servlet.ResultActions hoi(String msg) throws Exception {
        return mvc.perform(post("/chat").contentType(MediaType.APPLICATION_JSON)
                .header("X-User-Id", ChatFailureTestSupport.USER_ID).header("X-Roles", "RESIDENT")
                .header("Authorization", "Bearer tok")
                .content("{\"message\":\"" + msg + "\"}"));
    }

    @Test
    void modelChinhQuaTaiThiTraLoiBangModelDuPhong() throws Exception {
        hoi("tôi còn nợ bao nhiêu").andExpect(status().isOk())
                .andExpect(jsonPath("$.reply").value("Trả lời từ model phụ."))
                .andExpect(jsonPath("$.model").value("m-phu"));
        // Phan loai: m-chinh 429 → m-phu. m-chinh dang nghi nen luot chat di thang m-phu (khong cho loi lai).
        assertThat(goi).containsExactly("phanloai:m-chinh", "phanloai:m-phu", "chat:m-phu");
    }

    @Test
    void loi400DoPromptThiKhongDoiModel() throws Exception {
        hoi("LOI400 tôi còn nợ bao nhiêu").andExpect(status().isOk())
                .andExpect(jsonPath("$.reply").value(ChatService.BAN));
        assertThat(goi).containsExactly("phanloai:m-chinh", "chat:m-chinh");
    }
}
