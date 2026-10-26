package vn.edu.srp.agent.tools;

import static vn.edu.srp.agent.tools.ResidentTools.blank;
import static vn.edu.srp.agent.tools.ToolSupport.run;
import static vn.edu.srp.agent.tools.ToolSupport.turn;

import java.util.Optional;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;
import vn.edu.srp.agent.gateway.GatewayClient;

@Component
public class SecurityTools {

    private final GatewayClient gw;
    private final ObjectMapper om = new ObjectMapper();

    public SecurityTools(GatewayClient gw) { this.gw = gw; }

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
        String path = UriComponentsBuilder.fromPath("/api/v1/access/security/access-events")
                .queryParamIfPresent("query", Optional.ofNullable(blank(query)))
                .queryParamIfPresent("from", Optional.ofNullable(blank(from)))
                .queryParamIfPresent("to", Optional.ofNullable(blank(to)))
                .queryParamIfPresent("direction", Optional.ofNullable(blank(direction)))
                .build().toUriString();
        return run(ctx, "lich_su_ra_vao", path, () -> gw.get(turn(ctx).user(), path));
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
        String path = UriComponentsBuilder.fromPath("/api/v1/residence/visitors")
                .queryParamIfPresent("apartmentCode", Optional.ofNullable(blank(apartmentCode)))
                .queryParamIfPresent("from", Optional.ofNullable(blank(from)))
                .queryParamIfPresent("to", Optional.ofNullable(blank(to)))
                .queryParam("size", 50).build().toUriString();
        return run(ctx, "khach_theo_can", path, () -> gw.get(turn(ctx).user(), path));
    }

    @Tool(name = "don_hang_cho_giao", description = "Đơn hàng/bưu kiện đang chờ cư dân lấy hoặc đã yêu cầu mang lên.")
    public String donHangChoGiao(ToolContext ctx) {
        return run(ctx, "don_hang_cho_giao", "{}",
                () -> gw.get(turn(ctx).user(), "/api/v1/residence/parcels?status=WAITING&status=REQUESTED&size=50"));
    }

    @Tool(name = "tra_cuu_cu_dan", description = "Tra cứu cư dân hoặc phương tiện theo tên, số điện thoại, mã căn hoặc biển số.")
    public String traCuuCuDan(@ToolParam(description = "Từ khóa tra cứu") String query, ToolContext ctx) {
        String q = UriComponentsBuilder.fromPath("").queryParam("query", query).build().toUriString();
        return run(ctx, "tra_cuu_cu_dan", q, () -> {
            var u = turn(ctx).user();
            var o = om.createObjectNode();
            o.set("cuDan", gw.get(u, "/api/v1/access/security/residents" + q));
            o.set("phuongTien", gw.get(u, "/api/v1/access/security/vehicles" + q));
            return o;
        });
    }
}
