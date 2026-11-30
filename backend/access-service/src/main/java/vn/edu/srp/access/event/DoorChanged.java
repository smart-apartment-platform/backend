package vn.edu.srp.access.event;

import vn.edu.srp.access.dto.AccessDto;
import vn.edu.srp.access.realtime.DoorBroadcaster;

/** Cua doi trang thai — DoorBroadcaster day len WebSocket sau commit. */
public record DoorChanged(AccessDto.DoorResponse data) {
    public static final String TYPE = "door.state";
}
