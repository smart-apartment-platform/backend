package vn.edu.srp.agent.tools;

import static vn.edu.srp.agent.tools.ResidentTools.blank;
import static vn.edu.srp.agent.tools.ToolSupport.run;
import static vn.edu.srp.agent.tools.ToolSupport.turn;

import java.net.URI;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;
import vn.edu.srp.agent.gateway.GatewayClient;

@Component
public class ManagerTools {

    private final GatewayClient gw;
    private final ObjectMapper om = new ObjectMapper();

    public ManagerTools(GatewayClient gw) { this.gw = gw; }

    @Tool(name = "can_ho_chua_thanh_toan", description = "Các hóa đơn chưa thanh toán và quá hạn (căn hộ, kỳ, hạn, số tiền VND) để biết căn nào còn nợ phí.")
    public String canHoChuaThanhToan(ToolContext ctx) {
        return run(ctx, "can_ho_chua_thanh_toan", "{}",
                () -> gw.get(turn(ctx).user(), "/api/v1/billing/invoices?status=UNPAID,OVERDUE&size=200"));
    }

    @Tool(name = "doanh_thu", description = "Tổng hợp thu phí: tổng phát hành, đã thu, còn nợ, số hóa đơn theo trạng thái. Có thể lọc theo một kỳ YYYY-MM.")
    public String doanhThu(@ToolParam(description = "Kỳ YYYY-MM, vd 2026-10; để trống = toàn thời gian", required = false) String period, ToolContext ctx) {
        URI uri = GatewayClient.uri("/api/v1/billing/invoices/summary", "period", blank(period));
        return run(ctx, "doanh_thu", uri.toString(), () -> gw.get(turn(ctx).user(), uri));
    }

    @Tool(name = "yeu_cau_dang_mo", description = "Yêu cầu dịch vụ của cư dân kèm người phụ trách, mức ưu tiên, hạn xử lý và cờ quá hạn.")
    public String yeuCauDangMo(ToolContext ctx) {
        return run(ctx, "yeu_cau_dang_mo", "{}", () -> gw.get(turn(ctx).user(), "/api/v1/residence/resident/admin/requests"));
    }

    @Tool(name = "danh_sach_nhan_vien", description = "Danh sách nhân viên (ban quản lý, bảo vệ) để phân công việc: id, tên, vai trò.")
    public String danhSachNhanVien(ToolContext ctx) {
        return run(ctx, "danh_sach_nhan_vien", "{}", () -> gw.get(turn(ctx).user(), "/api/v1/identity/staff"));
    }

    @Tool(name = "viec_cho_duyet", description = "Việc đang chờ ban quản lý duyệt: khách chờ duyệt, đặt tiện ích, đề nghị đổi thông tin, phương tiện.")
    public String viecChoDuyet(ToolContext ctx) {
        return run(ctx, "viec_cho_duyet", "{}", () -> {
            var u = turn(ctx).user();
            var o = om.createObjectNode();
            o.set("khachChoDuyet", gw.get(u, "/api/v1/residence/visitors?status=CHO_DUYET&size=50"));
            // Hai API nay tra moi trang thai (khong co tham so loc): chi giu PENDING cho LLM.
            o.set("datTienIch", choDuyet(gw.get(u, "/api/v1/residence/resident/admin/bookings")));
            o.set("doiThongTin", gw.get(u, "/api/v1/residence/resident/admin/change-requests?status=PENDING"));
            o.set("phuongTien", choDuyet(gw.get(u, "/api/v1/residence/resident/admin/vehicles")));
            return o;
        });
    }

    private ArrayNode choDuyet(JsonNode list) {
        ArrayNode out = om.createArrayNode();
        if (list != null && list.isArray()) {
            for (JsonNode n : list) if ("PENDING".equals(n.path("status").asText())) out.add(n);
        }
        return out;
    }

    @Tool(name = "hop_dong_sap_het_han", description = "Hợp đồng thuê đang hiệu lực sắp hết hạn trong số ngày cho trước.")
    public String hopDongSapHetHan(@ToolParam(description = "Số ngày tới, mặc định 30", required = false) Integer days, ToolContext ctx) {
        int d = days == null || days <= 0 ? 30 : days;
        return run(ctx, "hop_dong_sap_het_han", "{\"days\":" + d + "}",
                () -> gw.get(turn(ctx).user(), "/api/v1/residence/leases?expiringWithinDays=" + d));
    }
}
