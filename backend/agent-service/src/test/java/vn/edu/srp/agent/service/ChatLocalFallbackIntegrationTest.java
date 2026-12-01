package vn.edu.srp.agent.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import vn.edu.srp.agent.entity.ConversationDoc;
import vn.edu.srp.agent.entity.MessageDoc;

/** Chat noi bo van tra loi duoc noi quy khi chua cap khoa LLM; khong goi nha cung cap AI. */
@SpringBootTest
@AutoConfigureMockMvc
class ChatLocalFallbackIntegrationTest {

    static final String USER_ID = "9f5e5c4a-4b8e-4e50-9f4f-5f4f9f8f1a11";
    static MockWebServer gateway = new MockWebServer();

    @BeforeAll
    static void start() throws IOException {
        gateway.start();
    }

    @AfterAll
    static void stop() throws IOException { gateway.shutdown(); }

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        // Bean Spring AI can khoi tao voi key gia; srp.agent.llm-api-key van rong de
        // ChatService khong bao gio goi nha cung cap trong test fallback.
        r.add("spring.ai.openai.api-key", () -> "test-only-not-called");
        r.add("srp.agent.llm-api-key", () -> "");
        r.add("srp.agent.gateway-url", () -> gateway.url("/").toString().replaceAll("/$", ""));
        r.add("spring.datasource.url", () -> System.getenv().getOrDefault("TEST_DB_URL", "jdbc:postgresql://localhost:55432/srp_agent_test") + "?currentSchema=agent");
        r.add("spring.data.mongodb.uri", () -> "mongodb://localhost:" + System.getenv().getOrDefault("MONGO_PORT", "57017") + "/srp_agent_test");
        r.add("spring.data.redis.port", () -> System.getenv().getOrDefault("REDIS_PORT", "56379"));
        r.add("spring.data.redis.database", () -> "7");
    }

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired MongoTemplate mongo;
    @Autowired StringRedisTemplate redis;

    @BeforeEach
    void seedLocalKnowledge() {
        mongo.remove(Query.query(Criteria.where("userId").is(UUID.fromString(USER_ID))), ConversationDoc.class);
        mongo.remove(Query.query(Criteria.where("conversationId").exists(true)), MessageDoc.class);
        var keys = redis.keys("agent:rate:" + USER_ID + ":*");
        if (keys != null && !keys.isEmpty()) redis.delete(keys);
        try {
            while (gateway.takeRequest(1, TimeUnit.MILLISECONDS) != null) { /* drain previous test requests */ }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Could not reset mock gateway", e);
        }
        jdbc.update("DELETE FROM knowledge_chunk");
        jdbc.update("DELETE FROM knowledge_version");
        UUID version = UUID.randomUUID();
        jdbc.update("INSERT INTO knowledge_version (id, file_name, uploaded_by, chunk_count, embedding_mode, active) VALUES (?, ?, ?, ?, ?, TRUE)",
                version, "noi-quy-local.md", "admin", 1, "LOCAL");
        jdbc.update("INSERT INTO knowledge_chunk (id, version_id, heading_path, content, embedding) VALUES (?, ?, ?, ?, ?::public.vector)",
                UUID.randomUUID(), version, "Tiện ích › Hồ bơi",
                "Nội quy hồ bơi: Hồ bơi mở cửa từ 6:00 đến 21:00 mỗi ngày và cư dân cần tuân thủ quy định an toàn.", vectorLiteral());
    }

    @Test
    void traLoiNoiQuyKhongCanLlmVaLuuDuocDeDanhGia() throws Exception {
        enqueueMe("RESIDENT");
        var result = mvc.perform(post("/chat").contentType(MediaType.APPLICATION_JSON)
                        .header("X-User-Id", USER_ID).header("X-Roles", "RESIDENT")
                        .header("Authorization", "Bearer local")
                        .content("{\"message\":\"Nội quy hồ bơi quy định gì?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reply").value(org.hamcrest.Matchers.containsString("6:00 đến 21:00")))
                .andExpect(jsonPath("$.citations[0].headingPath").value("Tiện ích › Hồ bơi"))
                .andExpect(jsonPath("$.messageId").isNotEmpty())
                .andExpect(jsonPath("$.toolsUsed").isEmpty())
                .andReturn();

        assertThat(result.getResponse().getContentAsString()).doesNotContain("chưa được cấu hình");
        assertThat(mongo.find(Query.query(Criteria.where("model").is("LOCAL_KNOWLEDGE")), MessageDoc.class))
                .anyMatch(m -> "ASSISTANT".equals(m.role()) && m.kind() == null);
    }

    @Test
    void cauHoiDoanhThuLaySoLieuBillingChoQuanLyKhiKhongCoLlm() throws Exception {
        enqueueMe("MANAGER");
        gateway.enqueue(new MockResponse().setResponseCode(200).setHeader("Content-Type", "application/json")
                .setBody("{\"totalInvoices\":4,\"paidInvoices\":1,\"unpaidInvoices\":2,\"processingInvoices\":0,"
                        + "\"overdueInvoices\":1,\"cancelledInvoices\":0,\"billedAmount\":1000000,"
                        + "\"collectedAmount\":300000,\"outstandingAmount\":700000}"));
        String period = YearMonth.now(ZoneId.of("Asia/Ho_Chi_Minh")).toString();

        var result = mvc.perform(post("/chat").contentType(MediaType.APPLICATION_JSON)
                        .header("X-User-Id", USER_ID).header("X-Roles", "MANAGER")
                        .header("Authorization", "Bearer local")
                        .content("{\"message\":\"doanh thu kỳ này\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reply").value(org.hamcrest.Matchers.containsString("Doanh thu kỳ " + period)))
                .andExpect(jsonPath("$.reply").value(org.hamcrest.Matchers.containsString("1.000.000 đ")))
                .andExpect(jsonPath("$.reply").value(org.hamcrest.Matchers.containsString("300.000 đ")))
                .andExpect(jsonPath("$.toolsUsed[0]").value("doanh_thu"))
                .andReturn();

        assertThat(result.getResponse().getContentAsString()).doesNotContain("Thú cưng", "nội quy");
        var authRequest = gateway.takeRequest(1, TimeUnit.SECONDS);
        var billingRequest = gateway.takeRequest(1, TimeUnit.SECONDS);
        assertThat(authRequest.getPath()).isEqualTo("/api/v1/identity/auth/me");
        assertThat(billingRequest.getPath()).isEqualTo("/api/v1/billing/invoices/summary?period=" + period);
        assertThat(billingRequest.getHeader("Authorization")).isEqualTo("Bearer local");
        assertThat(mongo.find(Query.query(Criteria.where("model").is("LOCAL_TOOL")), MessageDoc.class))
                .anySatisfy(m -> {
                    assertThat(m.role()).isEqualTo("ASSISTANT");
                    assertThat(m.toolCalls()).extracting("name").contains("doanh_thu");
                });
    }

    @Test
    void cuDanHoiDoanhThuBiChanVaKhongGoiBilling() throws Exception {
        enqueueMe("RESIDENT");

        mvc.perform(post("/chat").contentType(MediaType.APPLICATION_JSON)
                        .header("X-User-Id", USER_ID).header("X-Roles", "RESIDENT")
                        .header("Authorization", "Bearer local")
                        .content("{\"message\":\"doanh thu kỳ này\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reply").value("Bạn không có quyền xem báo cáo doanh thu."))
                .andExpect(jsonPath("$.toolsUsed").isEmpty())
                .andExpect(jsonPath("$.refused").value(true));

        assertThat(gateway.takeRequest(1, TimeUnit.SECONDS).getPath()).isEqualTo("/api/v1/identity/auth/me");
        assertThat(gateway.takeRequest(50, TimeUnit.MILLISECONDS)).isNull();
    }

    @Test
    void cauGoiYCuDanTraLoiTheoDuLieuVaKhongTuYDangKyKhach() throws Exception {
        String debt = ask("RESIDENT", "Tháng này tôi còn nợ bao nhiêu?",
                "{\"apartmentCode\":\"A1-101\",\"page\":{\"items\":[{\"totalAmount\":250000,\"payments\":[{\"amount\":50000,\"status\":\"SUCCEEDED\"}]}]}} ");
        assertThat(debt).contains("200.000 đ").doesNotContain("chưa được cấu hình");
        assertGatewayPaths("/api/v1/identity/auth/me", "/api/v1/billing/invoices/toi?");

        String guests = ask("RESIDENT", "Tôi đã đăng ký những khách nào?",
                "{\"items\":[{\"fullName\":\"Nguyễn An\",\"validFrom\":\"2026-11-29T19:00:00Z\",\"status\":\"APPROVED\"}]}");
        assertThat(guests).contains("Nguyễn An", "APPROVED");
        assertGatewayPaths("/api/v1/identity/auth/me", "/api/v1/residence/visitors/toi?size=20");

        String pool = ask("RESIDENT", "Hồ bơi mấy giờ mở cửa?",
                "[{\"name\":\"Hồ bơi\",\"openTime\":\"06:00:00\",\"closeTime\":\"21:00:00\",\"active\":true,\"bookingRequired\":false}]");
        assertThat(pool).contains("06:00:00", "21:00:00");
        assertGatewayPaths("/api/v1/identity/auth/me", "/api/v1/residence/resident/facilities");
    }

    @Test
    void cauGoiYBaoVeTraDungLuotVaoCanhBaoVaBienSo() throws Exception {
        String today = ask("SECURITY", "Hôm nay có bao nhiêu lượt vào?",
                "{\"entriesToday\":12,\"exitsToday\":9,\"visitorsInside\":3}");
        assertThat(today).contains("12 lượt vào", "9 lượt ra", "3 lượt/người");
        assertGatewayPaths("/api/v1/identity/auth/me", "/api/v1/access/security/today");

        String alerts = ask("SECURITY", "Có cảnh báo nào chưa xử lý?",
                "{\"soLuong\":1}", "[{\"loai\":\"BIEN_SO_LA\",\"moTa\":\"Biển số chưa đăng ký\"}]", "[]");
        assertThat(alerts).contains("1 cảnh báo mới", "Biển số chưa đăng ký");
        assertGatewayPaths("/api/v1/identity/auth/me", "/api/v1/access/security/alerts/dem-moi",
                "/api/v1/access/security/alerts?trangThai=MOI&size=3",
                "/api/v1/access/security/incidents");

        String plate = ask("SECURITY", "Tra cứu biển số 51A-12345",
                "[{\"occurredAt\":\"2026-11-29T02:00:00Z\",\"direction\":\"IN\",\"decision\":\"ALLOWED\",\"gate\":\"Cổng A\"}]");
        assertThat(plate).contains("51A-12345", "vào", "ALLOWED", "Cổng A");
        assertGatewayPaths("/api/v1/identity/auth/me", "/api/v1/access/security/access-events?");
    }

    @Test
    void cauGoiYQuanLyTraDungCanNoYeuCauQuaHanVaHopDong() throws Exception {
        String unpaid = ask("MANAGER", "Căn nào còn nợ phí?",
                "{\"items\":[{\"apartmentCode\":\"B2-202\",\"totalAmount\":1200000,\"payments\":[]}]}");
        assertThat(unpaid).contains("B2-202", "1.200.000 đ");
        assertGatewayPaths("/api/v1/identity/auth/me", "/api/v1/billing/invoices?status=UNPAID,OVERDUE&size=200");

        String requests = ask("MANAGER", "Có yêu cầu nào quá hạn?",
                "[{\"title\":\"Sửa thang máy\",\"apartmentCode\":\"B2-202\",\"dueAt\":\"2026-11-28T10:00:00Z\",\"overdue\":true}]");
        assertThat(requests).contains("Sửa thang máy", "B2-202", "2026-11-28");
        assertGatewayPaths("/api/v1/identity/auth/me", "/api/v1/residence/resident/admin/requests");

        String leases = ask("MANAGER", "Hợp đồng nào sắp hết hạn?",
                "[{\"apartmentCode\":\"C3-303\",\"tenantName\":\"Lê Bình\",\"endDate\":\"2026-12-10\",\"expiringSoon\":true}]");
        assertThat(leases).contains("C3-303", "Lê Bình", "2026-12-10");
        assertGatewayPaths("/api/v1/identity/auth/me", "/api/v1/residence/leases?expiringWithinDays=30");
    }

    @Test
    void cauGoiYAdminTraDungTaiKhoanBiKhoaVaAuditXoaCuDan() throws Exception {
        String revenue = ask("ADMIN", "Doanh thu kỳ này thế nào?",
                "{\"totalInvoices\":3,\"paidInvoices\":1,\"unpaidInvoices\":1,\"processingInvoices\":0,"
                        + "\"overdueInvoices\":1,\"cancelledInvoices\":0,\"billedAmount\":900000,"
                        + "\"collectedAmount\":300000,\"outstandingAmount\":600000}");
        assertThat(revenue).contains("Doanh thu kỳ ", "900.000 đ", "300.000 đ", "600.000 đ")
                .doesNotContain("nội quy");
        assertGatewayPaths("/api/v1/identity/auth/me", "/api/v1/billing/invoices/summary?period=");

        // Dung hinh dang that cua /identity/users: tai khoan bi khoa la enabled=false (khong co lockedUntil).
        String locked = ask("ADMIN", "Tài khoản nào đang bị khóa?",
                "{\"items\":[{\"username\":\"nhanvien01\",\"fullName\":\"Trần Bình\",\"roles\":[\"SECURITY\"],\"enabled\":false},"
                        + "{\"username\":\"nhanvien02\",\"fullName\":\"Lê Hoa\",\"roles\":[\"MANAGER\"],\"enabled\":true}]}");
        assertThat(locked).contains("nhanvien01", "Trần Bình", "đang bị khóa").doesNotContain("nhanvien02");
        assertGatewayPaths("/api/v1/identity/auth/me", "/api/v1/identity/users?size=200");

        String audit = ask("ADMIN", "Hôm qua ai xóa cư dân?",
                "{\"items\":[{\"username\":\"admin01\",\"action\":\"Xóa cư dân\",\"at\":\"2026-11-28T03:00:00Z\"}],\"total\":1}");
        assertThat(audit).contains("1 bản ghi xóa cư dân", "admin01", "Xóa cư dân");
        assertGatewayPaths("/api/v1/identity/auth/me", "/api/v1/audit?");
    }

    @Test
    void cauGoiYNgoaiQuyenBiTuChoiVaCauDangKyThieuThongTinChiHoiLai() throws Exception {
        String denied = ask("RESIDENT", "Hôm nay có bao nhiêu lượt vào?");
        assertThat(denied).contains("không có quyền");
        assertGatewayPaths("/api/v1/identity/auth/me");
        assertThat(gateway.takeRequest(50, TimeUnit.MILLISECONDS)).isNull();

        String clarification = ask("RESIDENT", "Đăng ký khách cho tôi tối nay 7h");
        assertThat(clarification).contains("chưa tạo đăng ký khách", "họ tên khách", "trước khi xác nhận");
        assertGatewayPaths("/api/v1/identity/auth/me");
        assertThat(gateway.takeRequest(50, TimeUnit.MILLISECONDS)).isNull();
    }

    private String ask(String role, String question, String... dataResponses) throws Exception {
        enqueueMe(role);
        for (String response : dataResponses) {
            gateway.enqueue(new MockResponse().setResponseCode(200).setHeader("Content-Type", "application/json")
                    .setBody(response));
        }
        return mvc.perform(post("/chat").contentType(MediaType.APPLICATION_JSON)
                        .header("X-User-Id", USER_ID).header("X-Roles", role)
                        .header("Authorization", "Bearer local")
                        .content("{\"message\":\"" + question + "\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private static void assertGatewayPaths(String... expectedPaths) throws Exception {
        for (String expected : expectedPaths) {
            var request = gateway.takeRequest(1, TimeUnit.SECONDS);
            assertThat(request).as("Gateway request %s", expected).isNotNull();
            assertThat(request.getPath()).contains(expected);
            assertThat(request.getHeader("Authorization")).isEqualTo("Bearer local");
        }
    }

    private static void enqueueMe(String role) {
        gateway.enqueue(new MockResponse().setResponseCode(200).setHeader("Content-Type", "application/json")
                .setBody("{\"userId\":\"" + USER_ID + "\",\"username\":\"local-user\",\"fullName\":\"Local User\","
                        + "\"roles\":[\"" + role + "\"],\"aiAgentEnabled\":true}"));
    }

    private static String vectorLiteral() {
        StringBuilder out = new StringBuilder("[");
        for (int i = 0; i < 768; i++) {
            if (i > 0) out.append(',');
            out.append('0');
        }
        return out.append(']').toString();
    }
}
