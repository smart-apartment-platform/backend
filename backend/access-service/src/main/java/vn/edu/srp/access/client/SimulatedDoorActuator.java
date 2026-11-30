package vn.edu.srp.access.client;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.Duration;
import vn.edu.srp.access.entity.DoorDevice;

/** Mac dinh khi chua co broker (dev, test, CI): chi ghi log. door.driver=mqtt de dung cua that/gia. */
@Component
@ConditionalOnProperty(name = "door.driver", havingValue = "simulated", matchIfMissing = true)
class SimulatedDoorActuator implements DoorActuator {

    private static final Logger log = LoggerFactory.getLogger(SimulatedDoorActuator.class);

    @Override
    public void open(DoorDevice door, Duration hold) {
        log.info("[MO PHONG] Mo cua {} ({}) trong {} ms", door.getTen(), door.getDeviceId(), hold.toMillis());
    }
}
