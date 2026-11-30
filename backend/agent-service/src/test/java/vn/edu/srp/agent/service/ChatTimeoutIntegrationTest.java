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
import vn.edu.srp.agent.repository.ConversationStore;

/** Ngan sach cua luot (srp.agent.timeout-seconds) het truoc khi LLM tra loi. */
@SpringBootTest(properties = "srp.agent.timeout-seconds=1")
@AutoConfigureMockMvc
class ChatTimeoutIntegrationTest {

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
        var keys = redis.keys("agent:*" + ChatFailureTestSupport.USER_ID + "*");
        if (keys != null && !keys.isEmpty()) redis.delete(keys);
    }

    @Test
    void hetGioThiTraCauBanNhanh() throws Exception {
        long t = System.currentTimeMillis();
        mvc.perform(post("/chat").contentType(MediaType.APPLICATION_JSON)
                        .header("X-User-Id", ChatFailureTestSupport.USER_ID).header("X-Roles", "RESIDENT")
                        .header("Authorization", "Bearer tok")
                        .content("{\"message\":\"CHAM tôi còn nợ bao nhiêu\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reply").value(ChatService.BAN))
                .andExpect(jsonPath("$.refused").value(false));
        assertThat(System.currentTimeMillis() - t).isLessThan(2_500);
    }

    @Autowired vn.edu.srp.agent.repository.ConversationStore conversations;

    @Test
    void hetGioSauKhiDaSoanTheThiNoiRoTheVaGiuLuotTrongBoNho() throws Exception {
        String out = mvc.perform(post("/chat").contentType(MediaType.APPLICATION_JSON)
                        .header("X-User-Id", ChatFailureTestSupport.USER_ID).header("X-Roles", "RESIDENT")
                        .header("Authorization", "Bearer tok")
                        .content("{\"message\":\"THE_CHAM đăng ký khách Minh tối mai\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cards.length()").value(1))
                .andExpect(jsonPath("$.reply").value("Đã soạn thẻ chờ bạn bấm Xác nhận: Đăng ký khách thăm."))
                // Het gio van cong token da thay: phan loai 15 + lan goi soan the 15.
                .andExpect(jsonPath("$.usage.tokensToday").value(30))
                .andReturn().getResponse().getContentAsString();
        String conv = new com.fasterxml.jackson.databind.ObjectMapper().readTree(out).path("conversationId").asText();
        assertThat(conversations.history(conv, 20)).extracting(m -> m.getText())
                .containsExactly("THE_CHAM đăng ký khách Minh tối mai", "Đã soạn thẻ chờ bạn bấm Xác nhận: Đăng ký khách thăm.");
    }
}
