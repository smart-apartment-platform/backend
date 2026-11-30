package vn.edu.srp.identity.service;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import vn.edu.srp.identity.exception.ApiException;

/** Goi HTTP that toi mot server gia dong vai residence-service. */
class MaMoiClientTest {

    HttpServer server;
    final AtomicReference<String> body = new AtomicReference<>();

    private String chay(String traVe) throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/resident/internal/invites/kiem-tra", ex -> {
            body.set(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] b = traVe.getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(200, b.length);
            ex.getResponseBody().write(b);
            ex.close();
        });
        server.start();
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterEach
    void tat() { if (server != null) server.stop(0); }

    @Test
    void ma_sai_thi_400_kem_ly_do_tu_residence() throws Exception {
        MaMoiClient c = new MaMoiClient(chay("{\"hopLe\":false,\"lyDo\":\"ma moi hoac ngay sinh khong dung\"}"), 2000);

        assertThatThrownBy(() -> c.kiemTra("R94E5RQ8FC", LocalDate.of(2004, 11, 30)))
                .isInstanceOf(ApiException.class)
                .hasMessage("ma moi hoac ngay sinh khong dung")
                .extracting(t -> ((ApiException) t).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(body.get()).contains("\"code\":\"R94E5RQ8FC\"").contains("\"ngaySinh\":\"2004-11-30\"");
    }

    @Test
    void ma_dung_thi_khong_nem() throws Exception {
        MaMoiClient c = new MaMoiClient(chay("{\"hopLe\":true,\"lyDo\":null}"), 2000);
        assertThatCode(() -> c.kiemTra("R94E5RQ8FC", LocalDate.of(2019, 10, 6))).doesNotThrowAnyException();
    }

    @Test
    void residence_khong_len_thi_503_khong_cho_dang_ky() {
        MaMoiClient c = new MaMoiClient("http://127.0.0.1:1", 500);
        assertThatThrownBy(() -> c.kiemTra("R94E5RQ8FC", LocalDate.of(2019, 10, 6)))
                .isInstanceOf(ApiException.class)
                .extracting(t -> ((ApiException) t).getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
    }
}
