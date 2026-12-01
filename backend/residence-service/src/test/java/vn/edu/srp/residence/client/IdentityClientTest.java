package vn.edu.srp.residence.client;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import vn.edu.srp.residence.exception.ApiException;

/** Chay voi HTTP server that (khong mock RestClient) de chot dung duong dan, body va cach doi loi. */
class IdentityClientTest {

    HttpServer server;

    IdentityClient chay(int status, String body, AtomicReference<String> nhan) throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/internal/users/resident", ex -> {
            if (nhan != null) nhan.set(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] b = body.getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(status, b.length);
            try (OutputStream o = ex.getResponseBody()) { o.write(b); }
        });
        server.start();
        return new IdentityClient("http://127.0.0.1:" + server.getAddress().getPort(), 2000);
    }

    @AfterEach
    void dung() {
        if (server != null) server.stop(0);
    }

    @Test
    @DisplayName("201 -> tra userId; gui du username/password/fullName/email")
    void thanhCong() throws Exception {
        UUID id = UUID.randomUUID();
        AtomicReference<String> nhan = new AtomicReference<>();
        var c = chay(201, "{\"userId\":\"" + id + "\",\"username\":\"khoa.nguyen\"}", nhan);

        var kq = c.taoTaiKhoanCuDan("khoa.nguyen", "MatKhau123", "Nguyen Minh Khoa", "k@srp.local");

        assertThat(kq.userId()).isEqualTo(id);
        assertThat(nhan.get()).contains("\"username\":\"khoa.nguyen\"").contains("\"fullName\":\"Nguyen Minh Khoa\"")
                .contains("\"email\":\"k@srp.local\"");
    }

    @Test
    @DisplayName("409 cua identity -> 409 kem detail")
    void trung() throws Exception {
        var c = chay(409, "{\"status\":409,\"detail\":\"username da ton tai\"}", null);
        assertThatThrownBy(() -> c.taoTaiKhoanCuDan("a", "b", "c", null))
                .isInstanceOf(ApiException.class).hasMessage("username da ton tai")
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    @DisplayName("400 co errors theo truong -> noi truong nao sai")
    void loiTruong() throws Exception {
        var c = chay(400, "{\"status\":400,\"detail\":\"du lieu gui len khong hop le\",\"errors\":{\"email\":\"must be a well-formed email address\"}}", null);
        assertThatThrownBy(() -> c.taoTaiKhoanCuDan("a", "b", "c", "x."))
                .hasMessageContaining("email")
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    @DisplayName("identity 500 hoac khong goi duoc -> 503")
    void khongGoiDuoc() throws Exception {
        var c = chay(500, "{}", null);
        assertThatThrownBy(() -> c.taoTaiKhoanCuDan("a", "b", "c", null))
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
        var chet = new IdentityClient("http://127.0.0.1:1", 500);
        assertThatThrownBy(() -> chet.taoTaiKhoanCuDan("a", "b", "c", null))
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
    }
}
