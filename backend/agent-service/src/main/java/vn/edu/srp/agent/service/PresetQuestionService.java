package vn.edu.srp.agent.service;

import java.text.Normalizer;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.stereotype.Component;
import vn.edu.srp.agent.exception.GatewayCallException;
import vn.edu.srp.agent.client.GatewayClient;
import vn.edu.srp.agent.dto.RequestUser;

/** Answers the mobile quick-question chips with verified backend data, without relying on an LLM. */
@Component
public class PresetQuestionService {

    private static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd/MM HH:mm").withZone(VN);
    /** Tach cau hoi theo dau hoi / xuong dong: nhieu hon mot y thi khong tra loi preset. */
    private static final Pattern NGAT_Y = Pattern.compile("[?\\n]+");
    private static final Pattern PLATE = Pattern.compile("(?i)(?<![A-Z0-9])\\d{2}[A-Z]{1,2}[- .]?\\d{4,6}(?!\\d)");
    private static final Map<String, String> TOOL_BY_INTENT = Map.ofEntries(
            Map.entry("RESIDENT_DEBT", "hoa_don_cua_toi"),
            Map.entry("RESIDENT_GUESTS", "khach_cua_toi"),
            Map.entry("RESIDENT_POOL", "tien_ich"),
            Map.entry("SECURITY_TODAY", "dang_co_mat"),
            Map.entry("SECURITY_ALERTS", "su_kien_an_ninh"),
            Map.entry("SECURITY_PLATE", "tra_bien_so"),
            Map.entry("MANAGER_UNPAID", "can_ho_chua_thanh_toan"),
            Map.entry("MANAGER_REQUESTS", "yeu_cau_dang_mo"),
            Map.entry("MANAGER_LEASES", "hop_dong_sap_het_han"),
            Map.entry("ADMIN_LOCKED", "thong_ke_tai_khoan"),
            Map.entry("ADMIN_AUDIT", "tra_nhat_ky"),
            Map.entry("RESIDENT_GUEST_CLARIFICATION", "soan_dang_ky_khach"));

    private final GatewayClient gateway;

    public PresetQuestionService(GatewayClient gateway) {
        this.gateway = gateway;
    }

    /** Returns null when the question is not one of the mobile quick prompts. */
    public Answer answer(String question, RequestUser user, Set<String> allowedTools) {
        // Cau hoi nhieu y (vd "con no bao nhieu? yeu cau xu ly toi dau?"): preset chi tra loi mot y va bo sot
        // phan con lai → nhuong cho LLM goi du tool cho tung y.
        if (nhieuY(question)) return null;
        String normalized = normalize(question);
        String intent = intent(normalized);
        if (intent == null) return null;

        String tool = TOOL_BY_INTENT.get(intent);
        if (!allowedTools.contains(tool)) {
            return new Answer(tool, "{}", "Bạn không có quyền xem thông tin này.", "VUOT_QUYEN", true);
        }
        if ("RESIDENT_GUEST_CLARIFICATION".equals(intent)) {
            return new Answer(null, "{}", "Mình chưa tạo đăng ký khách. Để đăng ký đúng, bạn gửi họ tên khách và thời gian đến; sau đó kiểm tra lại thông tin trước khi xác nhận.", "OK", false);
        }

        String args = "{}";
        try {
            String reply = switch (intent) {
                case "RESIDENT_DEBT" -> residentDebt(user);
                case "RESIDENT_GUESTS" -> residentGuests(user);
                case "RESIDENT_POOL" -> poolHours(user);
                case "SECURITY_TODAY" -> todayAccess(user);
                case "SECURITY_ALERTS" -> openAlerts(user);
                case "SECURITY_PLATE" -> plateHistory(question, user);
                case "MANAGER_UNPAID" -> unpaidHomes(user);
                case "MANAGER_REQUESTS" -> overdueRequests(user);
                case "MANAGER_LEASES" -> expiringLeases(user);
                case "ADMIN_LOCKED" -> lockedUsers(user);
                case "ADMIN_AUDIT" -> previousDayDeletions(user);
                default -> throw new IllegalStateException("Unknown preset intent " + intent);
            };
            return new Answer(tool, args, reply, "OK", false);
        } catch (GatewayCallException e) {
            String reply = e.status() == 403
                    ? "Bạn không có quyền xem thông tin này."
                    : "Hệ thống chưa thể lấy dữ liệu vừa rồi. Vui lòng thử lại sau.";
            return new Answer(tool, args, reply, e.status() == 403 ? "VUOT_QUYEN" : "LOI", e.status() == 403);
        } catch (RuntimeException e) {
            return new Answer(tool, args, "Hệ thống chưa thể lấy dữ liệu vừa rồi. Vui lòng thử lại sau.", "LOI", false);
        }
    }

    private String residentDebt(RequestUser user) {
        String period = YearMonth.now(VN).toString();
        JsonNode response = gateway.get(user, GatewayClient.uri("/api/v1/billing/invoices/toi",
                "period", period, "size", "100"));
        JsonNode page = response.path("page");
        List<JsonNode> invoices = items(page);
        long billed = 0;
        long paid = 0;
        for (JsonNode invoice : invoices) {
            billed += invoice.path("totalAmount").asLong();
            for (JsonNode payment : invoice.path("payments")) {
                if ("SUCCEEDED".equalsIgnoreCase(payment.path("status").asText())) paid += payment.path("amount").asLong();
            }
        }
        long due = Math.max(billed - paid, 0);
        String apartment = response.path("apartmentCode").asText("");
        if (invoices.isEmpty()) return "Kỳ " + period + ": căn " + apartment + " chưa có hóa đơn, nên hiện không có khoản phải trả trong kỳ này.";
        return "Kỳ " + period + " của căn " + apartment + ": " + money(due) + " đ còn phải trả trên "
                + invoices.size() + " hóa đơn" + (paid > 0 ? " (đã thanh toán " + money(paid) + " đ)." : ".");
    }

    private String residentGuests(RequestUser user) {
        JsonNode response = gateway.get(user, "/api/v1/residence/visitors/toi?size=20");
        List<JsonNode> visits = items(response).stream()
                .filter(v -> !"CANCELLED".equalsIgnoreCase(v.path("status").asText()))
                .toList();
        if (visits.isEmpty()) return "Bạn chưa có lượt đăng ký khách nào trong danh sách hiện tại.";
        return "Các lượt khách bạn đã đăng ký (tối đa 20 lượt gần nhất):\n" + visits.stream().limit(8)
                .map(v -> "- " + v.path("fullName").asText("Khách") + " · "
                        + DATE_TIME.format(instant(v.path("validFrom").asText())) + " · "
                        + v.path("status").asText("chưa rõ trạng thái"))
                .reduce((a, b) -> a + "\n" + b).orElse("");
    }

    private String poolHours(RequestUser user) {
        JsonNode response = gateway.get(user, "/api/v1/residence/resident/facilities");
        List<JsonNode> pools = items(response).stream()
                .filter(f -> f.path("active").asBoolean(true))
                .filter(f -> normalize(f.path("name").asText()).contains("ho boi")
                        || normalize(f.path("name").asText()).equals("boi"))
                .toList();
        if (pools.isEmpty()) return "Hiện không tìm thấy thông tin hồ bơi đang hoạt động trong danh sách tiện ích. Bạn hãy hỏi ban quản lý để xác nhận giờ mở cửa.";
        return pools.stream().map(f -> f.path("name").asText("Hồ bơi") + " mở cửa từ "
                        + f.path("openTime").asText("chưa cập nhật") + " đến " + f.path("closeTime").asText("chưa cập nhật")
                        + (f.path("bookingRequired").asBoolean() ? " và cần đặt trước." : "."))
                .reduce((a, b) -> a + "\n" + b).orElse("");
    }

    private String todayAccess(RequestUser user) {
        JsonNode today = gateway.get(user, "/api/v1/access/security/today");
        return "Hôm nay ghi nhận " + today.path("entriesToday").asLong() + " lượt vào và "
                + today.path("exitsToday").asLong() + " lượt ra; hiện có "
                + today.path("visitorsInside").asLong() + " lượt/người đang ở trong tòa nhà.";
    }

    private String openAlerts(RequestUser user) {
        JsonNode countNode = gateway.get(user, "/api/v1/access/security/alerts/dem-moi");
        JsonNode alertsNode = gateway.get(user, "/api/v1/access/security/alerts?trangThai=MOI&size=3");
        JsonNode incidentsNode = gateway.get(user, "/api/v1/access/security/incidents");
        List<JsonNode> alerts = items(alertsNode);
        List<JsonNode> incidents = items(incidentsNode).stream()
                .filter(i -> Set.of("OPEN", "INVESTIGATING").contains(i.path("status").asText().toUpperCase(Locale.ROOT)))
                .toList();
        long total = countNode.path("soLuong").asLong(alerts.size());
        StringBuilder out = new StringBuilder("Hiện có ").append(total).append(" cảnh báo mới chưa xử lý và ")
                .append(incidents.size()).append(" sự cố đang mở/được xử lý trong danh sách 100 sự cố gần nhất.");
        List<String> samples = new ArrayList<>();
        alerts.stream().limit(3).forEach(a -> samples.add(a.path("moTa").asText(a.path("loai").asText("Cảnh báo an ninh"))));
        incidents.stream().limit(3).forEach(i -> samples.add(i.path("title").asText("Sự cố an ninh")));
        if (!samples.isEmpty()) out.append("\nMột số mục: ").append(String.join("; ", samples)).append('.');
        return out.toString();
    }

    private String plateHistory(String question, RequestUser user) {
        Matcher matcher = PLATE.matcher(question);
        if (!matcher.find()) return "Bạn gửi giúp mình biển số xe cần tra cứu (ví dụ 51A-12345).";
        String plate = matcher.group().replaceAll("[\\s.\\-]", "").toUpperCase(Locale.ROOT);
        LocalDate today = LocalDate.now(VN);
        JsonNode events = gateway.get(user, GatewayClient.uri("/api/v1/access/security/access-events",
                "query", plate, "from", today.atStartOfDay(VN).toInstant().toString(),
                "to", today.plusDays(1).atStartOfDay(VN).toInstant().toString()));
        List<JsonNode> rows = items(events);
        if (rows.isEmpty()) return "Hôm nay chưa tìm thấy lượt ra/vào nào của biển số " + matcher.group() + ".";
        return "Lượt ra/vào hôm nay của biển số " + matcher.group() + ":\n" + rows.stream().limit(8)
                .map(e -> "- " + DATE_TIME.format(instant(e.path("occurredAt").asText())) + " · "
                        + direction(e.path("direction").asText()) + " · " + e.path("decision").asText("chưa rõ kết quả")
                        + (e.path("gate").isMissingNode() || e.path("gate").isNull() ? "" : " · " + e.path("gate").asText()))
                .reduce((a, b) -> a + "\n" + b).orElse("");
    }

    private String unpaidHomes(RequestUser user) {
        JsonNode response = gateway.get(user, "/api/v1/billing/invoices?status=UNPAID,OVERDUE&size=200");
        Map<String, Long> debtByHome = new LinkedHashMap<>();
        for (JsonNode invoice : items(response)) {
            long paid = 0;
            for (JsonNode payment : invoice.path("payments")) {
                if ("SUCCEEDED".equalsIgnoreCase(payment.path("status").asText())) paid += payment.path("amount").asLong();
            }
            debtByHome.merge(invoice.path("apartmentCode").asText("Chưa rõ căn"),
                    Math.max(0, invoice.path("totalAmount").asLong() - paid), Long::sum);
        }
        if (debtByHome.isEmpty()) return "Hiện không có hóa đơn chưa thanh toán hoặc quá hạn trong dữ liệu trả về.";
        return "Có " + debtByHome.size() + " căn còn khoản phải thu:\n" + debtByHome.entrySet().stream().limit(10)
                .map(e -> "- " + e.getKey() + ": " + money(e.getValue()) + " đ")
                .reduce((a, b) -> a + "\n" + b).orElse("");
    }

    private String overdueRequests(RequestUser user) {
        JsonNode response = gateway.get(user, "/api/v1/residence/resident/admin/requests");
        List<JsonNode> overdue = items(response).stream().filter(r -> r.path("overdue").asBoolean()).toList();
        if (overdue.isEmpty()) return "Hiện không có yêu cầu quá hạn trong danh sách quản lý.";
        return "Có " + overdue.size() + " yêu cầu quá hạn:\n" + overdue.stream().limit(8)
                .map(r -> "- " + r.path("title").asText("Yêu cầu") + " · căn "
                        + r.path("apartmentCode").asText("chưa rõ") + " · hạn "
                        + r.path("dueAt").asText("chưa có hạn"))
                .reduce((a, b) -> a + "\n" + b).orElse("");
    }

    private String expiringLeases(RequestUser user) {
        JsonNode response = gateway.get(user, "/api/v1/residence/leases?expiringWithinDays=30");
        List<JsonNode> leases = items(response);
        if (leases.isEmpty()) return "Không có hợp đồng đang hoạt động sắp hết hạn trong 30 ngày tới.";
        return "Có " + leases.size() + " hợp đồng sắp hết hạn trong 30 ngày:\n" + leases.stream().limit(8)
                .map(l -> "- Căn " + l.path("apartmentCode").asText("chưa rõ") + " · "
                        + l.path("tenantName").asText("chưa rõ người thuê") + " · hết hạn "
                        + l.path("endDate").asText("chưa rõ ngày"))
                .reduce((a, b) -> a + "\n" + b).orElse("");
    }

    private String lockedUsers(RequestUser user) {
        // "Bi khoa" = enabled=false (nut Khoa o Quan ly tai khoan). Identity khong khoa tam theo so lan
        // dang nhap sai, va /identity/users cung khong tra lockedUntil.
        JsonNode response = gateway.get(user, "/api/v1/identity/users?size=200");
        List<JsonNode> locked = items(response).stream()
                .filter(u -> u.has("enabled") && !u.path("enabled").asBoolean()).toList();
        if (locked.isEmpty()) return "Hiện không có tài khoản nào bị khóa.";
        return "Có " + locked.size() + " tài khoản đang bị khóa:\n" + locked.stream().limit(8)
                .map(u -> "- " + u.path("username").asText("(không tên)") + " · "
                        + u.path("fullName").asText("chưa rõ") + " · " + vaiTro(u))
                .reduce((a, b) -> a + "\n" + b).orElse("");
    }

    private static String vaiTro(JsonNode u) {
        List<String> ds = new ArrayList<>();
        u.path("roles").forEach(r -> ds.add(r.asText()));
        return ds.isEmpty() ? "chưa có vai trò" : String.join(", ", ds);
    }

    private String previousDayDeletions(RequestUser user) {
        LocalDate today = LocalDate.now(VN);
        LocalDate yesterday = today.minusDays(1);
        var from = yesterday.atStartOfDay(VN).toOffsetDateTime().toString();
        var to = today.atStartOfDay(VN).toOffsetDateTime().minusNanos(1).toString();
        JsonNode response = gateway.get(user, GatewayClient.uri("/api/v1/audit", "from", from, "to", to,
                "action", "Xóa cư dân", "status", "success", "page", "0", "size", "50"));
        List<JsonNode> entries = items(response);
        if (entries.isEmpty()) return "Hôm qua không tìm thấy bản ghi audit nào có hành động ‘Xóa cư dân’.";
        return "Hôm qua có " + response.path("total").asLong(entries.size()) + " bản ghi xóa cư dân:\n"
                + entries.stream().limit(8).map(e -> "- " + e.path("username").asText("không rõ tài khoản")
                        + " · " + DATE_TIME.format(instant(e.path("at").asText())) + " · "
                        + e.path("action").asText("Xóa cư dân"))
                .reduce((a, b) -> a + "\n" + b).orElse("");
    }

    static boolean nhieuY(String question) {
        if (question == null) return false;
        return NGAT_Y.splitAsStream(question).filter(y -> !y.isBlank()).count() > 1;
    }

    private static String intent(String q) {
        if ((q.contains("bien so") || PLATE.matcher(q).find()) && (q.contains("tra") || PLATE.matcher(q).find())) return "SECURITY_PLATE";
        if ((q.contains("canh bao") || q.contains("su co")) && (q.contains("chua xu ly") || q.contains("nao") || q.contains("su co"))) return "SECURITY_ALERTS";
        if (q.contains("hom nay") && (q.contains("luot vao") || q.contains("luot ra vao"))) return "SECURITY_TODAY";
        if (q.contains("ho boi") && (q.contains("gio") || q.contains("mo cua"))) return "RESIDENT_POOL";
        if (q.contains("dang ky khach") && !q.contains("khach nao")
                && (q.contains("cho toi") || q.contains("toi nay") || q.matches(".*\\b\\d{1,2}h\\b.*"))) {
            return "RESIDENT_GUEST_CLARIFICATION";
        }
        if ((q.contains("khach nao") || q.contains("dang ky nhung khach"))
                && (q.contains("toi") || q.contains("da dang ky"))) return "RESIDENT_GUESTS";
        if ((q.contains("con no") || q.contains("no bao nhieu")) && (q.contains("thang nay") || q.contains("ky nay"))) return "RESIDENT_DEBT";
        if (q.contains("can nao") && (q.contains("no phi") || q.contains("chua thanh toan"))) return "MANAGER_UNPAID";
        if (q.contains("yeu cau") && q.contains("qua han")) return "MANAGER_REQUESTS";
        if (q.contains("hop dong") && (q.contains("sap het han") || q.contains("het han"))) return "MANAGER_LEASES";
        // Chi bat cau HOI "tai khoan nao bi khoa"; lenh "khoa/mo khoa tai khoan X" phai toi LLM de soan the.
        if (q.contains("tai khoan") && q.contains("bi khoa") && !q.contains("mo khoa")) return "ADMIN_LOCKED";
        if (q.contains("hom qua") && q.contains("xoa cu dan")) return "ADMIN_AUDIT";
        return null;
    }

    private static String normalize(String value) {
        String vietnamese = value == null ? "" : value.replace('đ', 'd').replace('Đ', 'D');
        return Normalizer.normalize(vietnamese, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim();
    }

    private static List<JsonNode> items(JsonNode node) {
        JsonNode array = node != null && node.isArray() ? node : node == null ? null : node.path("items");
        if ((array == null || !array.isArray()) && node != null) array = node.path("page").path("items");
        if (array == null || !array.isArray()) return List.of();
        List<JsonNode> result = new ArrayList<>();
        array.forEach(result::add);
        return result;
    }

    private static Instant instant(String value) {
        try { return Instant.parse(value); }
        catch (RuntimeException ignored) { return java.time.OffsetDateTime.parse(value).toInstant(); }
    }

    private static String money(long value) {
        return java.text.NumberFormat.getIntegerInstance(Locale.forLanguageTag("vi-VN")).format(value);
    }

    private static String direction(String value) {
        return switch (value.toUpperCase(Locale.ROOT)) { case "IN" -> "vào"; case "OUT" -> "ra"; default -> value; };
    }

    public record Answer(String toolName, String argsJson, String reply, String status, boolean refused) { }
}
