package vn.edu.srp.access.dto;

/**
 * Ket qua mot lan quet cong (spec muc 4.3). Khi allowed=false luon kem reason cu the —
 * bao ve dung truoc mat khach phai giai thich duoc vi sao, khong the noi chung chung.
 */
public record ScanResult(boolean allowed, String reason) {

    public static ScanResult allow() {
        return new ScanResult(true, null);
    }

    public static ScanResult refuse(String reason) {
        return new ScanResult(false, reason);
    }
}
