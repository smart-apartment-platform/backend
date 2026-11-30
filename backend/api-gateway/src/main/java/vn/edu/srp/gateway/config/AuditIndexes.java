package vn.edu.srp.gateway.config;

import java.time.Duration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.ReactiveMongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.stereotype.Component;
import vn.edu.srp.gateway.entity.AuditEntry;

/**
 * Tao index cho audit_log khi khoi dong, bat dong bo; Mongo chua len thi chi log.
 * TTL 180 ngay tren {@code at} dong thoi la index (at) — Mongo khong cho hai index cung khoa
 * {@code at} khac tuy chon, nen khong tao them index (at) rieng.
 */
@Component
class AuditIndexes {

    private static final Logger log = LoggerFactory.getLogger(AuditIndexes.class);

    private final ReactiveMongoTemplate mongo;

    AuditIndexes(ReactiveMongoTemplate mongo) {
        this.mongo = mongo;
    }

    @EventListener(ApplicationReadyEvent.class)
    void taoIndex() {
        try {
            var ops = mongo.indexOps(AuditEntry.COLLECTION);
            ops.ensureIndex(new Index().on("at", Sort.Direction.DESC).expire(Duration.ofDays(180)).named("ttl_at"))
                    .then(ops.ensureIndex(new Index().on("userId", Sort.Direction.ASC)
                            .on("at", Sort.Direction.DESC).named("userId_at")))
                    .subscribe(ok -> { }, err -> log.warn("Khong tao duoc index audit_log: {}", err.toString()));
        } catch (RuntimeException e) {
            log.warn("Khong tao duoc index audit_log: {}", e.toString());
        }
    }
}
