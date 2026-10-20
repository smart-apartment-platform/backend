package vn.edu.srp.gateway.filter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.reactive.function.client.WebClient;

class TrongCaClientTest {

    @Test
    @DisplayName("hoi loi -> lan hoi ke tiep trong 5 giay loi ngay, khong goi lai access-service")
    void failedLookupIsCachedBriefly() {
        TrongCaClient client = new TrongCaClient(WebClient.builder(), "http://127.0.0.1:1");

        assertThatThrownBy(() -> client.hoi("u1").block(Duration.ofSeconds(5)))
                .isNotNull();

        long bd = System.nanoTime();
        assertThatThrownBy(() -> client.hoi("u1").block(Duration.ofSeconds(1)))
                .isInstanceOf(IllegalStateException.class);
        assertThat(Duration.ofNanos(System.nanoTime() - bd)).isLessThan(Duration.ofMillis(200));
    }
}
