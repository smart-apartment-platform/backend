package vn.edu.srp.access.event;

import vn.edu.srp.access.dto.AlertResponse;
import vn.edu.srp.access.realtime.AlertBroadcaster;

/**
 * Spring event noi bo khi canh bao doi (moi / lap lai / da chot). AlertBroadcaster nghe sau
 * khi commit va day len WebSocket. {@code type} chinh la truong type cua ban tin WS.
 */
public record AlertChanged(String type, AlertResponse data) {
    public static final String MOI = "canh-bao.moi";
    public static final String CAP_NHAT = "canh-bao.cap-nhat";
}
