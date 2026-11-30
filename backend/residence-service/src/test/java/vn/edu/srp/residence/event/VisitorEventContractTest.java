package vn.edu.srp.residence.event;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import vn.edu.srp.common.outbox.OutboxEvent;
import vn.edu.srp.common.outbox.OutboxRecorder;
import vn.edu.srp.common.outbox.OutboxRepository;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import vn.edu.srp.residence.entity.Visitor;

/**
 * Hop dong that voi access-service: serialize bang chinh OutboxRecorder (mapper kieu Spring Boot)
 * roi doi chieu voi fixture ma access VisitorEventListenerTest cung doc
 * (access-service/src/test/resources/fixtures/visitor-invited-qua-dem.json).
 */
class VisitorEventContractTest {

    @Test
    @DisplayName("payload outbox cua khach qua dem khop fixture access dung")
    void overnightPayloadMatchesAccessFixture() throws Exception {
        ObjectMapper mapper = Jackson2ObjectMapperBuilder.json()
                .featuresToDisable(com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_AS_TIMESTAMPS).build(); // = mac dinh Spring Boot
        OutboxRepository repo = mock(OutboxRepository.class);
        Visitor v = new Visitor("A7K2M9QX3RTV", "Nguyen Van Khach", null, "51F-12345", "A1-101", null,
                "CU_DAN", Instant.parse("2026-09-11T08:00:00Z"), Instant.parse("2026-09-14T08:00:00Z"), null,
                true, "001234567890");

        new OutboxRecorder(repo, mapper).record(VisitorEvent.invited(v));

        ArgumentCaptor<OutboxEvent> saved = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(repo).save(saved.capture());
        JsonNode actual = mapper.readTree(saved.getValue().getPayload());
        JsonNode expected = mapper.readTree(Files.readString(
                Path.of("..", "access-service", "src", "test", "resources", "fixtures", "visitor-invited-qua-dem.json")));

        assertThat(actual.path("eventType")).isEqualTo(expected.path("eventType"));
        assertThat(actual.path("schemaVersion")).isEqualTo(expected.path("schemaVersion"));
        assertThat(actual.path("data")).isEqualTo(expected.path("data"));
    }
}
