package vn.edu.srp.residence.event;

import org.junit.jupiter.api.Test;
import vn.edu.srp.common.event.Topics;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import vn.edu.srp.residence.entity.Emergency;
import vn.edu.srp.residence.entity.EmergencyType;

class EmergencyEventTest {

    @Test
    void suKienMangDungTopicLoaiVaTrangThaiSauChuyen() {
        Emergency e = new Emergency(EmergencyType.GAS_LEAK, null, "B2-305", "B2", (short) 3,
                UUID.randomUUID(), "Tran Thi B", null);

        EmergencyEvent raised = EmergencyEvent.raised(e);
        assertThat(raised.topic()).isEqualTo(Topics.EMERGENCY_EVENTS);
        assertThat(raised.aggregateId()).isEqualTo(e.getId().toString());
        assertThat(raised.eventType()).isEqualTo("emergency.raised");

        e.acknowledge(UUID.randomUUID());
        assertThat(EmergencyEvent.acknowledged(e).eventType()).isEqualTo("emergency.acknowledged");
        assertThat(EmergencyEvent.acknowledged(e).data()).hasFieldOrPropertyWithValue("status", "ACKNOWLEDGED");
        assertThat(EmergencyEvent.resolved(e).eventType()).isEqualTo("emergency.resolved");
        assertThat(EmergencyEvent.cancelled(e).eventType()).isEqualTo("emergency.cancelled");
    }
}
