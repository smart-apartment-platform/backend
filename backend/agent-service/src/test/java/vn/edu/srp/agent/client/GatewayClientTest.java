package vn.edu.srp.agent.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import java.util.Set;
import java.util.UUID;

import com.fasterxml.jackson.databind.ObjectMapper;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;
import vn.edu.srp.agent.config.AgentProperties;
import vn.edu.srp.agent.dto.RequestUser;
import vn.edu.srp.agent.exception.GatewayCallException;

class GatewayClientTest {

    MockWebServer server;
    GatewayClient client;
    RequestUser u = new RequestUser(UUID.randomUUID(), Set.of("RESIDENT"), Set.of(), "Bearer tok-123");

    @BeforeEach
    void setUp() throws Exception {
        server = new MockWebServer();
        server.start();
        var props = new AgentProperties(server.url("/").toString().replaceAll("/$", ""),
                1000, 5, 30, 20, 10, 5, 0.55, "m", "");
        client = new GatewayClient(RestClient.builder(), props, new ObjectMapper());
    }

    @AfterEach
    void tearDown() throws Exception { server.shutdown(); }

    @Test
    void getGuiTokenNguoiDungVaTraJson() throws Exception {
        server.enqueue(new MockResponse().setBody("{\"totalDue\":3500000}").addHeader("Content-Type", "application/json"));
        var json = client.get(u, "/api/v1/billing/invoices/toi?status=UNPAID");
        assertThat(json.path("totalDue").asLong()).isEqualTo(3_500_000L);
        var req = server.takeRequest();
        assertThat(req.getHeader("Authorization")).isEqualTo("Bearer tok-123");
        assertThat(req.getPath()).isEqualTo("/api/v1/billing/invoices/toi?status=UNPAID");
    }

    /** HttpURLConnection khong gui duoc PATCH — moi the huy khach/sua hoa don/phan cong tung loi khi xac nhan. */
    @Test
    void patchCoBodyVaIdempotencyKey() throws Exception {
        server.enqueue(new MockResponse().setBody("{}").addHeader("Content-Type", "application/json"));
        client.send(u, org.springframework.http.HttpMethod.PATCH, "/api/v1/billing/invoices/1",
                java.util.Map.of("status", "CANCELLED"), "the-1");
        var req = server.takeRequest();
        assertThat(req.getMethod()).isEqualTo("PATCH");
        assertThat(req.getHeader("Idempotency-Key")).isEqualTo("the-1");
        assertThat(req.getBody().readUtf8()).contains("CANCELLED");
    }

    @Test
    void loi403ThanhGatewayCallExceptionCoDetail() {
        server.enqueue(new MockResponse().setResponseCode(403)
                .setBody("{\"status\":403,\"detail\":\"khong du quyen truy cap tai nguyen nay\"}")
                .addHeader("Content-Type", "application/problem+json"));
        assertThatThrownBy(() -> client.get(u, "/api/v1/billing/invoices/summary"))
                .isInstanceOf(GatewayCallException.class)
                .satisfies(e -> {
                    var g = (GatewayCallException) e;
                    assertThat(g.status()).isEqualTo(403);
                    assertThat(g.detail()).contains("khong du quyen");
                });
    }

    @Test
    void bodyKhongPhaiProblemDetailThiKhongChuyenTiep() {
        server.enqueue(new MockResponse().setResponseCode(502).setBody("<html>Bad Gateway nginx/1.29</html>"));
        assertThatThrownBy(() -> client.get(u, "/api/v1/x")).isInstanceOfSatisfying(GatewayCallException.class, e -> {
            assertThat(e.status()).isEqualTo(502);
            assertThat(e.detail()).isNull();
        });
        server.enqueue(new MockResponse().setResponseCode(400).setBody("{\"timestamp\":1,\"error\":\"Bad Request\",\"path\":\"/x\"}")
                .addHeader("Content-Type", "application/json"));
        assertThatThrownBy(() -> client.get(u, "/api/v1/x")).isInstanceOfSatisfying(GatewayCallException.class,
                e -> assertThat(e.detail()).isNull());
    }

    @Test
    void loiKetNoiKhongLoTenLop() throws Exception {
        server.shutdown();
        assertThatThrownBy(() -> client.get(u, "/api/v1/x")).isInstanceOfSatisfying(GatewayCallException.class, e -> {
            assertThat(e.status()).isEqualTo(503);
            assertThat(e.detail()).isEqualTo("Không gọi được hệ thống.");
        });
    }

    @Test
    void uriMaHoaMotLanVaRestClientKhongMaHoaLai() throws Exception {
        server.enqueue(new MockResponse().setBody("[]").addHeader("Content-Type", "application/json"));
        URI uri = GatewayClient.uri("/api/v1/audit", "from", "2026-10-20T00:00:00+07:00", "query", "a&b", "username", "nguyễn", "skip", null);
        client.get(u, uri);
        assertThat(server.takeRequest().getPath())
                .isEqualTo("/api/v1/audit?from=2026-10-20T00%3A00%3A00%2B07%3A00&query=a%26b&username=nguy%E1%BB%85n");
    }
}
