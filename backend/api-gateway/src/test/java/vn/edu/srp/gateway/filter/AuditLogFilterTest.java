package vn.edu.srp.gateway.filter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.data.mongodb.core.ReactiveMongoTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;

import reactor.core.publisher.Mono;
import vn.edu.srp.gateway.entity.AuditEntry;
import vn.edu.srp.gateway.service.AuditWriter;

class AuditLogFilterTest {

    @Test
    @DisplayName("dang nhap: lay ten tu header X-Audit-Username cua identity roi GO header khoi response")
    void dangNhapGhiTenVaGoHeader() {
        ReactiveMongoTemplate mongo = Mockito.mock(ReactiveMongoTemplate.class);
        when(mongo.insert(any(AuditEntry.class), anyString())).thenAnswer(i -> Mono.just(i.getArgument(0)));
        AuditLogFilter filter = new AuditLogFilter(new AuditWriter(mongo));
        MockServerWebExchange ex = MockServerWebExchange.from(MockServerHttpRequest.post("/api/v1/identity/auth/login"));

        filter.filter(ex, e -> {
            e.getResponse().setStatusCode(HttpStatus.UNAUTHORIZED);
            e.getResponse().getHeaders().add(AuditWriter.AUDIT_USERNAME_HEADER, "baove01");
            return e.getResponse().setComplete();
        }).block();

        ArgumentCaptor<AuditEntry> cap = ArgumentCaptor.forClass(AuditEntry.class);
        verify(mongo, timeout(3000)).insert(cap.capture(), eq(AuditEntry.COLLECTION));
        assertThat(cap.getValue().username()).isEqualTo("baove01");
        assertThat(cap.getValue().status()).isEqualTo(401);
        assertThat(cap.getValue().action()).isEqualTo("Đăng nhập");
        assertThat(ex.getResponse().getHeaders().containsKey(AuditWriter.AUDIT_USERNAME_HEADER)).isFalse();
    }
}
