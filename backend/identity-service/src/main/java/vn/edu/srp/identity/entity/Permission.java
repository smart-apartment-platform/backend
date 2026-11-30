package vn.edu.srp.identity.entity;

import java.util.Collection;
import java.util.List;
import java.util.Set;

/**
 * Quyen chi tiet ADMIN cap them cho nhan vien. Ma (ten hang) PHAI giong het PermissionCatalog
 * cua api-gateway va src/auth/quyen.ts cua frontend.
 *
 * <p>{@code grantableTo}: vai tro duoc phep nhan quyen nay. Vai tro mac dinh da co san quyen
 * (vd SECURITY voi DOOR_CONTROL) khong nam trong do — cap them cho ho la vo nghia.
 */
public enum Permission {

    REQUEST_MANAGE("Xử lý yêu cầu dịch vụ",
            "Tiếp nhận, phân công và cập nhật yêu cầu dịch vụ của cư dân", Set.of("SECURITY")),
    NOTIFICATION_SEND("Gửi thông báo cư dân",
            "Soạn và gửi thông báo tới cư dân", Set.of("SECURITY")),
    PATROL_CONFIG("Cấu hình ca trực & tuần tra",
            "Tạo, sửa lịch ca trực, tuyến và điểm tuần tra", Set.of("MANAGER", "SECURITY")),
    DOOR_CONTROL("Mở cửa từ xa",
            "Mở cửa / barrier từ xa và xem danh sách cổng", Set.of("MANAGER")),
    CAMERA_MANAGE("Quản lý camera & cổng",
            "Thêm, sửa, xóa camera và cổng ra vào", Set.of("MANAGER")),
    INCIDENT_HANDLE("Xử lý cảnh báo & sự cố",
            "Xác nhận cảnh báo, tạo và xử lý sự cố an ninh", Set.of("MANAGER")),
    PARCEL_HANDLE("Ghi nhận & giao đơn hàng",
            "Ghi nhận đơn hàng tới và xác nhận giao cho cư dân", Set.of("MANAGER"));

    private final String label;
    private final String description;
    private final Set<String> grantableTo;

    Permission(String label, String description, Set<String> grantableTo) {
        this.label = label;
        this.description = description;
        this.grantableTo = grantableTo;
    }

    public String label() {
        return label;
    }

    public String description() {
        return description;
    }

    public Set<String> grantableTo() {
        return grantableTo;
    }

    /** Cap duoc cho user mang cac vai tro {@code roles} khong (grantableTo giao roles khac rong). */
    public boolean grantableToAny(Collection<String> roles) {
        return roles.stream().anyMatch(grantableTo::contains);
    }

    /**
     * Loc ma da luu lay quyen con HIEU LUC voi vai tro hien tai, theo thu tu danh muc. Ma la
     * (da bo khoi enum) va quyen khong con hop le do doi vai tro deu bi loai.
     */
    public static List<String> effective(Collection<String> codes, Collection<String> roles) {
        Set<String> stored = Set.copyOf(codes);
        return java.util.Arrays.stream(values())
                .filter(p -> stored.contains(p.name()) && p.grantableToAny(roles))
                .map(Permission::name)
                .toList();
    }
}
