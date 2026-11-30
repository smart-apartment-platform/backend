package vn.edu.srp.gateway.service;

import static org.springframework.http.HttpMethod.DELETE;
import static org.springframework.http.HttpMethod.GET;
import static org.springframework.http.HttpMethod.PATCH;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.http.HttpMethod.PUT;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

import org.springframework.http.HttpMethod;
import org.springframework.http.server.PathContainer;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;

/**
 * Nhat ky thao tac (#6 goi P1): request nao duoc ghi, va nhan hanh dong tieng Viet cua no.
 *
 * <p>Nhan suy tu (method, mau duong) — khong doc body. Mau viet SAU /api/v1, so theo thu tu
 * khai bao (mau cu the dat TRUOC mau co bien, vd /residents/me truoc /residents/{id}).
 * Khong khop ⇒ "<METHOD> <path>" voi UUID thay bang {id} de danh sach nhan khong phinh.
 */
public final class AuditRules {

    static final String PREFIX = "/api/v1";
    private static final Pattern UUID_RE = Pattern.compile(
            "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");
    private static final Set<HttpMethod> GHI = Set.of(POST, PUT, PATCH, DELETE);
    /** Duong cong khai van ghi (khong co token). */
    private static final Set<String> CONG_KHAI_GHI = Set.of(
            "/api/v1/identity/auth/login",
            "/api/v1/identity/auth/forgot-password",
            "/api/v1/identity/auth/reset-password");

    private record Mau(HttpMethod method, PathPattern pattern, String nhan) { }

    private static final PathPatternParser PARSER = PathPatternParser.defaultInstance;
    private static final List<Mau> BANG = new ArrayList<>();

    private static void m(HttpMethod method, String duong, String nhan) {
        BANG.add(new Mau(method, PARSER.parse(PREFIX + duong), nhan));
    }

    static {
        // --- identity: dang nhap, tai khoan, quyen ---------------------------------------
        m(POST, "/identity/auth/login", "Đăng nhập");
        m(POST, "/identity/auth/logout", "Đăng xuất");
        m(POST, "/identity/auth/register", "Đăng ký tài khoản");
        m(POST, "/identity/auth/forgot-password", "Quên mật khẩu");
        m(POST, "/identity/auth/reset-password", "Đặt lại mật khẩu");
        m(PATCH, "/identity/auth/me", "Cập nhật hồ sơ tài khoản");
        m(POST, "/identity/users", "Tạo tài khoản");
        m(PUT, "/identity/users/{id}/permissions", "Cấp quyền");
        m(PATCH, "/identity/users/{id}", "Cập nhật tài khoản");
        m(DELETE, "/identity/users/{id}", "Xóa tài khoản");
        m(POST, "/identity/users/{id}/ai/lock", "Khóa trợ lý AI");
        m(POST, "/identity/users/{id}/ai/unlock", "Mở trợ lý AI");
        m(PUT, "/identity/users/{id}/ai/quota", "Đặt hạn mức trợ lý AI");
        m(GET, "/identity/users/{id}", "Xem tài khoản");

        // --- residence: cu dan ----------------------------------------------------------
        m(POST, "/residence/residents", "Tạo cư dân");
        m(POST, "/residence/residents/import", "Nhập Excel cư dân");
        m(GET, "/residence/residents/export.xlsx", "Xuất Excel cư dân");
        m(GET, "/residence/residents/import-template.xlsx", "Tải mẫu nhập cư dân");
        m(PATCH, "/residence/residents/me", "Cư dân cập nhật hồ sơ");
        m(POST, "/residence/residents/me/verify-cccd", "Xác thực CCCD");
        m(POST, "/residence/residents/me/confirm-cccd", "Xác nhận thông tin CCCD");
        m(POST, "/residence/residents/me/faces", "Đăng ký khuôn mặt");
        m(POST, "/residence/residents/me/faces/check", "Kiểm tra ảnh khuôn mặt");
        m(DELETE, "/residence/residents/me/faces", "Xóa khuôn mặt");
        m(PATCH, "/residence/residents/{id}", "Cập nhật cư dân");
        m(DELETE, "/residence/residents/{id}", "Xóa cư dân");
        m(POST, "/residence/residents/{id}/temporary-residence", "Khai báo tạm trú");
        m(PUT, "/residence/resident/notification-settings", "Cài đặt nhận email thông báo");

        // --- residence: can ho, ho gia dinh ---------------------------------------------
        m(POST, "/residence/apartments", "Tạo căn hộ");
        m(POST, "/residence/apartments/import", "Nhập Excel căn hộ");
        m(GET, "/residence/apartments/export.xlsx", "Xuất Excel căn hộ");
        m(GET, "/residence/apartments/import-template.xlsx", "Tải mẫu nhập căn hộ");
        m(PATCH, "/residence/apartments/{id}", "Cập nhật căn hộ");
        m(DELETE, "/residence/apartments/{id}", "Xóa căn hộ");
        m(POST, "/residence/households", "Tạo hộ gia đình");
        m(PATCH, "/residence/households/{id}", "Cập nhật hộ gia đình");
        m(DELETE, "/residence/households/{id}", "Xóa hộ gia đình");
        m(POST, "/residence/resident/household/members", "Thêm thành viên hộ");
        m(DELETE, "/residence/resident/household/members/{id}", "Xóa thành viên hộ");
        m(POST, "/residence/resident/household/members/{id}/faces", "Đăng ký khuôn mặt thành viên");
        m(POST, "/residence/resident/household/members/{id}/faces/check", "Kiểm tra ảnh khuôn mặt thành viên");
        m(DELETE, "/residence/resident/household/members/{id}/faces", "Xóa khuôn mặt thành viên");
        m(POST, "/residence/resident/household/members/{id}/invite", "Mời thành viên tạo tài khoản");

        // --- residence: xe ---------------------------------------------------------------
        m(POST, "/residence/resident/vehicles", "Đăng ký xe");
        m(PATCH, "/residence/resident/vehicles/{id}", "Cập nhật xe");
        m(DELETE, "/residence/resident/vehicles/{id}", "Xóa xe");
        m(POST, "/residence/resident/admin/vehicles", "Tạo xe");
        m(PATCH, "/residence/resident/admin/vehicles/{id}/status", "Đổi trạng thái xe");
        m(PATCH, "/residence/resident/admin/vehicles/{id}", "Cập nhật xe");
        m(DELETE, "/residence/resident/admin/vehicles/{id}", "Xóa xe");

        // --- residence: hop dong thue, doi thong tin ------------------------------------
        m(POST, "/residence/leases", "Tạo hợp đồng thuê");
        m(PUT, "/residence/leases/{id}", "Cập nhật hợp đồng thuê");
        m(POST, "/residence/leases/{id}/terminate", "Chấm dứt hợp đồng thuê");
        m(POST, "/residence/resident/change-requests", "Gửi yêu cầu đổi thông tin");
        m(DELETE, "/residence/resident/change-requests/{id}", "Hủy yêu cầu đổi thông tin");
        m(POST, "/residence/resident/admin/change-requests/{id}/approve", "Duyệt yêu cầu đổi thông tin");
        m(POST, "/residence/resident/admin/change-requests/{id}/reject", "Từ chối yêu cầu đổi thông tin");

        // --- residence: yeu cau / phan anh ----------------------------------------------
        m(POST, "/residence/resident/requests", "Gửi yêu cầu");
        m(DELETE, "/residence/resident/requests/{id}", "Hủy yêu cầu");
        m(POST, "/residence/resident/requests/{id}/rating", "Đánh giá yêu cầu");
        m(PATCH, "/residence/resident/admin/requests/{id}/assignment", "Phân công yêu cầu");
        m(PATCH, "/residence/resident/admin/requests/{id}", "Xử lý yêu cầu");
        m(PATCH, "/residence/resident/staff/requests/{id}", "Xử lý yêu cầu được giao");

        // --- residence: thong bao, tien ich, lich bao tri, tro ly ---------------------------
        m(POST, "/residence/resident/admin/notifications", "Gửi thông báo");
        m(POST, "/residence/resident/notifications/read-all", "Đánh dấu đã đọc tất cả thông báo");
        m(POST, "/residence/resident/notifications/{id}/read", "Đánh dấu đã đọc thông báo");
        m(POST, "/residence/resident/facilities/{id}/book", "Đặt tiện ích");
        m(DELETE, "/residence/resident/bookings/{id}", "Hủy đặt tiện ích");
        m(PATCH, "/residence/resident/admin/bookings/{id}", "Duyệt đặt tiện ích");
        m(POST, "/residence/resident/admin/facilities", "Tạo tiện ích");
        m(PUT, "/residence/resident/admin/facilities/{id}", "Cập nhật tiện ích");
        m(DELETE, "/residence/resident/admin/facilities/{id}", "Xóa tiện ích");
        m(POST, "/residence/resident/admin/facilities/{id}/activate", "Kích hoạt tiện ích");
        m(POST, "/residence/resident/admin/schedules", "Tạo lịch bảo trì");
        m(POST, "/residence/resident/admin/schedules/{id}/cancel", "Hủy lịch bảo trì");
        m(POST, "/residence/resident/assistant", "Hỏi trợ lý AI");
        m(POST, "/residence/resident/admin/assistant", "Hỏi trợ lý AI");

        // --- residence: khan cap, tep, khach, don hang -----------------------------------
        m(POST, "/residence/resident/emergencies", "Báo khẩn cấp (SOS)");
        m(POST, "/residence/resident/emergencies/{id}/cancel", "Hủy báo khẩn cấp");
        m(POST, "/residence/emergencies/{id}/acknowledge", "Tiếp nhận khẩn cấp");
        m(POST, "/residence/emergencies/{id}/resolve", "Đóng ca khẩn cấp");
        m(POST, "/residence/files/upload", "Tải tệp lên");
        m(GET, "/residence/files/**", "Xem tệp");
        m(POST, "/residence/visitors", "Đăng ký khách");
        m(PATCH, "/residence/visitors/{id}/huy", "Hủy lượt khách");
        m(PATCH, "/residence/visitors/{id}/decision", "Duyệt khách");
        m(POST, "/residence/parcels", "Ghi nhận đơn hàng");
        m(POST, "/residence/parcels/{id}/request-pickup", "Yêu cầu nhận đơn hàng");
        m(POST, "/residence/parcels/{id}/hand-over", "Giao đơn hàng");
        m(POST, "/residence/parcels/{id}/cancel", "Hủy đơn hàng");

        // --- billing: hoa don, thanh toan, don gia, chi so --------------------------------
        m(POST, "/billing/invoices", "Tạo hóa đơn");
        m(POST, "/billing/invoices/generate", "Tạo hóa đơn hàng loạt");
        m(POST, "/billing/invoices/auto-runs/run-now", "Chạy tạo hóa đơn tự động");
        m(PATCH, "/billing/invoices/{id}", "Cập nhật hóa đơn");
        m(POST, "/billing/invoices/{id}/payments", "Ghi nhận thanh toán");
        m(POST, "/billing/invoices/{id}/pay/momo", "Thanh toán MoMo");
        m(POST, "/billing/invoices/toi/{id}/pay/momo", "Thanh toán MoMo");
        m(GET, "/billing/invoices/{id}/pdf", "Tải hóa đơn PDF");
        m(GET, "/billing/invoices/toi/{id}/pdf", "Tải hóa đơn PDF");
        m(PUT, "/billing/fee-types/{code}", "Cập nhật đơn giá");
        m(GET, "/billing/meter-readings/import-template.xlsx", "Tải mẫu nhập chỉ số");
        // GET thuong khong ghi; chi hien nhan khi bi chan quyen (bo xu ly 403 ghi moi GET).
        m(GET, "/audit", "Xem nhật ký thao tác");
        m(GET, "/audit/actions", "Xem nhật ký thao tác");
        m(GET, "/identity/users", "Xem danh sách tài khoản");
        m(GET, "/identity/permissions", "Xem danh mục quyền");
        m(POST, "/billing/meter-readings/import", "Nhập chỉ số điện nước");
        m(GET, "/billing/reports/revenue.xlsx", "Xuất báo cáo doanh thu");

        // --- access: cua, cong, camera, ra vao -------------------------------------------
        m(POST, "/access/security/doors/{id}/open", "Mở cửa");
        m(PATCH, "/access/security/doors/{id}", "Cập nhật cửa");
        m(POST, "/access/security/gates", "Tạo cổng");
        m(PUT, "/access/security/gates/{id}", "Cập nhật cổng");
        m(DELETE, "/access/security/gates/{id}", "Xóa cổng");
        m(POST, "/access/security/cameras", "Thêm camera");
        m(PATCH, "/access/security/cameras/{id}", "Cập nhật camera");
        m(DELETE, "/access/security/cameras/{id}", "Xóa camera");
        m(POST, "/access/security/gate/scan", "Quét ra vào cổng");
        m(POST, "/access/security/access-events/verify", "Xác minh lượt ra vào");
        m(POST, "/access/security/face/identify", "Nhận diện khuôn mặt");
        m(POST, "/access/security/face/confirm", "Xác nhận nhận diện khuôn mặt");
        m(GET, "/access/security/face/**", "Xem dữ liệu nhận diện khuôn mặt");
        m(POST, "/access/security/assistant", "Hỏi trợ lý AI");

        // --- access: canh bao, su co ------------------------------------------------------
        m(PATCH, "/access/security/alerts/{id}/xu-ly", "Xử lý cảnh báo");
        m(POST, "/access/security/alerts/{id}/chuyen-su-co", "Chuyển cảnh báo thành sự cố");
        m(POST, "/access/security/incidents", "Tạo sự cố");
        m(PATCH, "/access/security/incidents/{id}", "Cập nhật sự cố");

        // --- access: tuan tra --------------------------------------------------------------
        m(POST, "/access/security/patrol/admin/zones", "Tạo khu tuần tra");
        m(PUT, "/access/security/patrol/admin/zones/{id}", "Cập nhật khu tuần tra");
        m(DELETE, "/access/security/patrol/admin/zones/{id}", "Xóa khu tuần tra");
        m(POST, "/access/security/patrol/admin/zones/{id}/checkpoints", "Tạo điểm tuần tra");
        m(PUT, "/access/security/patrol/admin/checkpoints/{id}", "Cập nhật điểm tuần tra");
        m(DELETE, "/access/security/patrol/admin/checkpoints/{id}", "Xóa điểm tuần tra");
        m(POST, "/access/security/patrol/admin/shifts", "Tạo ca tuần tra");
        m(PUT, "/access/security/patrol/admin/shifts/{id}", "Cập nhật ca tuần tra");
        m(DELETE, "/access/security/patrol/admin/shifts/{id}", "Xóa ca tuần tra");
        m(POST, "/access/security/patrol/admin/assignments", "Phân công tuần tra");
        m(DELETE, "/access/security/patrol/admin/assignments/{id}", "Hủy phân công tuần tra");
        m(PUT, "/access/security/patrol/me/assignments/{id}/checkpoints/{cpId}", "Điểm danh điểm tuần tra");
        m(POST, "/access/security/patrol/me/assignments/{id}/handover", "Bàn giao ca tuần tra");
        m(POST, "/access/security/patrol/me/handovers/{id}/receive", "Nhận bàn giao ca tuần tra");
        m(GET, "/access/security/patrol/reports/export.xlsx", "Xuất báo cáo tuần tra");

        // --- agent: tro ly AI -------------------------------------------------------------
        m(POST, "/agent/chat", "Chat với trợ lý AI");
        m(POST, "/agent/chat/stream", "Chat với trợ lý AI");
        m(POST, "/agent/messages/{id}/feedback", "Đánh giá câu trả lời trợ lý AI");
        m(POST, "/agent/actions/{id}/confirm", "Xác nhận thao tác trợ lý AI");
        m(POST, "/agent/actions/{id}/cancel", "Hủy thao tác trợ lý AI");
        m(POST, "/agent/admin/knowledge", "Nạp kho tri thức AI");
        m(GET, "/agent/admin/conversations", "Xem danh sách hội thoại trợ lý AI");
        m(GET, "/agent/admin/conversations/{id}", "Xem hội thoại trợ lý AI");
        m(GET, "/agent/admin/usage", "Xem mức dùng trợ lý AI");
        m(GET, "/agent/admin/stats", "Xem thống kê trợ lý AI");
        m(PUT, "/agent/admin/quota-defaults", "Đặt hạn mức mặc định trợ lý AI");
        m(GET, "/agent/admin/quota-defaults", "Xem hạn mức mặc định trợ lý AI");
    }

    private static final List<String> TAT_CA_NHAN = List.copyOf(
            BANG.stream().map(Mau::nhan).collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new)));

    private AuditRules() {
    }

    /** Request nay co duoc ghi vao nhat ky khong (xem contract #6). */
    public static boolean canGhi(HttpMethod method, String path, boolean coToken) {
        if (!path.startsWith(PREFIX + "/")) {
            return false;   // /actuator/**, /ws/**, /fallback
        }
        if (path.startsWith("/api/v1/identity/auth/refresh") || path.matches("/api/v1/[^/]+/actuator(/.*)?")) {
            return false;
        }
        if (POST.equals(method) && CONG_KHAI_GHI.contains(path)) {
            return true;
        }
        if (!coToken) {
            return false;
        }
        if (GHI.contains(method)) {
            return true;
        }
        return GET.equals(method) && (path.startsWith("/api/v1/residence/files/")
                || path.equals("/api/v1/agent/admin/conversations")
                || path.startsWith("/api/v1/agent/admin/conversations/")
                || path.endsWith(".xlsx")
                || path.endsWith("/pdf")
                || path.startsWith("/api/v1/access/security/face/"));
    }

    /** Nhan hanh dong tieng Viet; khong khop bang ⇒ "<METHOD> <path>" voi UUID thay bang {id}. */
    public static String nhan(HttpMethod method, String path) {
        String chuan = UUID_RE.matcher(path).replaceAll("{id}");
        PathContainer pc = PathContainer.parsePath(chuan);
        for (Mau mau : BANG) {
            if (mau.method().equals(method) && mau.pattern().matches(pc)) {
                return mau.nhan();
            }
        }
        return method.name() + " " + chuan;
    }

    /** Danh sach nhan (khong trung, theo thu tu bang) de frontend loc. */
    public static List<String> tatCaNhan() {
        return TAT_CA_NHAN;
    }
}
