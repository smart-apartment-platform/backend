package vn.edu.srp.gateway.config;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * ADMIN toan quyen: gateway coi ADMIN nhu co them MANAGER va SECURITY, ca o luat phan quyen
 * (SecurityConfig) lan header X-Roles chuyen xuong dich vu — nen moi cho kiem tra vai tro
 * hien co trong cac service deu nhan ADMIN ma khong phai sua tung noi.
 *
 * <p>KHONG them RESIDENT: nghiep vu cu dan la du lieu "can ho cua toi", tai khoan ADMIN khong
 * gan voi can ho nao. Cac luat denyAll (endpoint noi bo, ai-service) van chan ca ADMIN.
 */
public final class VaiTro {

    private static final List<String> ADMIN_KEM_THEO = List.of("MANAGER", "SECURITY");

    private VaiTro() {
    }

    /** Giu thu tu goc, them vai tro kem theo vao cuoi, khong trung lap. */
    public static List<String> moRong(List<String> roles) {
        if (roles == null) return List.of();
        Set<String> ketQua = new LinkedHashSet<>(roles);
        if (ketQua.contains("ADMIN")) ketQua.addAll(ADMIN_KEM_THEO);
        return new ArrayList<>(ketQua);
    }
}
