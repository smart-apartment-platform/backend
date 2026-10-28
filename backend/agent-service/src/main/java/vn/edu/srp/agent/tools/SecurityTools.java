package vn.edu.srp.agent.tools;

import static vn.edu.srp.agent.tools.ResidentTools.blank;
import static vn.edu.srp.agent.tools.ToolSupport.run;
import static vn.edu.srp.agent.tools.ToolSupport.turn;

import java.net.URI;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Locale;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;
import vn.edu.srp.agent.gateway.GatewayClient;

@Component
public class SecurityTools {

    private final GatewayClient gw;
    private final ObjectMapper om = new ObjectMapper();

    private static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");

    public SecurityTools(GatewayClient gw) { this.gw = gw; }

    /** Dau ngay (00:00 +07:00) cua ngay d, dang ISO-8601. */
    static String dauNgay(LocalDate d) {
        return java.time.format.DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(d.atStartOfDay(VN));
    }

    /** Bo dau cach/cham/gach, in hoa: "51a-123.45" -> "51A12345". */
    static String chuanHoaBienSo(String s) {
        return s == null ? "" : s.replaceAll("[\\s.\\-]", "").toUpperCase(Locale.ROOT);
    }

    @Tool(name = "dang_co_mat", description = "Số lượt vào/ra hôm nay và số khách đang ở trong tòa nhà; với bảo vệ kèm danh sách khách đang ở trong.")
    public String dangCoMat(ToolContext ctx) {
        return run(ctx, "dang_co_mat", "{}", () -> {
            var u = turn(ctx).user();
            var o = om.createObjectNode();
            o.set("homNay", gw.get(u, "/api/v1/access/security/today"));
            if (u.hasRole("SECURITY")) o.set("khachDangOTrong", gw.get(u, "/api/v1/access/security/gate/inside"));
            return o;
        });
    }

    @Tool(name = "lich_su_ra_vao", description = "Lịch sử ra/vào cổng (tối đa 100 lượt mới nhất trong khoảng). Lọc theo tên/mã căn/biển số, khoảng thời gian ISO-8601 và hướng.")
    public String lichSuRaVao(@ToolParam(description = "Từ khóa: tên người, mã căn hoặc biển số", required = false) String query,
                              @ToolParam(description = "Từ thời điểm, ISO-8601 có múi giờ, vd 2026-10-20T00:00:00+07:00", required = false) String from,
                              @ToolParam(description = "Đến thời điểm, ISO-8601 có múi giờ", required = false) String to,
                              @ToolParam(description = "IN (vào) hoặc OUT (ra)", required = false) String direction,
                              ToolContext ctx) {
        URI uri = GatewayClient.uri("/api/v1/access/security/access-events",
                "query", blank(query), "from", blank(from), "to", blank(to), "direction", blank(direction));
        return run(ctx, "lich_su_ra_vao", uri.toString(), () -> gw.get(turn(ctx).user(), uri));
    }

    @Tool(name = "su_kien_an_ninh", description = "Cảnh báo AI tại cổng (mới và đã xử lý) và các sự cố an ninh gần nhất, để phân tích tình hình an ninh.")
    public String suKienAnNinh(ToolContext ctx) {
        return run(ctx, "su_kien_an_ninh", "{}", () -> {
            var u = turn(ctx).user();
            var o = om.createObjectNode();
            o.set("canhBaoMoi", gw.get(u, "/api/v1/access/security/alerts?trangThai=MOI&size=50"));
            o.set("canhBaoDaXuLy", gw.get(u, "/api/v1/access/security/alerts?trangThai=DA_XU_LY&size=50"));
            o.set("suCo", gw.get(u, "/api/v1/access/security/incidents"));
            return o;
        });
    }

    @Tool(name = "khach_theo_can", description = "Khách thăm của một căn hộ (hoặc mọi căn) có hiệu lực trong khoảng thời gian.")
    public String khachTheoCan(@ToolParam(description = "Mã căn hộ, vd C3-210", required = false) String apartmentCode,
                               @ToolParam(description = "Từ thời điểm ISO-8601", required = false) String from,
                               @ToolParam(description = "Đến thời điểm ISO-8601", required = false) String to,
                               ToolContext ctx) {
        URI uri = GatewayClient.uri("/api/v1/residence/visitors",
                "apartmentCode", blank(apartmentCode), "from", blank(from), "to", blank(to), "size", "50");
        return run(ctx, "khach_theo_can", uri.toString(), () -> gw.get(turn(ctx).user(), uri));
    }

    @Tool(name = "don_hang_cho_giao", description = "Đơn hàng/bưu kiện đang chờ cư dân lấy hoặc đã yêu cầu mang lên.")
    public String donHangChoGiao(ToolContext ctx) {
        return run(ctx, "don_hang_cho_giao", "{}",
                () -> gw.get(turn(ctx).user(), "/api/v1/residence/parcels?status=WAITING&status=REQUESTED&size=50"));
    }

    @Tool(name = "tra_cuu_cu_dan", description = "Tra cứu cư dân hoặc phương tiện theo tên, số điện thoại, mã căn hoặc biển số.")
    public String traCuuCuDan(@ToolParam(description = "Từ khóa tra cứu") String query, ToolContext ctx) {
        URI residents = GatewayClient.uri("/api/v1/access/security/residents", "query", query);
        URI vehicles = GatewayClient.uri("/api/v1/access/security/vehicles", "query", query);
        return run(ctx, "tra_cuu_cu_dan", residents.getRawQuery(), () -> {
            var u = turn(ctx).user();
            var o = om.createObjectNode();
            o.set("cuDan", gw.get(u, residents));
            o.set("phuongTien", gw.get(u, vehicles));
            return o;
        });
    }

    @Tool(name = "tra_bien_so", description = "Lượt ra/vào của một biển số xe trong khoảng thời gian (mặc định hôm nay theo giờ Việt Nam): giờ, hướng vào/ra, cho phép hay từ chối, ghi chú.")
    public String traBienSo(@ToolParam(description = "Biển số xe, vd 51A-123.45 (có hoặc không dấu cách, chấm, gạch)") String bienSo,
                            @ToolParam(description = "Từ thời điểm ISO-8601 có múi giờ; bỏ trống = đầu ngày hôm nay", required = false) String from,
                            @ToolParam(description = "Đến thời điểm ISO-8601 có múi giờ; bỏ trống = hết ngày hôm nay", required = false) String to,
                            ToolContext ctx) {
        String plate = chuanHoaBienSo(bienSo);
        if (plate == null || plate.isBlank())
            return "{\"thieuThongTin\":\"Cần biển số xe để tra lượt ra/vào. Hãy hỏi người dùng biển số.\"}";
        LocalDate today = LocalDate.now(VN);
        URI uri = GatewayClient.uri("/api/v1/access/security/access-events",
                "query", plate,
                "from", blank(from) == null ? dauNgay(today) : blank(from),
                "to", blank(to) == null ? dauNgay(today.plusDays(1)) : blank(to));
        return run(ctx, "tra_bien_so", uri.toString(), () -> gw.get(turn(ctx).user(), uri));
    }

    @Tool(name = "luot_bi_tu_choi", description = "Các lượt ra/vào bị từ chối (người lạ, mặt không khớp, biển số lạ, mã hết hạn...) trong khoảng thời gian, mặc định hôm nay theo giờ Việt Nam. Có thể lọc theo phương thức nhận diện.")
    public String luotBiTuChoi(@ToolParam(description = "Từ thời điểm ISO-8601 có múi giờ; bỏ trống = đầu ngày hôm nay", required = false) String from,
                               @ToolParam(description = "Đến thời điểm ISO-8601 có múi giờ; bỏ trống = hết ngày hôm nay", required = false) String to,
                               @ToolParam(description = "Phương thức: FACE_SCAN (khuôn mặt), GATE_SCAN (mã khách), MANUAL_OPEN (mở cửa tay)...", required = false) String method,
                               ToolContext ctx) {
        LocalDate today = LocalDate.now(VN);
        URI uri = GatewayClient.uri("/api/v1/access/security/access-events",
                "decision", "DENIED",
                "from", blank(from) == null ? dauNgay(today) : blank(from),
                "to", blank(to) == null ? dauNgay(today.plusDays(1)) : blank(to),
                "method", blank(method) == null ? null : blank(method).toUpperCase(Locale.ROOT));
        return run(ctx, "luot_bi_tu_choi", uri.toString(), () -> gw.get(turn(ctx).user(), uri));
    }
}
