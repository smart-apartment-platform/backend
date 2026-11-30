package vn.edu.srp.gateway.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.net.URI;
import java.time.Instant;
import java.util.Date;
import java.util.List;

import org.bson.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.data.mongodb.core.ReactiveMongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.MediaType;
import org.springframework.test.web.reactive.server.WebTestClient;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import vn.edu.srp.gateway.entity.AuditEntry;
import vn.edu.srp.gateway.service.AuditRules;

/**
 * AuditController doc lap: WebTestClient.bindToController + ReactiveMongoTemplate mock.
 * Phan quyen (chi ADMIN) nam o SecurityConfig va da duoc AuditIntegrationTest.chiAdmin kiem.
 */
class AuditControllerTest {

    private ReactiveMongoTemplate mongo;
    private WebTestClient client;

    @BeforeEach
    void dungController() {
        mongo = mock(ReactiveMongoTemplate.class);
        client = WebTestClient.bindToController(new AuditController(mongo)).build();
    }

    private void mongoTra(long total, AuditEntry... items) {
        when(mongo.count(any(Query.class), eq(AuditEntry.class), eq(AuditEntry.COLLECTION))).thenReturn(Mono.just(total));
        when(mongo.find(any(Query.class), eq(AuditEntry.class), eq(AuditEntry.COLLECTION))).thenReturn(Flux.just(items));
    }

    private Query queryFind() {
        ArgumentCaptor<Query> cap = ArgumentCaptor.forClass(Query.class);
        verify(mongo).find(cap.capture(), eq(AuditEntry.class), eq(AuditEntry.COLLECTION));
        return cap.getValue();
    }

    private Query queryCount() {
        ArgumentCaptor<Query> cap = ArgumentCaptor.forClass(Query.class);
        verify(mongo).count(cap.capture(), eq(AuditEntry.class), eq(AuditEntry.COLLECTION));
        return cap.getValue();
    }

    @SuppressWarnings("unchecked")
    private static List<Document> dieuKienAnd(Query q) {
        return (List<Document>) q.getQueryObject().get("$and");
    }

    // --- thanh cong -------------------------------------------------------------------

    @Test
    @DisplayName("khong tham so -> query rong, mac dinh page 0 size 50, sap xep at giam dan")
    void macDinhKhongLoc() {
        AuditEntry mau = new AuditEntry("id1", Instant.parse("2026-10-26T01:00:00Z"), "u1", "quanly",
                List.of("MANAGER"), List.of(), "POST", "/api/v1/residence/residents", 201, 12, "10.0.0.1", "UA",
                "Tạo cư dân");
        mongoTra(1, mau);

        client.get().uri("/api/v1/audit").exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.total").isEqualTo(1)
                .jsonPath("$.page").isEqualTo(0)
                .jsonPath("$.size").isEqualTo(50)
                .jsonPath("$.items.length()").isEqualTo(1)
                .jsonPath("$.items[0].id").isEqualTo("id1")
                .jsonPath("$.items[0].action").isEqualTo("Tạo cư dân")
                .jsonPath("$.items[0].status").isEqualTo(201);

        Query q = queryFind();
        assertThat(q.getQueryObject()).isEmpty();
        assertThat(q.getSortObject()).isEqualTo(new Document("at", -1));
        assertThat(q.getSkip()).isZero();
        assertThat(q.getLimit()).isEqualTo(50);
    }

    @Test
    @DisplayName("day du bo loc + phan trang -> $and dung tung dieu kien, skip = page*size, count khong bi phan trang")
    void locDayDuVaPhanTrang() {
        mongoTra(73);

        client.get().uri(u -> u.path("/api/v1/audit")
                        .queryParam("from", "2026-10-01T00:00:00Z")
                        .queryParam("to", "2026-10-31T00:00:00Z")
                        .queryParam("userId", "u1")
                        .queryParam("username", "quan")
                        .queryParam("action", "Mở cửa")
                        .queryParam("status", "success")
                        .queryParam("q", "residents")
                        .queryParam("page", 2).queryParam("size", 20).build())
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.total").isEqualTo(73)
                .jsonPath("$.page").isEqualTo(2)
                .jsonPath("$.size").isEqualTo(20)
                .jsonPath("$.items").isEmpty();

        Query q = queryFind();
        assertThat(q.getSkip()).isEqualTo(40);
        assertThat(q.getLimit()).isEqualTo(20);
        assertThat(q.getSortObject()).isEqualTo(new Document("at", -1));

        List<Document> and = dieuKienAnd(q);
        assertThat(and).hasSize(6);
        Document at = (Document) and.get(0).get("at");
        assertThat(at.get("$gte")).isEqualTo(Date.from(Instant.parse("2026-10-01T00:00:00Z")));
        assertThat(at.get("$lte")).isEqualTo(Date.from(Instant.parse("2026-10-31T00:00:00Z")));
        assertThat(and.get(1)).isEqualTo(new Document("userId", "u1"));
        assertThat(and.get(2).toJson()).contains("\"username\"", "$regularExpression", "\\\\Qquan\\\\E");
        assertThat(and.get(3)).isEqualTo(new Document("action", "Mở cửa"));
        assertThat(and.get(4)).isEqualTo(new Document("status", new Document("$lt", 400)));
        String or = and.get(5).toJson();
        assertThat(or).contains("$or", "\"username\"", "\"path\"", "\"action\"", "\"ip\"", "\\\\Qresidents\\\\E");

        // count dung cung dieu kien nhung khong skip/limit/sort
        Query c = queryCount();
        assertThat(c.getQueryObject()).isEqualTo(q.getQueryObject());
        assertThat(c.getSkip()).isZero();
        assertThat(c.getLimit()).isZero();
        assertThat(c.getSortObject()).isEmpty();
    }

    @Test
    @DisplayName("status=error -> status >= 400")
    void statusError() {
        mongoTra(0);
        client.get().uri("/api/v1/audit?status=error").exchange().expectStatus().isOk();
        assertThat(dieuKienAnd(queryFind())).containsExactly(new Document("status", new Document("$gte", 400)));
    }

    @Test
    @DisplayName("chi from (mui gio +07:00) -> chi $gte, doi dung sang UTC")
    void chiFromCoMuiGio() {
        mongoTra(0);
        client.get().uri(URI.create("/api/v1/audit?from=2026-10-01T00:00:00%2B07:00")).exchange()
                .expectStatus().isOk();
        Document at = (Document) dieuKienAnd(queryFind()).get(0).get("at");
        assertThat(at).containsOnlyKeys("$gte");
        assertThat(at.get("$gte")).isEqualTo(Date.from(Instant.parse("2026-09-30T17:00:00Z")));
    }

    @Test
    @DisplayName("'+' bi giai thanh dau cach -> van doc duoc mui gio +07:00")
    void dauCongBiGiaiThanhCach() {
        mongoTra(0);
        client.get().uri(URI.create("/api/v1/audit?to=2026-10-01T00:00:00%2007:00")).exchange()
                .expectStatus().isOk();
        Document at = (Document) dieuKienAnd(queryFind()).get(0).get("at");
        assertThat(at).containsOnlyKeys("$lte");
        assertThat(at.get("$lte")).isEqualTo(Date.from(Instant.parse("2026-09-30T17:00:00Z")));
    }

    @Test
    @DisplayName("ky tu dac biet regex trong username duoc quote, khong thanh wildcard")
    void regexDuocQuote() {
        mongoTra(0);
        client.get().uri(u -> u.path("/api/v1/audit").queryParam("username", " a.b* ").build()).exchange()
                .expectStatus().isOk();
        assertThat(dieuKienAnd(queryFind()).get(0).toJson()).contains("\\\\Qa.b*\\\\E");
    }

    @Test
    @DisplayName("tham so rong/chi khoang trang -> bo qua, khong them dieu kien")
    void thamSoRongBoQua() {
        mongoTra(0);
        client.get().uri(URI.create("/api/v1/audit?userId=&username=%20&action=&status=&q=&from=&to=")).exchange()
                .expectStatus().isOk();
        assertThat(queryFind().getQueryObject()).isEmpty();
    }

    @Test
    @DisplayName("page am -> 0; size 0 -> 1; size qua 200 -> 200 (kep, khong bao loi)")
    void kepPageVaSize() {
        mongoTra(0);
        client.get().uri("/api/v1/audit?page=-3&size=0").exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$.page").isEqualTo(0).jsonPath("$.size").isEqualTo(1);
        Query q = queryFind();
        assertThat(q.getSkip()).isZero();
        assertThat(q.getLimit()).isEqualTo(1);

        dungController();
        mongoTra(0);
        client.get().uri("/api/v1/audit?page=1&size=999").exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$.page").isEqualTo(1).jsonPath("$.size").isEqualTo(200);
        q = queryFind();
        assertThat(q.getSkip()).isEqualTo(200);
        assertThat(q.getLimit()).isEqualTo(200);
    }

    @Test
    @DisplayName("ket qua rong -> items [] total 0")
    void ketQuaRong() {
        mongoTra(0);
        client.get().uri("/api/v1/audit").exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.items").isArray()
                .jsonPath("$.items").isEmpty()
                .jsonPath("$.total").isEqualTo(0);
    }

    @Test
    @DisplayName("/actions -> danh sach nhan tu AuditRules, khong cham Mongo")
    void danhSachNhan() {
        client.get().uri("/api/v1/audit/actions").exchange()
                .expectStatus().isOk()
                .expectBody(new ParameterizedTypeReference<List<String>>() { }).isEqualTo(AuditRules.tatCaNhan());
        verifyNoInteractions(mongo);
    }

    // --- loi ---------------------------------------------------------------------------

    @Test
    @DisplayName("from khong phai ISO-8601 -> 400 ProblemDetail, khong goi Mongo")
    void fromSai() {
        client.get().uri("/api/v1/audit?from=hom-qua").exchange()
                .expectStatus().isBadRequest()
                .expectHeader().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.status").isEqualTo(400)
                .jsonPath("$.detail").isEqualTo("from phai la thoi diem ISO-8601, vd 2026-10-01T00:00:00+07:00");
        verifyNoInteractions(mongo);
    }

    @Test
    @DisplayName("to thieu mui gio -> 400 ProblemDetail neu ten tham so to")
    void toThieuMuiGio() {
        client.get().uri("/api/v1/audit?to=2026-10-01T00:00:00").exchange()
                .expectStatus().isBadRequest()
                .expectBody()
                .jsonPath("$.detail").isEqualTo("to phai la thoi diem ISO-8601, vd 2026-10-01T00:00:00+07:00");
        verifyNoInteractions(mongo);
    }

    @Test
    @DisplayName("status ngoai success/error -> 400 ProblemDetail")
    void statusSai() {
        client.get().uri("/api/v1/audit?status=la").exchange()
                .expectStatus().isBadRequest()
                .expectHeader().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.status").isEqualTo(400)
                .jsonPath("$.detail").isEqualTo("status chi nhan success hoac error");
        verify(mongo, never()).find(any(Query.class), eq(AuditEntry.class), eq(AuditEntry.COLLECTION));
    }

    @Test
    @DisplayName("page khong phai so -> 400 (loi binding cua WebFlux)")
    void pageKhongPhaiSo() {
        client.get().uri("/api/v1/audit?page=abc").exchange()
                .expectStatus().isBadRequest();
        verifyNoInteractions(mongo);
    }
}
