package vn.edu.srp.access.dto;

/**
 * Ket qua mot lan quet cong (spec 2026-10-02 muc 4.4). Khi allowed=false luon kem reason cu
 * the — bao ve dung truoc mat khach phai giai thich duoc vi sao. fullName/apartmentCode co khi
 * tim thay ma, de man hinh hien "CHO VAO — Nguyen Van A, A1-101".
 */
public record ScanResult(boolean allowed, String reason, String fullName, String apartmentCode) {

    public static ScanResult allow(String fullName, String apartmentCode) {
        return new ScanResult(true, null, fullName, apartmentCode);
    }

    public static ScanResult refuse(String reason) {
        return new ScanResult(false, reason, null, null);
    }

    public static ScanResult refuse(String reason, String fullName, String apartmentCode) {
        return new ScanResult(false, reason, fullName, apartmentCode);
    }
}
