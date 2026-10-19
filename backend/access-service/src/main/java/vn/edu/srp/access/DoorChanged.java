package vn.edu.srp.access;

/** Cua doi trang thai — DoorBroadcaster day len WebSocket sau commit. */
public record DoorChanged(AccessDto.DoorResponse data) {
    public static final String TYPE = "door.state";
}
