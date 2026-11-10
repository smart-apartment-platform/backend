package vn.edu.srp.agent.tools;

import static vn.edu.srp.agent.tools.ResidentTools.blank;
import static vn.edu.srp.agent.tools.ToolSupport.run;
import static vn.edu.srp.agent.tools.ToolSupport.turn;

import java.net.URI;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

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

    private static final String PATROL = "/api/v1/access/security/patrol/admin";
    private static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");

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

    @Tool(name = "cau_hinh_tuan_tra", description = "Khu vực tuần tra (số điểm kiểm tra) và các ca trực (giờ, qua đêm, đang dùng) — để biết tên/id khi phân công ca.")
    public String cauHinhTuanTra(ToolContext ctx) {
        return run(ctx, "cau_hinh_tuan_tra", "{}", () -> {
            var u = turn(ctx).user();
            var o = om.createObjectNode();
            o.set("khuVuc", gw.get(u, PATROL + "/zones"));
            o.set("caTruc", gw.get(u, PATROL + "/shifts"));
            return o;
        });
    }

    @Tool(name = "lich_truc", description = "Lịch phân công bảo vệ trực theo ngày (ngày, ca, khu vực, bảo vệ, id lượt). Mặc định từ hôm nay tới 6 ngày sau; tối đa 31 ngày.")
    public String lichTruc(@ToolParam(description = "Từ ngày YYYY-MM-DD; để trống = hôm nay", required = false) String tuNgay,
                           @ToolParam(description = "Đến ngày YYYY-MM-DD; để trống = từ ngày + 6", required = false) String denNgay,
                           ToolContext ctx) {
        LocalDate[] k = khoang(tuNgay, denNgay, 6, ctx);
        String path = PATROL + "/assignments?from=" + k[0] + "&to=" + k[1];
        return run(ctx, "lich_truc", path, () -> gw.get(turn(ctx).user(), path));
    }

    @Tool(name = "bao_cao_tuan_tra", description = "Báo cáo tuần tra: tổng hợp số điểm đã kiểm/bỏ sót/có vấn đề theo ca, khu, bảo vệ. Mặc định 7 ngày gần nhất; tối đa 31 ngày.")
    public String baoCaoTuanTra(@ToolParam(description = "Từ ngày YYYY-MM-DD; để trống = 6 ngày trước", required = false) String tuNgay,
                                @ToolParam(description = "Đến ngày YYYY-MM-DD; để trống = hôm nay", required = false) String denNgay,
                                ToolContext ctx) {
        LocalDate homNay = homNay(ctx);
        LocalDate[] k = blank(tuNgay) == null && blank(denNgay) == null
                ? new LocalDate[] {homNay.minusDays(6), homNay} : khoang(tuNgay, denNgay, 6, ctx);
        String path = "/api/v1/access/security/patrol/reports?from=" + k[0] + "&to=" + k[1];
        return run(ctx, "bao_cao_tuan_tra", path, () -> gw.get(turn(ctx).user(), path));
    }

    private static LocalDate homNay(ToolContext ctx) {
        return Instant.ofEpochMilli(turn(ctx).startedAt()).atZone(VN).toLocalDate();
    }

    /** [tu, den] tu tham so; sai dinh dang thi ve mac dinh; den - tu bi chan o 30 ngay. */
    private static LocalDate[] khoang(String tu, String den, int macDinh, ToolContext ctx) {
        LocalDate a = ngay(tu), b = ngay(den);
        if (a == null) a = b != null ? b.minusDays(macDinh) : homNay(ctx);
        if (b == null || b.isBefore(a)) b = a.plusDays(macDinh);
        if (b.isAfter(a.plusDays(30))) b = a.plusDays(30);
        return new LocalDate[] {a, b};
    }

    private static LocalDate ngay(String s) {
        try { return blank(s) == null ? null : LocalDate.parse(s.trim()); } catch (Exception e) { return null; }
    }

    @Tool(name = "hop_dong_sap_het_han", description = "Hợp đồng thuê đang hiệu lực sắp hết hạn trong số ngày cho trước.")
    public String hopDongSapHetHan(@ToolParam(description = "Số ngày tới, mặc định 30", required = false) Integer days, ToolContext ctx) {
        int d = days == null || days <= 0 ? 30 : days;
        return run(ctx, "hop_dong_sap_het_han", "{\"days\":" + d + "}",
                () -> gw.get(turn(ctx).user(), "/api/v1/residence/leases?expiringWithinDays=" + d));
    }
}
