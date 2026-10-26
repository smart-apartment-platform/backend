package vn.edu.srp.agent.tools;

import static vn.edu.srp.agent.tools.ToolSupport.run;
import static vn.edu.srp.agent.tools.ToolSupport.turn;

import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;
import vn.edu.srp.agent.gateway.GatewayClient;

@Component
public class ResidentTools {

    private final GatewayClient gw;

    public ResidentTools(GatewayClient gw) { this.gw = gw; }

    @Tool(name = "hoa_don_cua_toi", description = "Hóa đơn phí của căn hộ người đang hỏi: tổng còn phải trả, từng hóa đơn (kỳ, hạn, trạng thái, số tiền VND, chi tiết điện nước).")
    public String hoaDonCuaToi(@ToolParam(description = "Lọc trạng thái: UNPAID, OVERDUE, PAID, PROCESSING; để trống = tất cả", required = false) String status, ToolContext ctx) {
        String path = UriComponentsBuilder.fromPath("/api/v1/billing/invoices/toi")
                .queryParamIfPresent("status", java.util.Optional.ofNullable(blank(status)))
                .queryParam("size", 20).build().toUriString();
        return run(ctx, "hoa_don_cua_toi", "{\"status\":\"" + status + "\"}", () -> gw.get(turn(ctx).user(), path));
    }

    @Tool(name = "can_ho_cua_toi", description = "Thông tin căn hộ của người đang hỏi: mã căn, diện tích, phí quản lý, thành viên hộ, phương tiện đã đăng ký.")
    public String canHoCuaToi(ToolContext ctx) {
        return run(ctx, "can_ho_cua_toi", "{}", () -> gw.get(turn(ctx).user(), "/api/v1/residence/resident/apartment"));
    }

    @Tool(name = "khach_cua_toi", description = "Danh sách khách thăm người đang hỏi đã đăng ký (tên, thời gian hiệu lực, trạng thái, qua đêm).")
    public String khachCuaToi(ToolContext ctx) {
        return run(ctx, "khach_cua_toi", "{}", () -> gw.get(turn(ctx).user(), "/api/v1/residence/visitors/toi?size=20"));
    }

    @Tool(name = "don_hang_cua_toi", description = "Đơn hàng/bưu kiện của người đang hỏi đang chờ lấy hoặc đã yêu cầu mang lên.")
    public String donHangCuaToi(ToolContext ctx) {
        return run(ctx, "don_hang_cua_toi", "{}",
                () -> gw.get(turn(ctx).user(), "/api/v1/residence/parcels?status=WAITING&status=REQUESTED&size=20"));
    }

    @Tool(name = "yeu_cau_cua_toi", description = "Các yêu cầu sửa chữa/phản ánh người đang hỏi đã gửi và trạng thái xử lý.")
    public String yeuCauCuaToi(ToolContext ctx) {
        return run(ctx, "yeu_cau_cua_toi", "{}", () -> gw.get(turn(ctx).user(), "/api/v1/residence/resident/requests"));
    }

    @Tool(name = "thong_bao_cua_toi", description = "Thông báo ban quản lý gửi cho người đang hỏi (tiêu đề, nội dung, đã đọc chưa).")
    public String thongBaoCuaToi(ToolContext ctx) {
        return run(ctx, "thong_bao_cua_toi", "{}", () -> gw.get(turn(ctx).user(), "/api/v1/residence/resident/notifications"));
    }

    @Tool(name = "lich_bao_tri", description = "Lịch bảo trì, cắt điện, cắt nước sắp tới ảnh hưởng tới căn hộ của người đang hỏi.")
    public String lichBaoTri(ToolContext ctx) {
        return run(ctx, "lich_bao_tri", "{}", () -> gw.get(turn(ctx).user(), "/api/v1/residence/resident/schedules"));
    }

    @Tool(name = "tien_ich", description = "Danh sách tiện ích (giờ mở/đóng cửa, có cần đặt trước) và các lượt đặt của người đang hỏi. Hệ thống không có API khung giờ trống: chỉ dựa vào giờ mở cửa.")
    public String tienIch(ToolContext ctx) {
        return run(ctx, "tien_ich", "{}", () -> {
            var u = turn(ctx).user();
            var o = new com.fasterxml.jackson.databind.ObjectMapper().createObjectNode();
            o.set("tienIch", gw.get(u, "/api/v1/residence/resident/facilities"));
            o.set("luotDatCuaToi", gw.get(u, "/api/v1/residence/resident/bookings"));
            return o;
        });
    }

    public static String blank(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
