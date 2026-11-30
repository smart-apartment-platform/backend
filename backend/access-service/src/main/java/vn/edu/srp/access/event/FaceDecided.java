package vn.edu.srp.access.event;

import vn.edu.srp.access.realtime.FaceBroadcaster;

/**
 * Bao ve vua chot mot luot cho (/security/face/confirm). decision = ALLOWED | DENIED.
 * FaceBroadcaster day len WS (face.decided) de moi man hinh bao ve go the cho nay.
 */
public record FaceDecided(String pendingId, String decision) {
    public static final String TYPE = "face.decided";
}
