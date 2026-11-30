package vn.edu.srp.gateway.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpMethod;

class AuditRulesTest {

    private static final String UUID = "3f2b8c1e-9a4d-4e5f-8b6a-1c2d3e4f5a6b";

    @ParameterizedTest(name = "{0} {1} token={2} -> {3}")
    @CsvSource({
            // Moi thao tac ghi co token duoi /api/v1/**
            "POST,   /api/v1/residence/residents,                         true,  true",
            "PATCH,  /api/v1/residence/apartments/" + UUID + ",            true,  true",
            "DELETE, /api/v1/identity/users/" + UUID + ",                  true,  true",
            "PUT,    /api/v1/billing/fee-types/ELECTRIC,                  true,  true",
            // Ghi khong token (vd IPN MoMo) -> khong ghi
            "POST,   /api/v1/billing/payments/momo/ipn,                   false, false",
            // GET thuong -> khong ghi
            "GET,    /api/v1/residence/residents,                         true,  false",
            "GET,    /api/v1/billing/invoices/" + UUID + ",                true,  false",
            // GET nhay cam
            "GET,    /api/v1/residence/files/abc.jpg,                     true,  true",
            "GET,    /api/v1/residence/residents/export.xlsx,             true,  true",
            "GET,    /api/v1/billing/reports/revenue.xlsx,                true,  true",
            "GET,    /api/v1/billing/invoices/" + UUID + "/pdf,            true,  true",
            "GET,    /api/v1/access/security/face/pending,                true,  true",
            "GET,    /api/v1/agent/admin/conversations,                   true,  true",
            "GET,    /api/v1/agent/admin/conversations/" + UUID + ",       true,  true",
            "GET,    /api/v1/agent/conversations,                         true,  false",
            // Dang nhap / quen / dat lai mat khau: ghi ca khi khong co token
            "POST,   /api/v1/identity/auth/login,                         false, true",
            "POST,   /api/v1/identity/auth/forgot-password,               false, true",
            "POST,   /api/v1/identity/auth/reset-password,                false, true",
            // Khong ghi
            "POST,   /api/v1/identity/auth/refresh,                       true,  false",
            "POST,   /api/v1/identity/auth/refresh,                       false, false",
            "POST,   /api/v1/billing/actuator/refresh,                    true,  false",
            "POST,   /actuator/refresh,                                   true,  false",
            "GET,    /ws/alerts,                                          true,  false",
            "POST,   /fallback,                                           true,  false",
            "OPTIONS,/api/v1/residence/residents,                         true,  false"
    })
    void canGhi(String method, String path, boolean coToken, boolean ky) {
        assertThat(AuditRules.canGhi(HttpMethod.valueOf(method), path, coToken)).isEqualTo(ky);
    }

    @ParameterizedTest(name = "{0} {1} -> {2}")
    @CsvSource({
            "POST,   /api/v1/identity/auth/login,                                 Đăng nhập",
            "POST,   /api/v1/identity/auth/forgot-password,                       Quên mật khẩu",
            "POST,   /api/v1/identity/auth/reset-password,                        Đặt lại mật khẩu",
            "POST,   /api/v1/residence/residents,                                 Tạo cư dân",
            "PATCH,  /api/v1/residence/residents/me,                              Cư dân cập nhật hồ sơ",
            "PATCH,  /api/v1/residence/residents/" + UUID + ",                     Cập nhật cư dân",
            "DELETE, /api/v1/residence/residents/" + UUID + ",                     Xóa cư dân",
            "POST,   /api/v1/residence/residents/import,                          Nhập Excel cư dân",
            "GET,    /api/v1/residence/residents/export.xlsx,                     Xuất Excel cư dân",
            "POST,   /api/v1/residence/apartments/import,                         Nhập Excel căn hộ",
            "PUT,    /api/v1/identity/users/" + UUID + "/permissions,              Cấp quyền",
            "POST,   /api/v1/access/security/doors/" + UUID + "/open,              Mở cửa",
            "POST,   /api/v1/billing/invoices,                                    Tạo hóa đơn",
            "POST,   /api/v1/billing/invoices/" + UUID + "/payments,               Ghi nhận thanh toán",
            "PUT,    /api/v1/billing/fee-types/WATER,                             Cập nhật đơn giá",
            "POST,   /api/v1/billing/meter-readings/import,                       Nhập chỉ số điện nước",
            "GET,    /api/v1/billing/invoices/" + UUID + "/pdf,                    Tải hóa đơn PDF",
            "POST,   /api/v1/residence/resident/emergencies,                      Báo khẩn cấp (SOS)",
            "GET,    /api/v1/residence/files/" + UUID + ".jpg,                     Xem tệp",
            "PUT,    /api/v1/access/security/patrol/me/assignments/" + UUID + "/checkpoints/" + UUID + ", Điểm danh điểm tuần tra"
    })
    void nhan(String method, String path, String nhan) {
        assertThat(AuditRules.nhan(HttpMethod.valueOf(method), path)).isEqualTo(nhan);
    }

    @Test
    @DisplayName("khong khop bang -> '<METHOD> <path>' voi UUID thay bang {id}")
    void nhanMacDinh() {
        assertThat(AuditRules.nhan(HttpMethod.POST, "/api/v1/residence/la/" + UUID + "/x"))
                .isEqualTo("POST /api/v1/residence/la/{id}/x");
    }

    @Test
    @DisplayName("danh sach nhan de loc: khong trung, co cac nhan chinh")
    void danhSachNhan() {
        assertThat(AuditRules.tatCaNhan())
                .doesNotHaveDuplicates()
                .contains("Đăng nhập", "Tạo cư dân", "Xóa cư dân", "Cấp quyền", "Mở cửa", "Tạo hóa đơn");
    }

    @Test
    void nhanAgent() {
        assertThat(AuditRules.nhan(HttpMethod.POST, "/api/v1/agent/chat")).isEqualTo("Chat với trợ lý AI");
        assertThat(AuditRules.nhan(HttpMethod.POST, "/api/v1/agent/actions/3f2b8c1e-9a4d-4e5f-8b6a-1c2d3e4f5a6b/confirm"))
                .isEqualTo("Xác nhận thao tác trợ lý AI");
        assertThat(AuditRules.nhan(HttpMethod.POST, "/api/v1/agent/admin/knowledge")).isEqualTo("Nạp kho tri thức AI");
        assertThat(AuditRules.nhan(HttpMethod.GET, "/api/v1/agent/admin/conversations/3f2b8c1e-9a4d-4e5f-8b6a-1c2d3e4f5a6b"))
                .isEqualTo("Xem hội thoại trợ lý AI");
        assertThat(AuditRules.nhan(HttpMethod.GET, "/api/v1/agent/admin/conversations"))
                .isEqualTo("Xem danh sách hội thoại trợ lý AI");
    }

    @Test
    void nhanHanMucAi() {
        String u = "/api/v1/identity/users/" + UUID;
        assertThat(AuditRules.nhan(HttpMethod.POST, u + "/ai/lock")).isEqualTo("Khóa trợ lý AI");
        assertThat(AuditRules.nhan(HttpMethod.POST, u + "/ai/unlock")).isEqualTo("Mở trợ lý AI");
        assertThat(AuditRules.nhan(HttpMethod.PUT, u + "/ai/quota")).isEqualTo("Đặt hạn mức trợ lý AI");
        assertThat(AuditRules.nhan(HttpMethod.GET, u)).isEqualTo("Xem tài khoản");
        assertThat(AuditRules.nhan(HttpMethod.GET, "/api/v1/agent/admin/usage")).isEqualTo("Xem mức dùng trợ lý AI");
        assertThat(AuditRules.nhan(HttpMethod.GET, "/api/v1/agent/admin/usage/" + UUID))
                .isEqualTo("Xem mức dùng trợ lý AI");
        assertThat(AuditRules.canGhi(HttpMethod.POST, u + "/ai/lock", true)).isTrue();
        assertThat(AuditRules.canGhi(HttpMethod.PUT, u + "/ai/quota", true)).isTrue();
    }

    @Test
    void nhanAgentV2() {
        String a = "/api/v1/agent";
        assertThat(AuditRules.nhan(HttpMethod.POST, a + "/chat/stream")).isEqualTo("Chat với trợ lý AI");
        assertThat(AuditRules.nhan(HttpMethod.POST, a + "/messages/" + UUID + "/feedback"))
                .isEqualTo("Đánh giá câu trả lời trợ lý AI");
        assertThat(AuditRules.nhan(HttpMethod.GET, a + "/admin/stats")).isEqualTo("Xem thống kê trợ lý AI");
        assertThat(AuditRules.nhan(HttpMethod.PUT, a + "/admin/quota-defaults"))
                .isEqualTo("Đặt hạn mức mặc định trợ lý AI");
        assertThat(AuditRules.nhan(HttpMethod.GET, a + "/admin/quota-defaults"))
                .isEqualTo("Xem hạn mức mặc định trợ lý AI");
        assertThat(AuditRules.canGhi(HttpMethod.POST, a + "/chat/stream", true)).isTrue();
        assertThat(AuditRules.canGhi(HttpMethod.POST, a + "/messages/" + UUID + "/feedback", true)).isTrue();
        assertThat(AuditRules.canGhi(HttpMethod.PUT, a + "/admin/quota-defaults", true)).isTrue();
    }
}
