package vn.edu.srp.agent.dto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.util.List;

import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Goi thang cong 8085 voi X-User-Id/X-Roles gia: moi endpoint dung RequestUser deu hoi /auth/me bang token
 * va tra 401 neu chu token khong phai X-User-Id. Bi khoa AI thi khong xac nhan/huy duoc the.
 */
@SpringBootTest
@AutoConfigureMockMvc
class RequestUserVerificationIntegrationTest {

    static final String USER_ID = "5d6e7f80-1a2b-4c3d-8e9f-a0b1c2d3e4f5";
    static final String NGUOI_KHAC = "11111111-2222-4333-8444-555555555555";
    static MockWebServer gateway = new MockWebServer();

    @BeforeAll
    static void start() throws IOException {
        gateway.start();
        gateway.setDispatcher(new Dispatcher() {
            @Override public MockResponse dispatch(RecordedRequest r) {
                if (r.getPath().startsWith("/api/v1/identity/auth/me")) {
                    String auth = r.getHeader("Authorization");
                    String id = "Bearer khac".equals(auth) ? NGUOI_KHAC : USER_ID;
                    boolean bat = !"Bearer khoa".equals(auth);
                    return new MockResponse().addHeader("Content-Type", "application/json")
                            .setBody("{\"userId\":\"" + id + "\",\"username\":\"u\",\"fullName\":\"U\",\"roles\":[\"RESIDENT\"],\"aiAgentEnabled\":" + bat + "}");
                }
                return new MockResponse().setResponseCode(404);
            }
        });
    }

    @AfterAll
    static void stop() throws IOException { gateway.shutdown(); }

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        r.add("srp.agent.gateway-url", () -> gateway.url("/").toString().replaceAll("/$", ""));
        r.add("spring.datasource.url", () -> System.getenv().getOrDefault("TEST_DB_URL", "jdbc:postgresql://localhost:55432/srp_agent_test") + "?currentSchema=agent");
        r.add("spring.data.mongodb.uri", () -> "mongodb://localhost:" + System.getenv().getOrDefault("MONGO_PORT", "57017") + "/srp_agent_test");
        r.add("spring.data.redis.port", () -> System.getenv().getOrDefault("REDIS_PORT", "56379"));
        r.add("spring.data.redis.database", () -> "7");
    }

    @Autowired MockMvc mvc;

    private static List<MockHttpServletRequestBuilder> moiEndpoint() {
        return List.of(
                post("/chat").contentType(MediaType.APPLICATION_JSON).content("{\"message\":\"hóa đơn\"}"),
                post("/actions/a1/confirm"),
                post("/actions/a1/cancel"),
                get("/conversations"),
                get("/conversations/c1"),
                get("/admin/conversations"),
                get("/admin/conversations/c1"),
                get("/admin/knowledge"),
                post("/admin/knowledge/search").contentType(MediaType.APPLICATION_JSON).content("{\"q\":\"hồ bơi\"}"),
                multipart("/admin/knowledge").file(new MockMultipartFile("file", "a.md", "text/markdown", "# A\nx".getBytes())));
    }

    @Test
    void xUserIdGiaThi401OMoiEndpoint() throws Exception {
        for (var req : moiEndpoint()) {
            int st = mvc.perform(req.header("X-User-Id", USER_ID).header("X-Roles", "ADMIN,MANAGER,SECURITY,RESIDENT")
                    .header("Authorization", "Bearer khac")).andReturn().getResponse().getStatus();
            assertThat(st).as(req.buildRequest(new org.springframework.mock.web.MockServletContext()).getRequestURI()).isEqualTo(401);
        }
    }

    @Test
    void xRolesAdminGiaMaoMaAuthMeLaCuDanThi403OEndpointAdmin() throws Exception {
        for (var req : moiEndpoint()) {
            String uri = req.buildRequest(new org.springframework.mock.web.MockServletContext()).getRequestURI();
            if (!uri.startsWith("/admin")) continue;
            int st = mvc.perform(req.header("X-User-Id", USER_ID).header("X-Roles", "ADMIN,MANAGER,SECURITY")
                    .header("Authorization", "Bearer cudan")).andReturn().getResponse().getStatus();
            assertThat(st).as(uri).isEqualTo(403);
        }
    }

    @Test
    void biKhoaAiThiXacNhanVaHuyLa403() throws Exception {
        for (String p : List.of("/actions/a1/confirm", "/actions/a1/cancel")) {
            mvc.perform(post(p).header("X-User-Id", USER_ID).header("X-Roles", "RESIDENT").header("Authorization", "Bearer khoa"))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void dungChuTokenThiQuaBuocKiem() throws Exception {
        mvc.perform(get("/conversations").header("X-User-Id", USER_ID).header("X-Roles", "RESIDENT")
                .header("Authorization", "Bearer dung")).andExpect(status().isOk());
        mvc.perform(post("/actions/khong-co/confirm").header("X-User-Id", USER_ID).header("X-Roles", "RESIDENT")
                .header("Authorization", "Bearer dung")).andExpect(status().isGone());
    }
}
