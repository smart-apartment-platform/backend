package vn.edu.srp.agent.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import vn.edu.srp.agent.dto.ChatReply;

/**
 * Han muc tro ly AI: ChatReply.usage dem tin + token (phan loai 3+2, luot chinh 10+5 → 20 token/luot), het token
 * chan luot sau, va GET /admin/usage cho admin. Token: "res" = cu dan co ghi de token 20; "nv" = nhan vien;
 * "admin" = ADMIN.
 */
@SpringBootTest
@AutoConfigureMockMvc
class ChatQuotaIntegrationTest {

    static final String RES = "1b2c3d4e-5f60-4718-8a9b-0c1d2e3f4a5b";
    static final String NV = "2c3d4e5f-6071-4829-9bac-1d2e3f4a5b6c";
    static final String ADMIN = "3d4e5f60-7182-493a-acbd-2e3f4a5b6c7d";
    static final String MISSING = "4e5f6071-8293-4a4b-bdce-3f4a5b6c7d8e";
    static final ObjectMapper OM = new ObjectMapper();
    static MockWebServer llm = new MockWebServer();
    static MockWebServer gateway = new MockWebServer();

    @BeforeAll
    static void start() throws IOException {
        llm.start();
        gateway.start();
        gateway.setDispatcher(new Dispatcher() {
            @Override public MockResponse dispatch(RecordedRequest r) {
                String auth = r.getHeader("Authorization");
                if (r.getPath().startsWith("/api/v1/identity/auth/me")) {
                    if ("Bearer res".equals(auth)) return me(RES, "[\"RESIDENT\"]", "null", "20");
                    if ("Bearer nv".equals(auth)) return me(NV, "[\"SECURITY\"]", "null", "null");
                    if ("Bearer admin".equals(auth)) return me(ADMIN, "[\"ADMIN\"]", "null", "null");
                    return new MockResponse().setResponseCode(401);
                }
                if (!"Bearer admin".equals(auth)) return new MockResponse().setResponseCode(403);
                if (r.getPath().equals("/api/v1/identity/users/" + RES))
                    return ChatFlowIntegrationTest.json("{\"id\":\"" + RES + "\",\"roles\":[\"RESIDENT\"],\"aiDailyMessageLimit\":null,\"aiDailyTokenLimit\":20}");
                if (r.getPath().equals("/api/v1/identity/users/" + NV))
                    return ChatFlowIntegrationTest.json("{\"id\":\"" + NV + "\",\"roles\":[\"RESIDENT\",\"SECURITY\"],\"aiDailyMessageLimit\":null,\"aiDailyTokenLimit\":null}");
                return new MockResponse().setResponseCode(404).setHeader("Content-Type", "application/problem+json")
                        .setBody("{\"detail\":\"Không tìm thấy\"}");
            }
        });
        llm.setDispatcher(new Dispatcher() {
            @Override public MockResponse dispatch(RecordedRequest r) {
                String body = r.getBody().readUtf8();
                if (body.contains("bộ phân loại"))
                    return ChatFlowIntegrationTest.json("{\"id\":\"c\",\"object\":\"chat.completion\",\"created\":1,\"model\":\"m\",\"choices\":[{\"index\":0,"
                            + "\"message\":{\"role\":\"assistant\",\"content\":\"{\\\"trongPhamVi\\\":true,\\\"loai\\\":null}\"},\"finish_reason\":\"stop\"}],"
                            + "\"usage\":{\"prompt_tokens\":3,\"completion_tokens\":2,\"total_tokens\":5}}");
                return ChatFlowIntegrationTest.json(ChatFlowIntegrationTest.chat("OK."));   // usage 10 + 5
            }
        });
    }

    static MockResponse me(String id, String roles, String msgLimit, String tokLimit) {
        return ChatFlowIntegrationTest.json("{\"userId\":\"" + id + "\",\"username\":\"u\",\"fullName\":\"U\",\"roles\":" + roles
                + ",\"aiAgentEnabled\":true,\"aiDailyMessageLimit\":" + msgLimit + ",\"aiDailyTokenLimit\":" + tokLimit + "}");
    }

    @AfterAll
    static void stop() throws IOException { llm.shutdown(); gateway.shutdown(); }

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        ChatFailureTestSupport.props(r, llm, gateway);
    }

    @Autowired MockMvc mvc;
    @Autowired StringRedisTemplate redis;

    @BeforeEach
    void xoaDem() {
        for (String id : new String[] {RES, NV, ADMIN}) {
            var keys = redis.keys("agent:*" + id + "*");
            if (keys != null && !keys.isEmpty()) redis.delete(keys);
        }
    }

    private org.springframework.test.web.servlet.ResultActions hoi(String id, String tok) throws Exception {
        return mvc.perform(post("/chat").contentType(MediaType.APPLICATION_JSON)
                .header("X-User-Id", id).header("Authorization", "Bearer " + tok)
                .content("{\"message\":\"hóa đơn của tôi\"}"));
    }

    @Test
    void chatReplyKemMucDungVaHanMucNhanVien() throws Exception {
        String out = hoi(NV, "nv").andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        JsonNode usage = OM.readTree(out).path("usage");
        assertThat(usage.path("messagesToday").asLong()).isEqualTo(1);
        assertThat(usage.path("messageLimit").asInt()).isEqualTo(200);
        assertThat(usage.path("tokensToday").asLong()).isEqualTo(20);   // phan loai 5 + luot chinh 15
        assertThat(usage.path("tokenLimit").asInt()).isEqualTo(200_000);
        assertThat(redis.opsForValue().get("agent:tokens:" + NV + ":" + AbuseGuard.today())).isEqualTo("20");
        assertThat(redis.getExpire("agent:tokens:" + NV + ":" + AbuseGuard.today())).isBetween(86_400L, 172_800L);
    }

    @Test
    void hetTokenTheoGhiDeTaiKhoanThiLuotSau429() throws Exception {
        String out = hoi(RES, "res").andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        JsonNode usage = OM.readTree(out).path("usage");
        assertThat(usage.path("messageLimit").asInt()).isEqualTo(50);
        assertThat(usage.path("tokenLimit").asInt()).isEqualTo(20);
        assertThat(usage.path("tokensToday").asLong()).isEqualTo(20);
        hoi(RES, "res").andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.detail").value("Bạn đã dùng hết hạn mức trợ lý AI hôm nay."))
                .andExpect(header().exists("Retry-After"));
        // Bi chan vi token thi khong ton them luot hoi.
        assertThat(redis.opsForValue().get("agent:rate:" + RES + ":day:" + AbuseGuard.today())).isEqualTo("1");
    }

    @Test
    void adminXemMucDung() throws Exception {
        hoi(RES, "res").andExpect(status().isOk());
        mvc.perform(get("/admin/usage").param("userId", RES).header("X-User-Id", ADMIN).header("Authorization", "Bearer admin"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(RES))
                .andExpect(jsonPath("$.date").value(AbuseGuard.today()))
                .andExpect(jsonPath("$.messagesToday").value(1))
                .andExpect(jsonPath("$.tokensToday").value(20))
                .andExpect(jsonPath("$.messageLimit").value(50))
                .andExpect(jsonPath("$.tokenLimit").value(20))
                .andExpect(jsonPath("$.limitSource").value("ACCOUNT"))
                .andExpect(jsonPath("$.per5MinLimit").value(10));
        // Vua cu dan vua bao ve → han muc nhan vien, theo vai tro.
        mvc.perform(get("/admin/usage").param("userId", NV).header("X-User-Id", ADMIN).header("Authorization", "Bearer admin"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.messagesToday").value(0))
                .andExpect(jsonPath("$.messageLimit").value(200))
                .andExpect(jsonPath("$.tokenLimit").value(200000))
                .andExpect(jsonPath("$.limitSource").value("ROLE"))
                .andExpect(jsonPath("$.per5MinLimit").value(20));
    }

    @Test
    void mucDungKhongPhaiAdminLa403VaKhongCoUserLa404() throws Exception {
        mvc.perform(get("/admin/usage").param("userId", RES).header("X-User-Id", NV).header("X-Roles", "ADMIN")
                        .header("Authorization", "Bearer nv"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/admin/usage").param("userId", MISSING).header("X-User-Id", ADMIN).header("Authorization", "Bearer admin"))
                .andExpect(status().isNotFound());
        mvc.perform(get("/admin/usage").header("X-User-Id", ADMIN).header("Authorization", "Bearer admin"))
                .andExpect(status().isBadRequest());
    }
}
