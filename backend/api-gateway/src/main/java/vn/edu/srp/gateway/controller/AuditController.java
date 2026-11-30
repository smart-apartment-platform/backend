package vn.edu.srp.gateway.controller;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.regex.Pattern;

import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.ReactiveMongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import reactor.core.publisher.Mono;
import vn.edu.srp.gateway.entity.AuditEntry;
import vn.edu.srp.gateway.service.AuditRules;
import vn.edu.srp.gateway.config.SecurityConfig;

/**
 * Tra cuu nhat ky thao tac (#6 goi P1). Chi ADMIN — luat dat o SecurityConfig.
 * Phuc vu ngay trong gateway, khong qua route nao.
 */
@RestController
@RequestMapping("/api/v1/audit")
public class AuditController {

    private static final int SIZE_MAX = 200;

    private final ReactiveMongoTemplate mongo;

    AuditController(ReactiveMongoTemplate mongo) {
        this.mongo = mongo;
    }

    record Trang(List<AuditEntry> items, long total, int page, int size) { }

    @GetMapping
    Mono<Trang> traCuu(@RequestParam(required = false) String from,
                       @RequestParam(required = false) String to,
                       @RequestParam(required = false) String userId,
                       @RequestParam(required = false) String username,
                       @RequestParam(required = false) String action,
                       @RequestParam(required = false) String status,
                       @RequestParam(required = false) String q,
                       @RequestParam(defaultValue = "0") int page,
                       @RequestParam(defaultValue = "50") int size) {
        int p = Math.max(page, 0);
        int s = Math.min(Math.max(size, 1), SIZE_MAX);

        List<Criteria> dk = new ArrayList<>();
        Instant tu = thoiDiem("from", from);
        Instant den = thoiDiem("to", to);
        if (tu != null || den != null) {
            Criteria at = Criteria.where("at");
            if (tu != null) at = at.gte(Date.from(tu));
            if (den != null) at = at.lte(Date.from(den));
            dk.add(at);
        }
        if (coGiaTri(userId)) dk.add(Criteria.where("userId").is(userId));
        if (coGiaTri(username)) dk.add(Criteria.where("username").regex(chua(username)));
        if (coGiaTri(action)) dk.add(Criteria.where("action").is(action));
        if (coGiaTri(status)) {
            switch (status) {
                case "success" -> dk.add(Criteria.where("status").lt(400));
                case "error" -> dk.add(Criteria.where("status").gte(400));
                default -> throw new IllegalArgumentException("status chi nhan success hoac error");
            }
        }
        if (coGiaTri(q)) {
            Pattern re = chua(q);
            dk.add(new Criteria().orOperator(
                    Criteria.where("username").regex(re),
                    Criteria.where("path").regex(re),
                    Criteria.where("action").regex(re),
                    Criteria.where("ip").regex(re)));
        }
        Query query = dk.isEmpty() ? new Query() : new Query(new Criteria().andOperator(dk));

        Mono<Long> total = mongo.count(Query.of(query), AuditEntry.class, AuditEntry.COLLECTION);
        Mono<List<AuditEntry>> items = mongo.find(query.with(Sort.by(Sort.Direction.DESC, "at"))
                        .skip((long) p * s).limit(s), AuditEntry.class, AuditEntry.COLLECTION)
                .collectList();
        return Mono.zip(items, total).map(t -> new Trang(t.getT1(), t.getT2(), p, s));
    }

    @GetMapping("/actions")
    List<String> actions() {
        return AuditRules.tatCaNhan();
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ResponseEntity<ProblemDetail> thamSoSai(IllegalArgumentException e) {
        return ResponseEntity.badRequest().body(ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage()));
    }

    /** ISO-8601 co mui gio (2026-10-01T00:00:00+07:00 hoac ...Z). */
    private static Instant thoiDiem(String ten, String giaTri) {
        if (!coGiaTri(giaTri)) {
            return null;
        }
        try {
            // '+07:00' khong ma hoa trong query bi giai thanh ' 07:00' — tra lai dau '+'.
            return OffsetDateTime.parse(giaTri.trim().replace(' ', '+')).toInstant();
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException(ten + " phai la thoi diem ISO-8601, vd 2026-10-01T00:00:00+07:00");
        }
    }

    private static boolean coGiaTri(String s) {
        return s != null && !s.isBlank();
    }

    private static Pattern chua(String s) {
        return Pattern.compile(Pattern.quote(s.trim()), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    }
}
