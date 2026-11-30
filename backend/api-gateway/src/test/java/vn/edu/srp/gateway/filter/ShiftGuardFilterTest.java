package vn.edu.srp.gateway.filter;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;

import reactor.core.publisher.Mono;
import vn.edu.srp.gateway.client.HoiTrongCa;

class ShiftGuardFilterTest {

    private final AtomicInteger forwarded = new AtomicInteger();
    private final GatewayFilterChain chain = exchange -> {
        forwarded.incrementAndGet();
        return Mono.empty();
    };

    private MockServerWebExchange chay(HoiTrongCa hoi, MockServerHttpRequest req) {
        MockServerWebExchange ex = MockServerWebExchange.from(req);
        new ShiftGuardFilter(hoi).filter(ex, chain).block();
        return ex;
    }

    private static MockServerHttpRequest.BodyBuilder post(String path, String roles) {
        return MockServerHttpRequest.post(path).header("X-User-Id", "u1").header("X-Roles", roles);
    }

    private static final HoiTrongCa NGOAI_CA = id -> Mono.just(new HoiTrongCa.KetQua(false, true));
    private static final HoiTrongCa TRONG_CA = id -> Mono.just(new HoiTrongCa.KetQua(true, true));

    @Test
    @DisplayName("bao ve ngoai ca ghi vao access -> 403, khong chuyen tiep")
    void ngoaiCaGhiAccessBiChan() {
        var ex = chay(NGOAI_CA, post("/api/v1/access/security/incidents", "SECURITY").build());
        assertThat(ex.getResponse().getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(forwarded.get()).isZero();
    }

    @Test
    @DisplayName("bao ve ngoai ca ghi khach, giao hang, upload anh -> 403")
    void ngoaiCaGhiResidenceCuaBaoVeBiChan() {
        for (String p : new String[]{"/api/v1/residence/visitors", "/api/v1/residence/parcels/x/hand-over",
                "/api/v1/residence/files/upload"}) {
            assertThat(chay(NGOAI_CA, post(p, "SECURITY").build()).getResponse().getStatusCode())
                    .as(p).isEqualTo(HttpStatus.FORBIDDEN);
        }
        assertThat(forwarded.get()).isZero();
    }

    @Test
    @DisplayName("khan cap duoc mien")
    void khanCapDuocMien() {
        chay(NGOAI_CA, post("/api/v1/residence/emergencies/x/acknowledge", "SECURITY").build());
        assertThat(forwarded.get()).isEqualTo(1);
    }

    @Test
    @DisplayName("GET luon qua, trong ca thi qua, co tat thi qua")
    void cacTruongHopDuocQua() {
        chay(NGOAI_CA, MockServerHttpRequest.get("/api/v1/access/security/incidents")
                .header("X-User-Id", "u1").header("X-Roles", "SECURITY").build());
        chay(TRONG_CA, post("/api/v1/access/security/incidents", "SECURITY").build());
        chay(id -> Mono.just(new HoiTrongCa.KetQua(false, false)), post("/api/v1/access/security/incidents", "SECURITY").build());
        assertThat(forwarded.get()).isEqualTo(3);
    }

    @Test
    @DisplayName("quan ly, admin, va nguoi kiem nhiem SECURITY+MANAGER khong bi chan")
    void vaiTroKhacKhongBiChan() {
        chay(NGOAI_CA, post("/api/v1/access/security/incidents", "MANAGER").build());
        chay(NGOAI_CA, post("/api/v1/residence/visitors", "SECURITY,MANAGER").build());
        assertThat(forwarded.get()).isEqualTo(2);
    }

    @Test
    @DisplayName("khong hoi duoc access-service -> 503, khong chuyen tiep")
    void loiHoiTra503() {
        var ex = chay(id -> Mono.error(new IllegalStateException("access chet")),
                post("/api/v1/access/security/incidents", "SECURITY").build());
        assertThat(ex.getResponse().getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(forwarded.get()).isZero();
    }

    @Test
    @DisplayName("loi cua chinh request phia sau KHONG bi bien thanh 503")
    void loiPhiaSauGiuNguyen() {
        GatewayFilterChain hong = exchange -> Mono.error(new IllegalArgumentException("phia sau"));
        MockServerWebExchange ex = MockServerWebExchange.from(post("/api/v1/access/security/incidents", "SECURITY").build());
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> new ShiftGuardFilter(TRONG_CA).filter(ex, hong).block())
                .hasMessageContaining("phia sau");
    }

    private static MockServerHttpRequest postRaw(String rawPath) {
        return MockServerHttpRequest.method(org.springframework.http.HttpMethod.POST, java.net.URI.create("http://x" + rawPath))
                .header("X-User-Id", "u1").header("X-Roles", "SECURITY").build();
    }

    @Test
    @DisplayName("duong dan ma hoa / cham / // / dau / ; van bi chan khi ngoai ca")
    void duongDanNgugyTrangBiChan() {
        for (String p : new String[]{"/api/v1/residence/%76isitors", "/api/v1/%61ccess/security/incidents",
                "/api/v1/residence/files/../visitors", "/api/v1//access/security/incidents",
                "/api/v1/residence/files/upload/", "/api/v1/residence/parcels;x=1/abc/hand-over"}) {
            assertThat(chay(NGOAI_CA, postRaw(p)).getResponse().getStatusCode())
                    .as(p).isEqualTo(HttpStatus.FORBIDDEN);
        }
        assertThat(forwarded.get()).isZero();
    }

    @Test
    @DisplayName("khan cap ma hoa van duoc mien")
    void khanCapMaHoaDuocMien() {
        chay(NGOAI_CA, postRaw("/api/v1/residence/%65mergencies/x/acknowledge"));
        assertThat(forwarded.get()).isEqualTo(1);
    }

    @Test
    @DisplayName("chuanHoa")
    void chuanHoa() {
        assertThat(ShiftGuardFilter.chuanHoa("/api/v1/residence/%76isitors")).isEqualTo("/api/v1/residence/visitors");
        assertThat(ShiftGuardFilter.chuanHoa("/a//b/./c/../d/")).isEqualTo("/a/b/d");
        assertThat(ShiftGuardFilter.chuanHoa("/a/b;x=1/c")).isEqualTo("/a/b/c");
        assertThat(ShiftGuardFilter.chuanHoa("/")).isEqualTo("/");
        assertThat(ShiftGuardFilter.chuanHoa("/../..")).isEqualTo("/");
        assertThat(ShiftGuardFilter.chuanHoa("/a/%zz")).isNull();
    }
}
