package vn.edu.srp.agent.chat;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import okhttp3.mockwebserver.SocketPolicy;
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
import vn.edu.srp.agent.conversation.ConversationStore;
import vn.edu.srp.agent.conversation.MessageDoc;

/** POST /chat/stream qua server that: LLM gia tra SSE (stream: true) gom vong tool roi cac doan chu. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ChatStreamIntegrationTest {

    static final String USER_ID = "5c6d7e8f-1a2b-4c3d-9e4f-0a1b2c3d4e5f";
    static final ObjectMapper JSON = new ObjectMapper();
    static MockWebServer llm = new MockWebServer();
    static MockWebServer gateway = new MockWebServer();
    /** Than cac yeu cau toi LLM (dispatcher doc het body nen takeRequest khong con). */
    static final List<String> BODIES = java.util.Collections.synchronizedList(new ArrayList<>());

    record Event(String name, JsonNode data) {}

    static String chunk(String delta, String finish) {
        return "data: {\"id\":\"s\",\"object\":\"chat.completion.chunk\",\"created\":1,\"model\":\"m\",\"choices\":[{\"index\":0,"
                + "\"delta\":" + delta + ",\"finish_reason\":" + (finish == null ? "null" : "\"" + finish + "\"") + "}]}\n\n";
    }

    static final String USAGE = "data: {\"id\":\"s\",\"object\":\"chat.completion.chunk\",\"created\":1,\"model\":\"m\",\"choices\":[],"
            + "\"usage\":{\"prompt_tokens\":10,\"completion_tokens\":5,\"total_tokens\":15}}\n\n";

    static MockResponse sse(String body) {
        return new MockResponse().setBody(body).addHeader("Content-Type", "text/event-stream");
    }

    @BeforeAll
    static void start() throws IOException {
        llm.start();
        gateway.start();
        gateway.setDispatcher(new Dispatcher() {
            @Override public MockResponse dispatch(RecordedRequest r) {
                boolean khoa = "Bearer khoa".equals(r.getHeader("Authorization"));
                if (r.getPath().startsWith("/api/v1/identity/auth/me"))
                    return ChatFlowIntegrationTest.json("{\"userId\":\"" + USER_ID + "\",\"username\":\"cudan03\",\"fullName\":\"Cư Dân Ba\","
                            + "\"roles\":[\"RESIDENT\"],\"aiAgentEnabled\":" + !khoa + "}");
                if (r.getPath().startsWith("/api/v1/billing/invoices/toi"))
                    return ChatFlowIntegrationTest.json("{\"apartmentCode\":\"C3-210\",\"totalDue\":3500000,\"page\":{\"items\":[]}}");
                return new MockResponse().setResponseCode(404);
            }
        });
        llm.setDispatcher(new Dispatcher() {
            @Override public MockResponse dispatch(RecordedRequest r) {
                String body = r.getBody().readUtf8();
                BODIES.add(body);
                if (body.contains("bộ phân loại"))
                    return ChatFlowIntegrationTest.json(ChatFlowIntegrationTest.chat("{\\\"trongPhamVi\\\":true,\\\"loai\\\":null}"));
                if (body.contains("STREAM_DUT"))
                    return sse(chunk("{\"role\":\"assistant\",\"content\":\"Bạn còn \"}", null) + chunk("{\"content\":\"nợ rất nhiều tiền\"}", null))
                            .setSocketPolicy(SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY);
                if (!body.contains("\"role\":\"tool\""))
                    // Vong 1: xin tool, tool_call chia nhieu chunk nhu OpenAI that.
                    return sse(chunk("{\"role\":\"assistant\",\"content\":null,\"tool_calls\":[{\"index\":0,\"id\":\"call_1\",\"type\":\"function\","
                                    + "\"function\":{\"name\":\"hoa_don_cua_toi\",\"arguments\":\"\"}}]}", null)
                            + chunk("{\"tool_calls\":[{\"index\":0,\"function\":{\"arguments\":\"{\\\"status\\\":\"}}]}", null)
                            + chunk("{\"tool_calls\":[{\"index\":0,\"function\":{\"arguments\":\"\\\"UNPAID\\\"}\"}}]}", null)
                            + chunk("{}", "tool_calls") + USAGE + "data: [DONE]\n\n");
                return sse(chunk("{\"role\":\"assistant\",\"content\":\"Bạn còn phải trả \"}", null)
                        + chunk("{\"content\":\"3.500.000đ.\"}", null) + chunk("{}", "stop") + USAGE + "data: [DONE]\n\n");
            }
        });
    }

    @AfterAll
    static void stop() throws IOException { llm.shutdown(); gateway.shutdown(); }

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        r.add("spring.ai.openai.base-url", () -> llm.url("/").toString().replaceAll("/$", ""));
        r.add("spring.ai.openai.chat.completions-path", () -> "/v1/chat/completions");
        r.add("spring.ai.openai.api-key", () -> "test");
        r.add("spring.ai.retry.max-attempts", () -> "1");
        r.add("srp.agent.llm-api-key", () -> "test");
        r.add("srp.agent.gateway-url", () -> gateway.url("/").toString().replaceAll("/$", ""));
        r.add("spring.datasource.url", () -> System.getenv().getOrDefault("TEST_DB_URL", "jdbc:postgresql://localhost:55432/srp_agent_test") + "?currentSchema=agent");
        r.add("spring.data.mongodb.uri", () -> "mongodb://localhost:" + System.getenv().getOrDefault("MONGO_PORT", "57017") + "/srp_agent_test");
        r.add("spring.data.redis.port", () -> System.getenv().getOrDefault("REDIS_PORT", "56379"));
        r.add("spring.data.redis.database", () -> "7");
    }

    @LocalServerPort int port;
    @Autowired StringRedisTemplate redis;
    @Autowired ConversationStore conversations;

    @BeforeEach
    void xoaDem() {
        var keys = redis.keys("agent:*" + USER_ID + "*");
        if (keys != null && !keys.isEmpty()) redis.delete(keys);
    }

    static HttpResponse<String> post(int port, String auth, String message) throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/chat/stream"))
                .header("Content-Type", "application/json").header("Accept", "text/event-stream")
                .header("X-User-Id", USER_ID).header("X-Roles", "RESIDENT").header("Authorization", auth)
                .timeout(Duration.ofSeconds(20))
                .POST(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(Map.of("message", message)))).build();
        return HttpClient.newHttpClient().send(req, HttpResponse.BodyHandlers.ofString());
    }

    static List<Event> parse(String body) throws Exception {
        List<Event> out = new ArrayList<>();
        String name = null;
        for (String line : body.split("\n")) {
            if (line.startsWith("event:")) name = line.substring(6).trim();
            else if (line.startsWith("data:")) out.add(new Event(name, JSON.readTree(line.substring(5))));
        }
        return out;
    }

    @Test
    void streamVongToolRoiChuChayVaDone() throws Exception {
        HttpResponse<String> res = post(port, "Bearer tok", "tôi còn nợ bao nhiêu");
        assertThat(res.statusCode()).isEqualTo(200);
        assertThat(res.headers().firstValue("Content-Type").orElse("")).startsWith("text/event-stream");
        assertThat(res.headers().firstValue("X-Accel-Buffering")).contains("no");
        assertThat(res.headers().firstValue("Cache-Control").orElse("")).contains("no-cache");
        List<Event> ev = parse(res.body());
        assertThat(ev).extracting(Event::name).containsExactly("start", "tool", "delta", "delta", "done");
        String conv = ev.get(0).data().path("conversationId").asText();
        assertThat(conv).isNotBlank();
        assertThat(ev.get(1).data().path("name").asText()).isEqualTo("hoa_don_cua_toi");
        assertThat(ev.get(1).data().path("label").asText()).isNotBlank();
        assertThat(ev.get(2).data().path("text").asText() + ev.get(3).data().path("text").asText()).isEqualTo("Bạn còn phải trả 3.500.000đ.");

        JsonNode done = ev.get(4).data();
        assertThat(done.path("conversationId").asText()).isEqualTo(conv);
        assertThat(done.path("reply").asText()).isEqualTo("Bạn còn phải trả 3.500.000đ.");
        assertThat(done.path("toolsUsed").get(0).asText()).isEqualTo("hoa_don_cua_toi");
        assertThat(done.path("refused").asBoolean()).isFalse();
        // phan loai 15 + 2 vong stream 15 (usage o chunk cuoi)
        assertThat(done.path("usage").path("tokensToday").asLong()).isEqualTo(45);
        @SuppressWarnings("unchecked")
        List<MessageDoc> msgs = (List<MessageDoc>) conversations.detail(conv, java.util.UUID.fromString(USER_ID)).get("messages");
        MessageDoc last = msgs.get(msgs.size() - 1);
        assertThat(done.path("messageId").asText()).isEqualTo(last.id());
        assertThat(last.content()).isEqualTo("Bạn còn phải trả 3.500.000đ.");
        assertThat(last.tokensIn()).isEqualTo(20);
        assertThat(last.tokensOut()).isEqualTo(10);
    }

    @Test
    void yeuCauStreamGuiStreamTrueVaIncludeUsage() throws Exception {
        BODIES.clear();
        post(port, "Bearer tok", "hóa đơn của tôi");
        List<String> stream = List.copyOf(BODIES).stream().filter(b -> b.contains("\"stream\":true")).toList();
        assertThat(stream).hasSize(2).allMatch(b -> b.contains("\"include_usage\":true"));
        assertThat(stream.get(1)).contains("C3-210");
    }

    @Test
    void biKhoaAiThi403JsonKhongMoStream() throws Exception {
        int truoc = llm.getRequestCount();
        HttpResponse<String> res = post(port, "Bearer khoa", "tôi còn nợ bao nhiêu");
        assertThat(res.statusCode()).isEqualTo(403);
        assertThat(res.headers().firstValue("Content-Type").orElse("")).contains("json");
        assertThat(JSON.readTree(res.body()).path("detail").asText()).isEqualTo("Tài khoản của bạn đã bị khóa trợ lý AI.");
        assertThat(llm.getRequestCount()).isEqualTo(truoc);
    }

    @Test
    void llmDutGiuaChungThiSuKienError() throws Exception {
        HttpResponse<String> res = post(port, "Bearer tok", "STREAM_DUT tôi còn nợ bao nhiêu");
        assertThat(res.statusCode()).isEqualTo(200);
        List<Event> ev = parse(res.body());
        assertThat(ev.get(0).name()).isEqualTo("start");
        assertThat(ev).extracting(Event::name).doesNotContain("done");
        Event last = ev.get(ev.size() - 1);
        assertThat(last.name()).isEqualTo("error");
        assertThat(last.data().path("status").asInt()).isEqualTo(503);
        assertThat(last.data().path("detail").asText()).isEqualTo(ChatService.BAN);
    }
}
