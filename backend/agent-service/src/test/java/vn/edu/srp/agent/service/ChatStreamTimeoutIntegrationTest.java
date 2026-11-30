package vn.edu.srp.agent.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;

import okhttp3.mockwebserver.MockWebServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Stream het ngan sach luot (1 s) truoc khi LLM tra loi → su kien error roi dong, khong done. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "srp.agent.timeout-seconds=1")
class ChatStreamTimeoutIntegrationTest {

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

    @LocalServerPort int port;
    @Autowired StringRedisTemplate redis;

    @BeforeEach
    void xoaDem() {
        var keys = redis.keys("agent:*" + ChatFailureTestSupport.USER_ID + "*");
        if (keys != null && !keys.isEmpty()) redis.delete(keys);
    }

    @Test
    void hetGioThiErrorNhanh() throws Exception {
        long t = System.currentTimeMillis();
        HttpResponse<String> res = HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/chat/stream"))
                .header("Content-Type", "application/json").header("X-User-Id", ChatFailureTestSupport.USER_ID)
                .header("X-Roles", "RESIDENT").header("Authorization", "Bearer tok")
                .POST(HttpRequest.BodyPublishers.ofString("{\"message\":\"CHAM tôi còn nợ bao nhiêu\"}")).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(System.currentTimeMillis() - t).isLessThan(2_500);
        List<ChatStreamIntegrationTest.Event> ev = ChatStreamIntegrationTest.parse(res.body());
        assertThat(ev).extracting(ChatStreamIntegrationTest.Event::name).containsExactly("start", "error");
        assertThat(ev.get(1).data().path("detail").asText()).isEqualTo(ChatService.BAN);
    }
}
