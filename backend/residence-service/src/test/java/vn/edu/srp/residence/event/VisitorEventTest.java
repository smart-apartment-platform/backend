package vn.edu.srp.residence.event;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import vn.edu.srp.residence.entity.Visitor;

/** Hop dong JSON tren visitor.events — access-service.VisitorEventListener doc dung theo ten nay. */
class VisitorEventTest {

    private final ObjectMapper json = new ObjectMapper().findAndRegisterModules();

    private static Visitor visitor() {
        return new Visitor("A7K2M9QX3RTV", "Nguyen Van Khach", null, "51F-12345", "A1-101",
                null, "BAO_VE", Instant.parse("2026-10-02T01:00:00Z"),
                Instant.parse("2026-10-02T16:59:00Z"), null);
    }

    @Test
    @DisplayName("moi su kien mang du summary kem status")
    void everyEventCarriesStatus() throws Exception {
        Visitor v = visitor();

        JsonNode invited = json.valueToTree(VisitorEvent.invited(v).data());
        assertThat(invited.path("status").asText()).isEqualTo("CHO_DUYET");
        assertThat(invited.path("code").asText()).isEqualTo("A7K2M9QX3RTV");
        assertThat(invited.path("fullName").asText()).isEqualTo("Nguyen Van Khach");
        assertThat(invited.path("apartmentCode").asText()).isEqualTo("A1-101");
        assertThat(invited.path("plateNumber").asText()).isEqualTo("51F-12345");
        assertThat(invited.has("validFrom")).isTrue();
        assertThat(invited.has("validTo")).isTrue();
    }

    @Test
    @DisplayName("ten eventType cua bon loai su kien")
    void eventTypes() {
        Visitor v = visitor();

        assertThat(VisitorEvent.invited(v).eventType()).isEqualTo("visitor.invited");
        assertThat(VisitorEvent.approved(v).eventType()).isEqualTo("visitor.approved");
        assertThat(VisitorEvent.rejected(v).eventType()).isEqualTo("visitor.rejected");
        assertThat(VisitorEvent.cancelled(v).eventType()).isEqualTo("visitor.cancelled");
    }
}
