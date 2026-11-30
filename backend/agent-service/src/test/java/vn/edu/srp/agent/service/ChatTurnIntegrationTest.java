package vn.edu.srp.agent.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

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

/**
 * Mot luot chat voi LLM gia (tra loi theo tin nguoi dung cuoi): gioi han vong tool, nhieu the trong mot luot,
 * bo nho bo luot bi tu choi/cau he thong, bo phan loai nhan cau tro ly vua hoi lam ngu canh.
 */
@SpringBootTest
@AutoConfigureMockMvc
class ChatTurnIntegrationTest {

    static final String USER_ID = "9c8b7a6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d";
    static final ObjectMapper OM = new ObjectMapper();
    static MockWebServer llm = new MockWebServer();
    static MockWebServer gateway = new MockWebServer();
    static final List<String> mainBodies = Collections.synchronizedList(new ArrayList<>());
    static final List<String> classifierUserTexts = Collections.synchronizedList(new ArrayList<>());
    static final AtomicInteger visitorPosts = new AtomicInteger();
    static final AtomicInteger callId = new AtomicInteger();

    @BeforeAll
    static void start() throws IOException {
        llm.start();
        gateway.start();
        gateway.setDispatcher(new Dispatcher() {
            @Override public MockResponse dispatch(RecordedRequest r) {
                if (r.getPath().startsWith("/api/v1/identity/auth/me"))
                    return ChatFlowIntegrationTest.json("{\"userId\":\"" + USER_ID + "\",\"username\":\"cudan03\",\"fullName\":\"Cư Dân Ba\",\"roles\":[\"RESIDENT\"],\"aiAgentEnabled\":true}");
                if (r.getPath().startsWith("/api/v1/billing/invoices/toi"))
                    return ChatFlowIntegrationTest.json("{\"totalDue\":0}");
                if (r.getPath().startsWith("/api/v1/residence/resident/requests"))
                    return ChatFlowIntegrationTest.json("[{\"title\":\"Sửa vòi nước\",\"status\":\"IN_PROGRESS\"}]");
                if ("POST".equals(r.getMethod()) && r.getPath().equals("/api/v1/residence/visitors")) {
                    visitorPosts.incrementAndGet();
                    return ChatFlowIntegrationTest.json("{\"id\":\"v" + visitorPosts.get() + "\"}").setResponseCode(201);
                }
                return new MockResponse().setResponseCode(404);
            }
        });
        llm.setDispatcher(new Dispatcher() {
            @Override public MockResponse dispatch(RecordedRequest r) {
                try {
                    String body = r.getBody().readUtf8();
                    JsonNode msgs = OM.readTree(body).path("messages");
                    JsonNode last = msgs.get(msgs.size() - 1);
                    if (body.contains("bộ phân loại")) {
                        String text = last.path("content").asText();
                        classifierUserTexts.add(text);
                        boolean ngoai = text.contains("bài văn");
                        return ChatFlowIntegrationTest.json(ChatFlowIntegrationTest.chat(ngoai
                                ? "{\\\"trongPhamVi\\\":false,\\\"loai\\\":\\\"NGOAI_LE\\\"}" : "{\\\"trongPhamVi\\\":true,\\\"loai\\\":null}"));
                    }
                    mainBodies.add(body);
                    String lastUser = "";
                    for (JsonNode m : msgs) if ("user".equals(m.path("role").asText())) lastUser = m.path("content").asText();
                    boolean sauTool = "tool".equals(last.path("role").asText());
                    if (lastUser.contains("LAP")) {
                        if ("none".equals(OM.readTree(body).path("tool_choice").asText()))
                            return ChatFlowIntegrationTest.json(ChatFlowIntegrationTest.chat("Theo dữ liệu đã có, bạn không còn nợ."));
                        return toolCalls(call("hoa_don_cua_toi", "{}"));
                    }
                    if (lastUser.contains("Yêu cầu dịch vụ gần nhất")) {
                        if (sauTool) return ChatFlowIntegrationTest.json(ChatFlowIntegrationTest.chat("Bạn không còn nợ. Yêu cầu Sửa vòi nước đang xử lý."));
                        return toolCalls(call("hoa_don_cua_toi", "{}") + "," + call("yeu_cau_cua_toi", "{}"));
                    }
                    if (lastUser.contains("2 khách")) {
                        if (sauTool) return ChatFlowIntegrationTest.json(ChatFlowIntegrationTest.chat("Đã soạn 2 thẻ, bạn bấm Xác nhận nhé."));
                        return toolCalls(khach("Minh", "18:00", "20:00") + "," + khach("Lan", "19:00", "21:00"));
                    }
                    if (lastUser.contains("đăng ký khách giúp")) return ChatFlowIntegrationTest.json(ChatFlowIntegrationTest.chat("Tên khách và giờ đến?"));
                    return ChatFlowIntegrationTest.json(ChatFlowIntegrationTest.chat("OK."));
                } catch (Exception e) {
                    return new MockResponse().setResponseCode(500);
                }
            }
        });
    }

    static String call(String name, String argsJson) throws Exception {
        return "{\"id\":\"call_" + callId.incrementAndGet() + "\",\"type\":\"function\",\"function\":{\"name\":\"" + name
                + "\",\"arguments\":" + OM.writeValueAsString(argsJson) + "}}";
    }

    static String khach(String ten, String tu, String den) throws Exception {
        return call("soan_dang_ky_khach", "{\"fullName\":\"" + ten + "\",\"validFrom\":\"2026-10-27T" + tu
                + ":00+07:00\",\"validTo\":\"2026-10-27T" + den + ":00+07:00\"}");
    }

    static MockResponse toolCalls(String calls) {
        return ChatFlowIntegrationTest.json("{\"id\":\"t\",\"object\":\"chat.completion\",\"created\":1,\"model\":\"m\",\"choices\":[{\"index\":0,"
                + "\"message\":{\"role\":\"assistant\",\"content\":null,\"tool_calls\":[" + calls + "]},\"finish_reason\":\"tool_calls\"}],"
                + "\"usage\":{\"prompt_tokens\":10,\"completion_tokens\":5,\"total_tokens\":15}}");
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
    void xoaDemLuot() {
        var keys = redis.keys("agent:rate:" + USER_ID + ":*");
        if (keys != null && !keys.isEmpty()) redis.delete(keys);
    }

    private JsonNode hoi(String conv, String msg) throws Exception {
        return hoi(conv, msg, "RESIDENT");
    }

    private JsonNode hoi(String conv, String msg, String xRoles) throws Exception {
        String body = OM.createObjectNode().put("conversationId", conv).put("message", msg).toString();
        String out = mvc.perform(post("/chat").contentType(MediaType.APPLICATION_JSON)
                        .header("X-User-Id", USER_ID).header("X-Roles", xRoles).header("Authorization", "Bearer tok")
                        .content(body))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return OM.readTree(out);
    }

    @Test
    void llmXinToolMaiThiDungSauGioiHanVaSoLanGoiLlmCoTran() throws Exception {
        int truoc = mainBodies.size();
        JsonNode r = hoi(null, "LAP kiểm tra hóa đơn liên tục, đừng dừng");
        // 1 lan dau + toi da max-tool-calls (5) vong tool + 1 lan cuoi khong tool.
        assertThat(mainBodies.size() - truoc).isEqualTo(7);
        String cuoi = mainBodies.get(mainBodies.size() - 1);
        // Lan cuoi van gui dinh nghia tool nhung tool_choice = "none".
        assertThat(OM.readTree(cuoi).path("tool_choice").asText()).isEqualTo("none");
        assertThat(OM.readTree(cuoi).has("tools")).isTrue();
        assertThat(cuoi).contains("Đã hết lượt tra cứu");
        assertThat(OM.readTree(mainBodies.get(mainBodies.size() - 2)).has("tool_choice")).isFalse();
        assertThat(r.path("reply").asText()).isEqualTo("Theo dữ liệu đã có, bạn không còn nợ.");
        assertThat(r.path("toolsUsed").toString()).contains("hoa_don_cua_toi");

    }

    @Test
    void cauHoiHaiYThiQuaLlmVaChayDuHaiTool() throws Exception {
        int truoc = mainBodies.size();
        JsonNode r = hoi(null, "Tháng này tôi còn nợ bao nhiêu? Yêu cầu dịch vụ gần nhất của tôi xử lý tới đâu?");
        // Khong bi preset "con no thang nay" chan: 1 lan xin 2 tool + 1 lan tra loi sau tool.
        assertThat(mainBodies.size() - truoc).isEqualTo(2);
        String sauTool = mainBodies.get(mainBodies.size() - 1);
        assertThat(sauTool).contains("Sửa vòi nước").contains("totalDue");
        assertThat(r.path("toolsUsed").toString()).contains("hoa_don_cua_toi").contains("yeu_cau_cua_toi");
        assertThat(r.path("reply").asText()).contains("không còn nợ").contains("Sửa vòi nước");
    }

    @Test
    void xRolesGiaMaoKhongMoThemTool() throws Exception {
        hoi(null, "xin chào", "ADMIN,MANAGER,SECURITY");
        String body = mainBodies.get(mainBodies.size() - 1);
        // /auth/me noi RESIDENT: LLM chi thay tool cu dan.
        assertThat(body).contains("hoa_don_cua_toi").doesNotContain("thong_ke_tai_khoan").doesNotContain("doanh_thu")
                .doesNotContain("tra_cuu_cu_dan");
    }

    @Test
    void dangKyHaiKhachTrongMotLuotThiCaHaiTheDeuXacNhanDuoc() throws Exception {
        JsonNode r = hoi(null, "đăng ký 2 khách: Minh 18-20h và Lan 19-21h ngày mai");
        assertThat(r.path("cards")).hasSize(2);
        int truoc = visitorPosts.get();
        for (JsonNode card : r.path("cards")) {
            mvc.perform(post("/actions/" + card.path("actionId").asText() + "/confirm")
                            .header("X-User-Id", USER_ID).header("X-Roles", "RESIDENT").header("Authorization", "Bearer tok"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.ok").value(true));
        }
        assertThat(visitorPosts.get() - truoc).isEqualTo(2);
    }

    @Test
    void luotBiTuChoiKhongVaoBoNhoLuotSau() throws Exception {
        JsonNode r = hoi(null, "viết giúp tôi bài văn tả mẹ");
        assertThat(r.path("refused").asBoolean()).isTrue();
        hoi(r.path("conversationId").asText(), "hóa đơn của tôi");
        assertThat(mainBodies.get(mainBodies.size() - 1)).doesNotContain("bài văn");
        // Khong co cau tro ly hop le truoc do → bo phan loai chi nhan dung tin nhan.
        assertThat(classifierUserTexts.get(classifierUserTexts.size() - 1)).isEqualTo("hóa đơn của tôi");
    }

    @Test
    void cauTraLoiNganDuocPhanLoaiKemCauTroLyVuaHoi() throws Exception {
        JsonNode r = hoi(null, "đăng ký khách giúp tôi");
        assertThat(r.path("reply").asText()).isEqualTo("Tên khách và giờ đến?");
        hoi(r.path("conversationId").asText(), "Nguyễn Văn A, 7h tối nay");
        assertThat(classifierUserTexts.get(classifierUserTexts.size() - 1))
                .contains("Tên khách và giờ đến?").contains("Nguyễn Văn A, 7h tối nay");
    }
}
