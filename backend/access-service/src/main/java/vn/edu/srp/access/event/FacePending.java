package vn.edu.srp.access.event;

import vn.edu.srp.access.dto.AccessDto;
import vn.edu.srp.access.realtime.FaceBroadcaster;

/**
 * Mot luot cho bao ve chot MOI tu camera RTSP — FaceBroadcaster day len WS (face.pending).
 * RecognitionListener chi phat MOT lan cho moi pendingId, du camera ban 2 khung/giay.
 */
public record FacePending(AccessDto.FacePendingResponse data) {
    public static final String TYPE = "face.pending";
}
