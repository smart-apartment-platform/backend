package vn.edu.srp.agent.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;

import okhttp3.mockwebserver.MockWebServer;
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

/**
 * LLM loi 500 (retry 1 lan) va LLM treo qua read-timeout cua HTTP client — ngan sach luot de rong (10 s)
 * nen cau ban phai den tu chinh loi HTTP, chung minh spring.http.client.read-timeout toi duoc Spring AI.
 */
@SpringBootTest(properties = {"srp.agent.timeout-seconds=10", "spring.http.client.read-timeout=1s"})
@AutoConfigureMockMvc
class ChatLlmErrorIntegrationTest {

    static MockWebServer llm = new MockWebServer();
    static MockWebServer gateway = new MockWebServer();

    @BeforeAll
    static void start() throws IOException {
        llm.start();
        gateway.start();
        ChatFailureTestSupport.wire(llm, gateway);
    }

    @AfterAll
    static void stop() throws IOException { llm.shutdown(); gateway.shutdown(); }

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) { ChatFailureTestSupport.props(r, llm, gateway); }

    @Autowired MockMvc mvc;
    @Autowired StringRedisTemplate redis;

    @BeforeEach
    void xoaDemLuot() {
        var keys = redis.keys("agent:rate:" + ChatFailureTestSupport.USER_ID + ":*");
        if (keys != null && !keys.isEmpty()) redis.delete(keys);
    }

    private long hoi(String msg) throws Exception {
        long t = System.currentTimeMillis();
        mvc.perform(post("/chat").contentType(MediaType.APPLICATION_JSON)
                        .header("X-User-Id", ChatFailureTestSupport.USER_ID).header("X-Roles", "RESIDENT")
                        .header("Authorization", "Bearer tok")
                        .content("{\"message\":\"" + msg + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reply").value(ChatService.BAN));
        return System.currentTimeMillis() - t;
    }

    @Test
    void llmLoi500ThiTraCauBan() throws Exception {
        int truoc = llm.getRequestCount();
        assertThat(hoi("LOI500 tôi còn nợ bao nhiêu")).isLessThan(3_000);
        // 1 phan loai + 1 lan goi chinh, khong retry
        assertThat(llm.getRequestCount() - truoc).isEqualTo(2);
    }

    @Test
    void llmTreoQuaReadTimeoutThiTraCauBan() throws Exception {
        assertThat(hoi("CHAM tôi còn nợ bao nhiêu")).isLessThan(2_900);
    }
}
