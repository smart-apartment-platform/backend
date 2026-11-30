package vn.edu.srp.agent.tools;

import static vn.edu.srp.agent.tools.ResidentTools.blank;
import static vn.edu.srp.agent.tools.ToolSupport.run;
import static vn.edu.srp.agent.tools.ToolSupport.turn;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;
import vn.edu.srp.agent.client.GatewayClient;
import vn.edu.srp.agent.dto.ActionCard;
import vn.edu.srp.agent.service.ActionService;
import vn.edu.srp.agent.entity.PendingAction;
import vn.edu.srp.agent.repository.PendingActionStore;

/**
 * Tool GHI: KHONG goi API. Kiem tham so, soan PendingAction (method/path do code quy dinh) va
 * tra the xac nhan; nguoi dung bam "Xac nhan" thi ActionService moi goi API that.
 */
@Component
public class WriteTools {

    /** Gioi han do dai theo dich vu dich (DTO @Size / cot VARCHAR); cot TEXT khong gioi han thi chot 2000 cho the doc duoc. */
    static final int TIEU_DE_YEU_CAU = 200, CHI_TIET_YEU_CAU = 2000;      // residence: service_request.title VARCHAR(200), detail TEXT
    static final int TIEU_DE_SU_CO = 180, VI_TRI_SU_CO = 180, MO_TA_SU_CO = 2000; // access: CreateIncidentRequest @Size
    static final int TIEU_DE_THONG_BAO = 200, NOI_DUNG_THONG_BAO = 2000; // residence: resident_notification.title VARCHAR(200), content TEXT
    static final DateTimeFormatter GIO = DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy").withZone(ZoneId.of("Asia/Ho_Chi_Minh"));
    private final PendingActionStore store;
    private final ObjectMapper om = new ObjectMapper();

    private final GatewayClient gw;

    public WriteTools(PendingActionStore store, GatewayClient gw) { this.store = store; this.gw = gw; }

    /** Tim phan tu trong mang JSON theo id (so sanh UUID chuan hoa). */
    static JsonNode findById(JsonNode list, UUID id) {
        if (list != null && list.isArray()) {
            for (JsonNode n : list) if (id.toString().equalsIgnoreCase(n.path("id").asText())) return n;
        }
        return null;
    }

    @Tool(name = "soan_dang_ky_khach", description = "Soạn đăng ký khách thăm cho căn hộ của người đang hỏi. Chỉ tạo thẻ chờ xác nhận, chưa đăng ký thật.")
    public String soanDangKyKhach(@ToolParam(description = "Họ tên khách (bắt buộc)") String fullName,
                                  @ToolParam(description = "Số điện thoại khách", required = false) String phone,
                                  @ToolParam(description = "Bắt đầu, ISO-8601 có múi giờ") String validFrom,
                                  @ToolParam(description = "Kết thúc, ISO-8601 có múi giờ") String validTo,
                                  @ToolParam(description = "Biển số xe của khách", required = false) String plateNumber,
                                  ToolContext ctx) {
        return run(ctx, "soan_dang_ky_khach", fullName + "|" + validFrom + "|" + validTo, () -> {
            if (blank(fullName) == null) return thieu("Thiếu họ tên khách. Hãy hỏi lại người dùng.");
            Instant tu = parse(validFrom), den = parse(validTo);
            if (tu == null || den == null || !den.isAfter(tu)) return thieu("Thiếu hoặc sai thời gian đến/đi của khách. Hãy hỏi lại.");
            ObjectNode body = om.createObjectNode().put("fullName", fullName.trim())
                    .put("validFrom", tu.toString()).put("validTo", den.toString());
            if (blank(phone) != null) body.put("phone", phone.trim());
            if (blank(plateNumber) != null) body.put("plateNumber", plateNumber.trim());
            List<String> dong = new ArrayList<>(List.of("Khách: " + fullName.trim(), "Từ " + GIO.format(tu) + " đến " + GIO.format(den)));
            if (blank(phone) != null) dong.add("SĐT: " + phone.trim());
            if (blank(plateNumber) != null) dong.add("Biển số: " + plateNumber.trim());
            return the(ctx, "soan_dang_ky_khach", "POST", "/api/v1/residence/visitors", body, "Đăng ký khách thăm", dong);
        });
    }

    @Tool(name = "soan_yeu_cau_sua_chua", description = "Soạn yêu cầu sửa chữa/phản ánh gửi ban quản lý. Chỉ tạo thẻ chờ xác nhận.")
    public String soanYeuCauSuaChua(@ToolParam(description = "Tiêu đề ngắn") String title,
                                    @ToolParam(description = "Một trong DIEN, NUOC, THIET_BI, THANG_MAY, TIENG_ON, VE_SINH, AN_NINH, KHAC") String category,
                                    @ToolParam(description = "Mô tả chi tiết", required = false) String detail,
                                    ToolContext ctx) {
        return run(ctx, "soan_yeu_cau_sua_chua", title + "|" + category, () -> {
            if (blank(title) == null) return thieu("Thiếu tiêu đề yêu cầu.");
            String dai = dauTien(quaDai("Tiêu đề", title, TIEU_DE_YEU_CAU), quaDai("Chi tiết", detail, CHI_TIET_YEU_CAU));
            if (dai != null) return thieu(dai);
            String cat = category == null ? "KHAC" : category.trim().toUpperCase();
            if (!List.of("DIEN", "NUOC", "THIET_BI", "THANG_MAY", "TIENG_ON", "VE_SINH", "AN_NINH", "KHAC").contains(cat)) cat = "KHAC";
            ObjectNode body = om.createObjectNode().put("title", title.trim()).put("category", cat);
            if (blank(detail) != null) body.put("detail", detail.trim());
            return the(ctx, "soan_yeu_cau_sua_chua", "POST", "/api/v1/residence/resident/requests", body,
                    "Gửi yêu cầu sửa chữa", blank(detail) == null
                            ? List.of("Tiêu đề: " + title.trim(), "Loại: " + cat)
                            : List.of("Tiêu đề: " + title.trim(), "Loại: " + cat, "Chi tiết: " + detail.trim()));
        });
    }

    @Tool(name = "soan_dat_tien_ich", description = "Soạn đặt một tiện ích (id lấy từ tool tien_ich) vào ngày và khung giờ trong giờ mở cửa. Chỉ tạo thẻ chờ xác nhận.")
    public String soanDatTienIch(@ToolParam(description = "facilityId (UUID) lấy từ tool tien_ich") String facilityId,
                                 @ToolParam(description = "Ngày YYYY-MM-DD") String date,
                                 @ToolParam(description = "Giờ bắt đầu HH:mm") String startTime,
                                 @ToolParam(description = "Giờ kết thúc HH:mm") String endTime,
                                 ToolContext ctx) {
        return run(ctx, "soan_dat_tien_ich", facilityId + "|" + date, () -> {
            UUID fid;
            try { fid = UUID.fromString(facilityId); } catch (Exception e) { return thieu("Thiếu mã tiện ích hợp lệ — gọi tool tien_ich trước."); }
            if (blank(date) == null || blank(startTime) == null || blank(endTime) == null) return thieu("Thiếu ngày hoặc giờ đặt.");
            JsonNode f = findById(gw.get(turn(ctx).user(), "/api/v1/residence/resident/facilities"), fid);
            if (f == null || !f.path("active").asBoolean(true)) return thieu("Không tìm thấy tiện ích này trong hệ thống — gọi tool tien_ich để lấy mã đúng.");
            String ten = f.path("name").asText();
            String gioMo = f.hasNonNull("openTime") && f.hasNonNull("closeTime")
                    ? " (mở cửa " + f.path("openTime").asText() + "–" + f.path("closeTime").asText() + ")" : "";
            ObjectNode body = om.createObjectNode().put("date", date.trim()).put("startTime", startTime.trim()).put("endTime", endTime.trim());
            return the(ctx, "soan_dat_tien_ich", "POST", "/api/v1/residence/resident/facilities/" + fid + "/book", body,
                    "Đặt tiện ích", List.of("Tiện ích: " + ten + gioMo, "Ngày " + date.trim() + ", " + startTime.trim() + "–" + endTime.trim()));
        });
    }

    @Tool(name = "soan_su_co", description = "Soạn biên bản sự cố an ninh. Chỉ tạo thẻ chờ xác nhận.")
    public String soanSuCo(@ToolParam(description = "Tiêu đề") String title,
                           @ToolParam(description = "Loại sự cố, vd XAM_NHAP, MAT_TRAT_TU, HONG_THIET_BI, KHAC") String incidentType,
                           @ToolParam(description = "Mức độ: LOW, MEDIUM, HIGH") String severity,
                           @ToolParam(description = "Vị trí") String location,
                           @ToolParam(description = "Mô tả") String description,
                           ToolContext ctx) {
        return run(ctx, "soan_su_co", title, () -> {
            if (blank(title) == null || blank(location) == null || blank(description) == null) return thieu("Thiếu tiêu đề, vị trí hoặc mô tả sự cố.");
            String dai = dauTien(quaDai("Tiêu đề", title, TIEU_DE_SU_CO), quaDai("Vị trí", location, VI_TRI_SU_CO),
                    quaDai("Mô tả", description, MO_TA_SU_CO));
            if (dai != null) return thieu(dai);
            ObjectNode body = om.createObjectNode().put("title", title.trim())
                    .put("incidentType", blank(incidentType) == null ? "KHAC" : incidentType.trim())
                    .put("severity", blank(severity) == null ? "MEDIUM" : severity.trim())
                    .put("location", location.trim()).put("description", description.trim());
            return the(ctx, "soan_su_co", "POST", "/api/v1/access/security/incidents", body, "Tạo sự cố an ninh",
                    List.of(title.trim(), "Loại: " + body.path("incidentType").asText(), "Vị trí: " + location.trim(),
                            "Mức độ: " + body.path("severity").asText(), "Mô tả: " + description.trim()));
        });
    }

    @Tool(name = "soan_thong_bao", description = "Soạn thông báo gửi cư dân: toàn khu (GENERAL) hoặc một căn hộ (PERSONAL + mã căn). Chỉ tạo thẻ chờ xác nhận.")
    public String soanThongBao(@ToolParam(description = "GENERAL hoặc PERSONAL") String audience,
                               @ToolParam(description = "Mã căn hộ khi PERSONAL", required = false) String apartmentCode,
                               @ToolParam(description = "Tiêu đề") String title,
                               @ToolParam(description = "Nội dung") String content,
                               ToolContext ctx) {
        return run(ctx, "soan_thong_bao", audience + "|" + apartmentCode, () -> {
            String aud = "PERSONAL".equalsIgnoreCase(audience) ? "PERSONAL" : "GENERAL";
            if (aud.equals("PERSONAL") && blank(apartmentCode) == null) return thieu("Thiếu mã căn hộ nhận thông báo.");
            if (blank(title) == null || blank(content) == null) return thieu("Thiếu tiêu đề hoặc nội dung thông báo.");
            String dai = dauTien(quaDai("Tiêu đề", title, TIEU_DE_THONG_BAO), quaDai("Nội dung", content, NOI_DUNG_THONG_BAO));
            if (dai != null) return thieu(dai);
            ObjectNode body = om.createObjectNode().put("audience", aud).put("title", title.trim()).put("content", content.trim());
            if (aud.equals("PERSONAL")) body.put("apartmentCode", apartmentCode.trim());
            return the(ctx, "soan_thong_bao", "POST", "/api/v1/residence/resident/admin/notifications", body, "Gửi thông báo cư dân",
                    List.of("Gửi tới: " + (aud.equals("GENERAL") ? "toàn khu" : "căn " + apartmentCode.trim()), "Tiêu đề: " + title.trim(), "Nội dung: " + content.trim()));
        });
    }

    @Tool(name = "soan_phan_cong", description = "Soạn phân công một yêu cầu dịch vụ (id từ yeu_cau_dang_mo) cho nhân viên (id từ danh_sach_nhan_vien). Chỉ tạo thẻ chờ xác nhận.")
    public String soanPhanCong(@ToolParam(description = "id yêu cầu") String requestId,
                               @ToolParam(description = "id nhân viên") String assigneeId,
                               @ToolParam(description = "LOW, NORMAL, HIGH, URGENT", required = false) String priority,
                               @ToolParam(description = "Hạn xử lý ISO-8601", required = false) String dueAt,
                               ToolContext ctx) {
        return run(ctx, "soan_phan_cong", requestId + "|" + assigneeId, () -> {
            UUID rid, aid;
            try { rid = UUID.fromString(requestId); aid = UUID.fromString(assigneeId); } catch (Exception e) { return thieu("Thiếu id yêu cầu hoặc id nhân viên hợp lệ."); }
            var u = turn(ctx).user();
            JsonNode nv = findById(gw.get(u, "/api/v1/identity/staff"), aid);
            if (nv == null || blank(nv.path("fullName").asText(null)) == null) return thieu("Không tìm thấy nhân viên này — gọi tool danh_sach_nhan_vien để lấy id đúng.");
            JsonNode yc = findById(gw.get(u, "/api/v1/residence/resident/admin/requests"), rid);
            if (yc == null) return thieu("Không tìm thấy yêu cầu này — gọi tool yeu_cau_dang_mo để lấy id đúng.");
            String assigneeName = nv.path("fullName").asText();
            ObjectNode body = om.createObjectNode().put("assigneeId", aid.toString()).put("assigneeName", assigneeName)
                    .put("priority", blank(priority) == null ? "NORMAL" : priority.trim().toUpperCase());
            Instant han = parse(dueAt);
            if (han != null) body.put("dueAt", han.toString());
            return the(ctx, "soan_phan_cong", "PATCH", "/api/v1/residence/resident/admin/requests/" + rid + "/assignment", body,
                    "Phân công yêu cầu", List.of("Yêu cầu: " + yc.path("title").asText() + " (căn " + yc.path("apartmentCode").asText("?") + ")", "Người phụ trách: " + assigneeName, "Ưu tiên: " + body.path("priority").asText(),
                            "Hạn xử lý: " + (han == null ? "không đặt" : GIO.format(han))));
        });
    }

    /**
     * The xac nhan hien NGUYEN VAN noi dung se gui (khong cat), nen van ban vuot gioi han cua dich vu
     * dich bi tu choi ngay o day thay vi de the bi tieu roi moi loi.
     */
    static String quaDai(String ten, String v, int max) {
        if (v == null || v.trim().length() <= max) return null;
        return ten + " dài " + v.trim().length() + " ký tự, vượt giới hạn " + max
                + " ký tự của hệ thống. Hãy rút gọn (hỏi lại người dùng nếu cần) rồi soạn lại.";
    }

    static String dauTien(String... loi) {
        for (String l : loi) if (l != null) return l;
        return null;
    }

    private Object the(ToolContext ctx, String tool, String method, String path, ObjectNode body, String tieuDe, List<String> dong) {
        return taoThe(store, ctx, tool, method, path, body, tieuDe, dong, null);
    }

    /** Luu PendingAction va gan the vao luot; {@code loat} khac null = the gom nhieu lenh goi. */
    static Object taoThe(PendingActionStore store, ToolContext ctx, String tool, String method, String path, JsonNode body,
                         String tieuDe, List<String> dong, List<PendingAction.Goi> loat) {
        TurnContext t = turn(ctx);
        if (t.isCancelled()) return thieu("Lượt hỏi đã hết thời gian, chưa soạn thẻ.");
        var a = new PendingAction(UUID.randomUUID().toString(), t.user().userId(), t.conversationId(), tool, method, path, body,
                tieuDe, dong, Instant.now(), loat);
        ActionCard card = store.save(a, t.startedAt());
        t.cards().add(card);
        return new ObjectMapper().createObjectNode().put("trangThai", "Đã soạn " + tieuDe.toLowerCase() + ", đang chờ người dùng bấm Xác nhận trên thẻ. Không được nói là đã thực hiện.");
    }

    static Object thieu(String msg) {
        return new ObjectMapper().createObjectNode().put("thieuThongTin", msg);
    }

    static Instant parse(String iso) {
        if (iso == null || iso.isBlank()) return null;
        try { return OffsetDateTime.parse(iso.trim()).toInstant(); } catch (Exception e) {
            try { return Instant.parse(iso.trim()); } catch (Exception e2) { return null; }
        }
    }
}
