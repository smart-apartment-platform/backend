package vn.edu.srp.agent.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import vn.edu.srp.agent.config.QuotaProperties;
import vn.edu.srp.agent.entity.ConversationDoc;
import vn.edu.srp.agent.entity.MessageDoc;
import vn.edu.srp.agent.dto.ToolCallLog;
import vn.edu.srp.agent.service.StatsService;

/** Danh gia 👍/👎, thong ke admin, han muc mac dinh theo vai tro (DB thang yml). Mongo rieng, Postgres test chung. */
@SpringBootTest
@AutoConfigureMockMvc
class FeedbackStatsQuotaIntegrationTest {

    static final String ADMIN = "3d4e5f60-7182-493a-acbd-2e3f4a5b6c7d";
    static final String RES = "1b2c3d4e-5f60-4718-8a9b-0c1d2e3f4a5b";
    static final String RES2 = "5f607182-93a4-4b5c-8d6e-4f5a6b7c8d9e";
    static final ObjectMapper OM = new ObjectMapper();
    static MockWebServer gateway = new MockWebServer();

    @BeforeAll
    static void start() throws IOException {
        gateway.start();
        gateway.setDispatcher(new Dispatcher() {
            @Override public MockResponse dispatch(RecordedRequest r) {
                String auth = r.getHeader("Authorization");
                if (!r.getPath().startsWith("/api/v1/identity/auth/me")) return new MockResponse().setResponseCode(404);
                if ("Bearer admin".equals(auth)) return me(ADMIN, "admin01", "ADMIN");
                if ("Bearer res".equals(auth)) return me(RES, "cudan01", "RESIDENT");
                if ("Bearer res2".equals(auth)) return me(RES2, "cudan02", "RESIDENT");
                return new MockResponse().setResponseCode(401);
            }
        });
    }

    static MockResponse me(String id, String username, String role) {
        return new MockResponse().addHeader("Content-Type", "application/json").setBody("{\"userId\":\"" + id + "\",\"username\":\""
                + username + "\",\"fullName\":\"U\",\"roles\":[\"" + role + "\"],\"aiAgentEnabled\":true}");
    }

    @AfterAll
    static void stop() throws IOException { gateway.shutdown(); }

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        r.add("srp.agent.gateway-url", () -> gateway.url("/").toString().replaceAll("/$", ""));
        r.add("spring.ai.openai.api-key", () -> "test");
        r.add("srp.agent.llm-api-key", () -> "test");
        r.add("spring.datasource.url", () -> System.getenv().getOrDefault("TEST_DB_URL", "jdbc:postgresql://localhost:55432/srp_agent_test") + "?currentSchema=agent");
        r.add("spring.data.mongodb.uri", () -> "mongodb://localhost:" + System.getenv().getOrDefault("MONGO_PORT", "57017") + "/srp_agent_test_fb");
        r.add("spring.data.redis.port", () -> System.getenv().getOrDefault("REDIS_PORT", "56379"));
        r.add("spring.data.redis.database", () -> "7");
    }

    @Autowired MockMvc mvc;
    @Autowired MongoTemplate mongo;
    @Autowired JdbcTemplate jdbc;
    @Autowired QuotaProperties quotas;

    String convRes, answerRes, userMsgRes, actionMsgRes, answerRes2;

    @BeforeEach
    void seed() {
        mongo.dropCollection(ConversationDoc.COLLECTION);
        mongo.dropCollection(MessageDoc.COLLECTION);
        jdbc.update("DELETE FROM quota_default");
        Instant now = Instant.now();
        mongo.insert(new ConversationDoc("c1", UUID.fromString(RES), "cudan01", List.of("RESIDENT"), "hd", now, now, 4, 0));
        mongo.insert(new ConversationDoc("c2", UUID.fromString(RES2), "cudan02", List.of("RESIDENT", "SECURITY"), "x", now, now, 2, 1));
        convRes = "c1";
        userMsgRes = mongo.insert(new MessageDoc(null, "c1", now, "USER", "hóa đơn của tôi", null, null, null, null, null, null, null, null)).id();
        answerRes = mongo.insert(new MessageDoc(null, "c1", now.plusMillis(1), "ASSISTANT", "Bạn còn nợ 3 triệu",
                List.of(new ToolCallLog("hoa_don_cua_toi", "{}", "ok", 100, "OK"), new ToolCallLog("hoa_don_cua_toi", "{}", "x", 300, "LOI")),
                null, null, "m", 10, 5, 1000L, null)).id();
        actionMsgRes = mongo.insert(new MessageDoc(null, "c1", now.plusMillis(2), "ASSISTANT", "Đã xác nhận", null, null, null, null, null, null, null,
                MessageDoc.ACTION)).id();
        mongo.insert(new MessageDoc(null, "c2", now, "USER", "viết văn", null, null, "NGOAI_LE", null, null, null, null, null));
        answerRes2 = mongo.insert(new MessageDoc(null, "c2", now.plusMillis(1), "ASSISTANT", "từ chối", null, null, "NGOAI_LE", "m", 4, 2, 500L, null)).id();
    }

    private ResultActions feedback(String tok, String id, String body) throws Exception {
        String uid = switch (tok) { case "res" -> RES; case "res2" -> RES2; default -> ADMIN; };
        return mvc.perform(post("/messages/" + id + "/feedback").contentType(MediaType.APPLICATION_JSON)
                .header("X-User-Id", uid).header("Authorization", "Bearer " + tok).content(body));
    }

    private ResultActions admin(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder b) throws Exception {
        return mvc.perform(b.header("X-User-Id", ADMIN).header("Authorization", "Bearer admin").contentType(MediaType.APPLICATION_JSON));
    }

    @Test
    void chuHoiThoaiDanhGiaDuocVaBoDanhGiaDuoc() throws Exception {
        feedback("res", answerRes, "{\"rating\":\"DOWN\",\"comment\":\"sai số tiền\"}").andExpect(status().isNoContent());
        MessageDoc m = mongo.findById(answerRes, MessageDoc.class);
        assertThat(m.feedback()).isEqualTo("DOWN");
        assertThat(m.feedbackComment()).isEqualTo("sai số tiền");
        assertThat(m.feedbackAt()).isNotNull();
        admin(get("/admin/conversations/c1")).andExpect(status().isOk()).andExpect(jsonPath("$.messages[1].feedback").value("DOWN"))
                .andExpect(jsonPath("$.messages[1].feedbackComment").value("sai số tiền"));
        admin(get("/admin/conversations?feedback=DOWN")).andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.items[0].id").value("c1"));
        feedback("res", answerRes, "{\"rating\":null}").andExpect(status().isNoContent());
        m = mongo.findById(answerRes, MessageDoc.class);
        assertThat(m.feedback()).isNull();
        assertThat(m.feedbackComment()).isNull();
        assertThat(m.feedbackAt()).isNull();
    }

    @Test
    void nguoiKhac404TinNguoiDung400TinHeThong400() throws Exception {
        feedback("res2", answerRes, "{\"rating\":\"UP\"}").andExpect(status().isNotFound());
        feedback("res", "khongco", "{\"rating\":\"UP\"}").andExpect(status().isNotFound());
        feedback("res", userMsgRes, "{\"rating\":\"UP\"}").andExpect(status().isBadRequest());
        feedback("res", actionMsgRes, "{\"rating\":\"UP\"}").andExpect(status().isBadRequest());
        feedback("res", answerRes, "{\"rating\":\"MEH\"}").andExpect(status().isBadRequest());
        feedback("res", answerRes, "{\"rating\":\"UP\",\"comment\":\"" + "a".repeat(501) + "\"}").andExpect(status().isBadRequest());
    }

    @Test
    void thongKeDungHinhVaDienDayNgay() throws Exception {
        feedback("res", answerRes, "{\"rating\":\"DOWN\",\"comment\":\"sai\"}").andExpect(status().isNoContent());
        feedback("res2", answerRes2, "{\"rating\":\"UP\"}").andExpect(status().isNoContent());
        LocalDate today = LocalDate.now(StatsService.VN);
        String out = admin(get("/admin/stats?from=" + today.minusDays(2) + "&to=" + today)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode j = OM.readTree(out);
        assertThat(j.path("from").asText()).isEqualTo(today.minusDays(2).toString());
        assertThat(j.path("turns").asInt()).isEqualTo(2);   // khong tinh ACTION
        assertThat(j.path("users").asInt()).isEqualTo(2);
        assertThat(j.path("conversations").asInt()).isEqualTo(2);
        assertThat(j.path("tokensIn").asInt()).isEqualTo(14);
        assertThat(j.path("tokensOut").asInt()).isEqualTo(7);
        assertThat(j.path("avgLatencyMs").asInt()).isEqualTo(1000);   // luot bi tu choi (500 ms) khong tinh
        assertThat(j.path("refused").path("total").asInt()).isEqualTo(1);
        assertThat(j.path("refused").path("NGOAI_LE").asInt()).isEqualTo(1);
        assertThat(j.path("refused").path("VUOT_QUYEN").asInt()).isZero();
        assertThat(j.path("refused").path("SPAM").asInt()).isZero();
        assertThat(j.path("feedback").path("up").asInt()).isEqualTo(1);
        assertThat(j.path("feedback").path("down").asInt()).isEqualTo(1);
        assertThat(j.path("byRole")).hasSize(2);
        assertThat(j.path("byRole").get(0).path("role").asText()).isEqualTo("SECURITY");   // c2 co SECURITY
        assertThat(j.path("byRole").get(1).path("role").asText()).isEqualTo("RESIDENT");
        assertThat(j.path("byDay")).hasSize(3);
        assertThat(j.path("byDay").get(0).path("turns").asInt()).isZero();
        assertThat(j.path("byDay").get(2).path("date").asText()).isEqualTo(today.toString());
        assertThat(j.path("byDay").get(2).path("turns").asInt()).isEqualTo(2);
        assertThat(j.path("byDay").get(2).path("tokens").asInt()).isEqualTo(21);
        assertThat(j.path("byDay").get(2).path("refused").asInt()).isEqualTo(1);
        JsonNode tool = j.path("tools").get(0);
        assertThat(tool.path("name").asText()).isEqualTo("hoa_don_cua_toi");
        assertThat(tool.path("calls").asInt()).isEqualTo(2);
        assertThat(tool.path("errors").asInt()).isEqualTo(1);
        assertThat(tool.path("avgMs").asInt()).isEqualTo(200);
        JsonNode down = j.path("recentDown").get(0);
        assertThat(j.path("recentDown")).hasSize(1);
        assertThat(down.path("username").asText()).isEqualTo("cudan01");
        assertThat(down.path("question").asText()).isEqualTo("hóa đơn của tôi");
        assertThat(down.path("answer").asText()).isEqualTo("Bạn còn nợ 3 triệu");
        assertThat(down.path("comment").asText()).isEqualTo("sai");
        assertThat(down.path("messageId").asText()).isEqualTo(answerRes);
    }

    @Test
    void thongKeMacDinh7NgayVaGioiHan92() throws Exception {
        admin(get("/admin/stats")).andExpect(status().isOk()).andExpect(jsonPath("$.byDay.length()").value(7));
        admin(get("/admin/stats?from=2026-01-01&to=2026-12-31")).andExpect(status().isBadRequest());
        mvc.perform(get("/admin/stats").header("X-User-Id", RES).header("Authorization", "Bearer res")).andExpect(status().isForbidden());
    }

    @Test
    void hanMucMacDinhDocYmlRoiGhiDbVaCoHieuLucNgay() throws Exception {
        admin(get("/admin/quota-defaults")).andExpect(status().isOk())
                .andExpect(jsonPath("$.RESIDENT.dailyMessages").value(50)).andExpect(jsonPath("$.RESIDENT.source").value("CONFIG"))
                .andExpect(jsonPath("$.RESIDENT.updatedBy").doesNotExist())
                .andExpect(jsonPath("$.STAFF.dailyTokens").value(200000)).andExpect(jsonPath("$.STAFF.source").value("CONFIG"));
        assertThat(quotas.effective(java.util.Set.of("RESIDENT"), null, null).perDay()).isEqualTo(50);

        admin(put("/admin/quota-defaults").content("{\"RESIDENT\":{\"per5Min\":3,\"dailyMessages\":7,\"dailyTokens\":9000}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.RESIDENT.dailyMessages").value(7)).andExpect(jsonPath("$.RESIDENT.source").value("DB"))
                .andExpect(jsonPath("$.RESIDENT.updatedBy").value("admin01")).andExpect(jsonPath("$.RESIDENT.updatedAt").exists())
                .andExpect(jsonPath("$.STAFF.source").value("CONFIG"));
        var q = quotas.effective(java.util.Set.of("RESIDENT"), null, null);
        assertThat(q.perDay()).isEqualTo(7);
        assertThat(q.per5Min()).isEqualTo(3);
        assertThat(q.tokensPerDay()).isEqualTo(9000);
        assertThat(quotas.effective(java.util.Set.of("RESIDENT"), 99, null).perDay()).isEqualTo(99);   // ghi de tai khoan van thang
        assertThat(quotas.effective(java.util.Set.of("SECURITY"), null, null).perDay()).isEqualTo(200);
        admin(get("/admin/quota-defaults")).andExpect(jsonPath("$.RESIDENT.source").value("DB"));
    }

    @Test
    void hanMucMacDinhSaiGiaTriThi400VaKhongAdminThi403() throws Exception {
        for (String body : new String[] {"{\"RESIDENT\":{\"per5Min\":0,\"dailyMessages\":7,\"dailyTokens\":9}}",
                "{\"RESIDENT\":{\"per5Min\":1,\"dailyMessages\":1000000001,\"dailyTokens\":9}}",
                "{\"STAFF\":{\"per5Min\":1.5,\"dailyMessages\":1,\"dailyTokens\":9}}",
                "{\"STAFF\":{\"per5Min\":\"a\",\"dailyMessages\":1,\"dailyTokens\":9}}",
                "{\"STAFF\":{\"per5Min\":1,\"dailyMessages\":1}}"}) {
            admin(put("/admin/quota-defaults").content(body)).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.detail").value("Hạn mức phải là số nguyên dương, không quá 1.000.000.000."));
        }
        admin(put("/admin/quota-defaults").content("{}")).andExpect(status().isBadRequest());
        admin(put("/admin/quota-defaults").content("{\"KHAC\":{\"per5Min\":1,\"dailyMessages\":1,\"dailyTokens\":1}}")).andExpect(status().isBadRequest());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM quota_default", Integer.class)).isZero();
        mvc.perform(put("/admin/quota-defaults").contentType(MediaType.APPLICATION_JSON).header("X-User-Id", RES)
                .header("Authorization", "Bearer res").content("{\"STAFF\":{\"per5Min\":1,\"dailyMessages\":1,\"dailyTokens\":1}}"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/admin/quota-defaults").header("X-User-Id", RES).header("Authorization", "Bearer res")).andExpect(status().isForbidden());
    }
}
