package vn.edu.srp.agent.tools;

import static vn.edu.srp.agent.tools.WriteTools.GIO;
import static vn.edu.srp.agent.tools.WriteTools.dauTien;
import static vn.edu.srp.agent.tools.WriteTools.findById;
import static vn.edu.srp.agent.tools.WriteTools.parse;
import static vn.edu.srp.agent.tools.WriteTools.quaDai;
import static vn.edu.srp.agent.tools.WriteTools.taoThe;
import static vn.edu.srp.agent.tools.WriteTools.thieu;
import static vn.edu.srp.agent.tools.ResidentTools.blank;
import static vn.edu.srp.agent.tools.ToolSupport.run;
import static vn.edu.srp.agent.tools.ToolSupport.turn;

import java.text.Normalizer;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;
import vn.edu.srp.agent.client.GatewayClient;
import vn.edu.srp.agent.dto.RequestUser;
import vn.edu.srp.agent.entity.PendingAction;
import vn.edu.srp.agent.repository.PendingActionStore;

/**
 * Tool GHI cho ban quan ly: ca truc/phan cong bao ve, duyet khach/dat tien ich/doi thong tin, su co,
 * lich bao tri. Giong WriteTools: chi soan the, nguoi dung bam Xac nhan moi goi API.
 * Bao ve/ca/khu nhan id HOAC ten (khong dau, khong phan biet hoa thuong) de LLM khong ton luot tra id.
 */
@Component
public class QuanLyTools {

    /** Mot the phan cong toi da 31 ngay — du mot thang, tranh the dai vo han. */
    static final int TOI_DA_NGAY = 31;
    static final int LY_DO = 500, GHI_CHU = 1000, TIEU_DE_BAO_TRI = 200, NOI_DUNG_BAO_TRI = 2000;
    private static final DateTimeFormatter NGAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final String PATROL = "/api/v1/access/security/patrol/admin";

    private final PendingActionStore store;
    private final GatewayClient gw;
    private final ObjectMapper om = new ObjectMapper();

    public QuanLyTools(PendingActionStore store, GatewayClient gw) {
        this.store = store;
        this.gw = gw;
    }

    // ---------------------------------------------------------------- ca truc & phan cong

    @Tool(name = "soan_phan_cong_ca_truc", description = "Soạn phân công bảo vệ trực một ca ở một khu vực cho một hoặc nhiều ngày "
            + "(tối đa 31 ngày, có thể lọc theo thứ trong tuần). Bảo vệ/ca/khu nhận id hoặc tên. Ngày đã có phân công này thì bỏ qua. "
            + "Gom thành MỘT thẻ chờ xác nhận.")
    public String soanPhanCongCaTruc(@ToolParam(description = "Tên hoặc id bảo vệ") String baoVe,
                                     @ToolParam(description = "Tên hoặc id ca trực") String ca,
                                     @ToolParam(description = "Tên hoặc id khu vực tuần tra") String khuVuc,
                                     @ToolParam(description = "Từ ngày YYYY-MM-DD") String tuNgay,
                                     @ToolParam(description = "Đến ngày YYYY-MM-DD; để trống = chỉ một ngày", required = false) String denNgay,
                                     @ToolParam(description = "Chỉ các thứ này, vd \"T2,T4,T6\" hoặc \"T7,CN\"; để trống = mọi ngày", required = false) String cacThu,
                                     ToolContext ctx) {
        return run(ctx, "soan_phan_cong_ca_truc", baoVe + "|" + ca + "|" + khuVuc + "|" + tuNgay + "|" + denNgay + "|" + cacThu, () -> {
            RequestUser u = turn(ctx).user();
            List<LocalDate> ngay = khoangNgay(tuNgay, denNgay);
            if (ngay == null) return thieu("Thiếu hoặc sai ngày (YYYY-MM-DD), đến ngày phải sau từ ngày và không quá " + TOI_DA_NGAY + " ngày.");
            Set<DayOfWeek> thu = cacThu(cacThu);
            if (thu == null) return thieu("Thứ trong tuần không hợp lệ, dùng T2..T7 hoặc CN.");
            ngay.removeIf(d -> !thu.contains(d.getDayOfWeek()));
            if (ngay.isEmpty()) return thieu("Không có ngày nào khớp các thứ đã chọn.");

            Chon bv = chon(baoVeList(u), baoVe, "fullName", "bảo vệ", "danh_sach_nhan_vien");
            if (bv.loi != null) return thieu(bv.loi);
            Chon c = chon(gw.get(u, PATROL + "/shifts"), ca, "ten", "ca trực", "cau_hinh_tuan_tra");
            if (c.loi != null) return thieu(c.loi);
            if (!c.node.path("dangDung").asBoolean(true)) return thieu("Ca " + c.node.path("ten").asText() + " đã tắt, chọn ca khác.");
            Chon k = chon(gw.get(u, PATROL + "/zones"), khuVuc, "ten", "khu vực", "cau_hinh_tuan_tra");
            if (k.loi != null) return thieu(k.loi);
            if (!k.node.path("dangDung").asBoolean(true)) return thieu("Khu " + k.node.path("ten").asText() + " đã tắt, chọn khu khác.");

            String bvId = bv.node.path("id").asText(), caId = c.node.path("id").asText(), khuId = k.node.path("id").asText();
            String bvTen = bv.node.path("fullName").asText(), caTen = c.node.path("ten").asText(), khuTen = k.node.path("ten").asText();
            JsonNode lich = gw.get(u, PATROL + "/assignments?from=" + ngay.get(0) + "&to=" + ngay.get(ngay.size() - 1));
            List<PendingAction.Goi> loat = new ArrayList<>();
            List<String> daCo = new ArrayList<>(), trungCa = new ArrayList<>();
            for (LocalDate d : ngay) {
                JsonNode cungCa = timPhanCong(lich, d, caId, bvId);
                if (cungCa != null) {
                    if (khuId.equalsIgnoreCase(cungCa.path("khuVucId").asText())) daCo.add(NGAY.format(d));
                    else trungCa.add(NGAY.format(d) + " (đang ở " + cungCa.path("khuVucTen").asText() + ")");
                    continue;
                }
                ObjectNode body = om.createObjectNode().put("ngay", d.toString()).put("caTrucId", caId)
                        .put("khuVucId", khuId).put("baoVeId", bvId).put("baoVeTen", bvTen);
                loat.add(new PendingAction.Goi("POST", PATROL + "/assignments", body, NGAY.format(d)));
            }
            if (loat.isEmpty()) {
                return thieu("Không còn ngày nào để phân công: " + bvTen + " đã có " + caTen
                        + (daCo.isEmpty() ? "" : " ở " + khuTen + " các ngày " + String.join(", ", daCo))
                        + (trungCa.isEmpty() ? "" : "; trùng ca ở khu khác: " + String.join(", ", trungCa)) + ".");
            }
            List<String> dong = new ArrayList<>(List.of("Bảo vệ: " + bvTen,
                    "Ca: " + caTen + " (" + gio(c.node) + ")", "Khu vực: " + khuTen,
                    loat.size() + " ngày: " + String.join(", ", loat.stream().map(PendingAction.Goi::moTa).toList())));
            if (!daCo.isEmpty()) dong.add("Bỏ qua (đã có): " + String.join(", ", daCo));
            if (!trungCa.isEmpty()) dong.add("Bỏ qua (trùng ca ở khu khác): " + String.join(", ", trungCa));
            return taoThe(store, ctx, "soan_phan_cong_ca_truc", null, null, null, "Phân công ca trực", dong, loat);
        });
    }

    @Tool(name = "soan_huy_phan_cong_ca", description = "Soạn hủy các lượt phân công ca trực của một bảo vệ trong khoảng ngày (có thể lọc theo ca và khu vực). "
            + "Lượt đã có kết quả tuần tra hoặc biên bản bàn giao thì hệ thống không cho hủy. Gom thành MỘT thẻ chờ xác nhận.")
    public String soanHuyPhanCongCa(@ToolParam(description = "Tên hoặc id bảo vệ") String baoVe,
                                    @ToolParam(description = "Từ ngày YYYY-MM-DD") String tuNgay,
                                    @ToolParam(description = "Đến ngày YYYY-MM-DD; để trống = chỉ một ngày", required = false) String denNgay,
                                    @ToolParam(description = "Tên hoặc id ca; để trống = mọi ca", required = false) String ca,
                                    @ToolParam(description = "Tên hoặc id khu vực; để trống = mọi khu", required = false) String khuVuc,
                                    ToolContext ctx) {
        return run(ctx, "soan_huy_phan_cong_ca", baoVe + "|" + tuNgay + "|" + denNgay + "|" + ca + "|" + khuVuc, () -> {
            RequestUser u = turn(ctx).user();
            List<LocalDate> ngay = khoangNgay(tuNgay, denNgay);
            if (ngay == null) return thieu("Thiếu hoặc sai ngày (YYYY-MM-DD), đến ngày phải sau từ ngày và không quá " + TOI_DA_NGAY + " ngày.");
            Chon bv = chon(baoVeList(u), baoVe, "fullName", "bảo vệ", "danh_sach_nhan_vien");
            if (bv.loi != null) return thieu(bv.loi);
            String caId = null;
            if (blank(ca) != null) {
                Chon c = chon(gw.get(u, PATROL + "/shifts"), ca, "ten", "ca trực", "cau_hinh_tuan_tra");
                if (c.loi != null) return thieu(c.loi);
                caId = c.node.path("id").asText();
            }
            String khuId = null;
            if (blank(khuVuc) != null) {
                Chon k = chon(gw.get(u, PATROL + "/zones"), khuVuc, "ten", "khu vực", "cau_hinh_tuan_tra");
                if (k.loi != null) return thieu(k.loi);
                khuId = k.node.path("id").asText();
            }
            String bvId = bv.node.path("id").asText();
            JsonNode lich = gw.get(u, PATROL + "/assignments?from=" + ngay.get(0) + "&to=" + ngay.get(ngay.size() - 1));
            List<PendingAction.Goi> loat = new ArrayList<>();
            for (JsonNode p : items(lich)) {
                if (!bvId.equalsIgnoreCase(p.path("baoVeId").asText())) continue;
                if (caId != null && !caId.equalsIgnoreCase(p.path("caTrucId").asText())) continue;
                if (khuId != null && !khuId.equalsIgnoreCase(p.path("khuVucId").asText())) continue;
                String moTa = NGAY.format(LocalDate.parse(p.path("ngay").asText())) + " " + p.path("caTrucTen").asText() + " – " + p.path("khuVucTen").asText();
                loat.add(new PendingAction.Goi("DELETE", PATROL + "/assignments/" + p.path("id").asText(), null, moTa));
            }
            String bvTen = bv.node.path("fullName").asText();
            if (loat.isEmpty()) return thieu(bvTen + " không có lượt phân công nào trong khoảng này.");
            List<String> dong = new ArrayList<>(List.of("Bảo vệ: " + bvTen, "Hủy " + loat.size() + " lượt:"));
            loat.forEach(g -> dong.add("• " + g.moTa()));
            return taoThe(store, ctx, "soan_huy_phan_cong_ca", null, null, null, "Hủy phân công ca trực", dong, loat);
        });
    }

    @Tool(name = "soan_tao_ca_truc", description = "Soạn tạo một ca trực mới (tên, giờ bắt đầu, giờ kết thúc; ca qua đêm thì giờ kết thúc nhỏ hơn giờ bắt đầu). Chỉ tạo thẻ chờ xác nhận.")
    public String soanTaoCaTruc(@ToolParam(description = "Tên ca, tối đa 50 ký tự") String ten,
                                @ToolParam(description = "Giờ bắt đầu HH:mm") String gioBatDau,
                                @ToolParam(description = "Giờ kết thúc HH:mm") String gioKetThuc,
                                ToolContext ctx) {
        return run(ctx, "soan_tao_ca_truc", ten + "|" + gioBatDau + "|" + gioKetThuc, () -> {
            if (blank(ten) == null) return thieu("Thiếu tên ca.");
            String dai = quaDai("Tên ca", ten, 50);
            if (dai != null) return thieu(dai);
            LocalTime bd = gio(gioBatDau), kt = gio(gioKetThuc);
            if (bd == null || kt == null) return thieu("Giờ bắt đầu/kết thúc phải dạng HH:mm.");
            if (bd.equals(kt)) return thieu("Giờ bắt đầu và kết thúc phải khác nhau.");
            ObjectNode body = om.createObjectNode().put("ten", ten.trim()).put("gioBatDau", bd.toString()).put("gioKetThuc", kt.toString());
            return taoThe(store, ctx, "soan_tao_ca_truc", "POST", PATROL + "/shifts", body, "Tạo ca trực",
                    List.of("Tên ca: " + ten.trim(), "Giờ: " + bd + "–" + kt + (kt.isBefore(bd) ? " (qua đêm)" : "")), null);
        });
    }

    // ---------------------------------------------------------------- duyet

    @Tool(name = "soan_duyet_khach", description = "Soạn duyệt hoặc từ chối một lượt khách đang chờ duyệt (id từ viec_cho_duyet). Từ chối phải có lý do. Chỉ tạo thẻ chờ xác nhận.")
    public String soanDuyetKhach(@ToolParam(description = "id lượt khách") String visitorId,
                                 @ToolParam(description = "true = duyệt, false = từ chối") Boolean dongY,
                                 @ToolParam(description = "Lý do (bắt buộc khi từ chối)", required = false) String lyDo,
                                 ToolContext ctx) {
        return run(ctx, "soan_duyet_khach", visitorId + "|" + dongY, () -> {
            UUID id = uuid(visitorId);
            if (id == null || dongY == null) return thieu("Thiếu id lượt khách hoặc quyết định duyệt/từ chối.");
            if (!dongY && blank(lyDo) == null) return thieu("Từ chối khách phải có lý do. Hãy hỏi lại người dùng.");
            String dai = quaDai("Lý do", lyDo, LY_DO);
            if (dai != null) return thieu(dai);
            JsonNode v = findById(mang(gw.get(turn(ctx).user(), "/api/v1/residence/visitors?status=CHO_DUYET&size=200")), id);
            if (v == null) return thieu("Không tìm thấy lượt khách đang chờ duyệt này — gọi viec_cho_duyet để lấy id đúng.");
            ObjectNode body = om.createObjectNode().put("decision", dongY ? "DUYET" : "TU_CHOI");
            if (blank(lyDo) != null) body.put("reason", lyDo.trim());
            List<String> dong = new ArrayList<>(List.of("Khách: " + v.path("fullName").asText()
                    + (v.hasNonNull("apartmentCode") ? " (căn " + v.path("apartmentCode").asText() + ")" : ""),
                    "Quyết định: " + (dongY ? "Duyệt" : "Từ chối")));
            if (blank(lyDo) != null) dong.add("Lý do: " + lyDo.trim());
            return taoThe(store, ctx, "soan_duyet_khach", "PATCH", "/api/v1/residence/visitors/" + id + "/decision", body,
                    dongY ? "Duyệt khách thăm" : "Từ chối khách thăm", dong, null);
        });
    }

    @Tool(name = "soan_duyet_dat_tien_ich", description = "Soạn duyệt hoặc hủy một lịch đặt tiện ích đang chờ (id từ viec_cho_duyet). Chỉ tạo thẻ chờ xác nhận.")
    public String soanDuyetDatTienIch(@ToolParam(description = "id lịch đặt") String bookingId,
                                      @ToolParam(description = "true = duyệt, false = hủy") Boolean dongY,
                                      ToolContext ctx) {
        return run(ctx, "soan_duyet_dat_tien_ich", bookingId + "|" + dongY, () -> {
            UUID id = uuid(bookingId);
            if (id == null || dongY == null) return thieu("Thiếu id lịch đặt hoặc quyết định duyệt/hủy.");
            JsonNode b = findById(gw.get(turn(ctx).user(), "/api/v1/residence/resident/admin/bookings"), id);
            if (b == null) return thieu("Không tìm thấy lịch đặt này — gọi viec_cho_duyet để lấy id đúng.");
            if (!"PENDING".equals(b.path("status").asText())) return thieu("Lịch đặt này không còn chờ duyệt (trạng thái " + b.path("status").asText() + ").");
            ObjectNode body = om.createObjectNode().put("status", dongY ? "CONFIRMED" : "CANCELLED");
            return taoThe(store, ctx, "soan_duyet_dat_tien_ich", "PATCH", "/api/v1/residence/resident/admin/bookings/" + id, body,
                    dongY ? "Duyệt đặt tiện ích" : "Hủy đặt tiện ích",
                    List.of("Tiện ích: " + b.path("facility").asText() + " – căn " + b.path("apartmentCode").asText("?"),
                            "Ngày " + ngayVn(b.path("date").asText()) + ", " + hhmm(b.path("startTime").asText()) + "–" + hhmm(b.path("endTime").asText()),
                            "Quyết định: " + (dongY ? "Duyệt" : "Hủy")), null);
        });
    }

    @Tool(name = "soan_duyet_doi_thong_tin", description = "Soạn duyệt hoặc từ chối đề nghị đổi thông tin của cư dân (id từ viec_cho_duyet). Từ chối phải có ghi chú. Chỉ tạo thẻ chờ xác nhận.")
    public String soanDuyetDoiThongTin(@ToolParam(description = "id đề nghị") String requestId,
                                       @ToolParam(description = "true = duyệt, false = từ chối") Boolean dongY,
                                       @ToolParam(description = "Ghi chú (bắt buộc khi từ chối)", required = false) String ghiChu,
                                       ToolContext ctx) {
        return run(ctx, "soan_duyet_doi_thong_tin", requestId + "|" + dongY, () -> {
            UUID id = uuid(requestId);
            if (id == null || dongY == null) return thieu("Thiếu id đề nghị hoặc quyết định duyệt/từ chối.");
            if (!dongY && blank(ghiChu) == null) return thieu("Từ chối phải có ghi chú lý do. Hãy hỏi lại người dùng.");
            String dai = quaDai("Ghi chú", ghiChu, GHI_CHU);
            if (dai != null) return thieu(dai);
            JsonNode r = findById(gw.get(turn(ctx).user(), "/api/v1/residence/resident/admin/change-requests?status=PENDING"), id);
            if (r == null) return thieu("Không tìm thấy đề nghị đang chờ này — gọi viec_cho_duyet để lấy id đúng.");
            ObjectNode body = om.createObjectNode();
            if (blank(ghiChu) != null) body.put("note", ghiChu.trim());
            List<String> dong = new ArrayList<>(List.of("Cư dân: " + r.path("residentName").asText() + " (căn " + r.path("apartmentCode").asText("?") + ")",
                    "Thay đổi: " + r.path("changes").toString(), "Quyết định: " + (dongY ? "Duyệt" : "Từ chối")));
            if (blank(ghiChu) != null) dong.add("Ghi chú: " + ghiChu.trim());
            return taoThe(store, ctx, "soan_duyet_doi_thong_tin", "POST",
                    "/api/v1/residence/resident/admin/change-requests/" + id + (dongY ? "/approve" : "/reject"), body,
                    dongY ? "Duyệt đổi thông tin" : "Từ chối đổi thông tin", dong, null);
        });
    }

    // ---------------------------------------------------------------- su co, bao tri

    @Tool(name = "soan_cap_nhat_su_co", description = "Soạn đổi trạng thái một sự cố an ninh (id từ su_kien_an_ninh): OPEN, INVESTIGATING, RESOLVED, DISMISSED. Chỉ tạo thẻ chờ xác nhận.")
    public String soanCapNhatSuCo(@ToolParam(description = "id sự cố") String incidentId,
                                  @ToolParam(description = "OPEN, INVESTIGATING, RESOLVED hoặc DISMISSED") String trangThai,
                                  ToolContext ctx) {
        return run(ctx, "soan_cap_nhat_su_co", incidentId + "|" + trangThai, () -> {
            UUID id = uuid(incidentId);
            if (id == null) return thieu("Thiếu id sự cố hợp lệ — gọi su_kien_an_ninh để lấy id.");
            String tt = trangThai == null ? "" : trangThai.trim().toUpperCase(Locale.ROOT);
            if (!List.of("OPEN", "INVESTIGATING", "RESOLVED", "DISMISSED").contains(tt)) return thieu("Trạng thái phải là OPEN, INVESTIGATING, RESOLVED hoặc DISMISSED.");
            JsonNode s = findById(mang(gw.get(turn(ctx).user(), "/api/v1/access/security/incidents")), id);
            if (s == null) return thieu("Không tìm thấy sự cố này — gọi su_kien_an_ninh để lấy id đúng.");
            return taoThe(store, ctx, "soan_cap_nhat_su_co", "PATCH", "/api/v1/access/security/incidents/" + id,
                    om.createObjectNode().put("status", tt), "Cập nhật sự cố",
                    List.of("Sự cố: " + s.path("title").asText(), "Trạng thái: " + s.path("status").asText() + " → " + tt), null);
        });
    }

    @Tool(name = "soan_lich_bao_tri", description = "Soạn lịch bảo trì/cắt điện/cắt nước báo cho cư dân. Phạm vi: TOAN_TOA, TOA (kèm tên tòa) hoặc CAN_HO (kèm mã căn). Chỉ tạo thẻ chờ xác nhận.")
    public String soanLichBaoTri(@ToolParam(description = "BAO_TRI, CAT_DIEN, CAT_NUOC hoặc KHAC") String loai,
                                 @ToolParam(description = "Tiêu đề") String tieuDe,
                                 @ToolParam(description = "Nội dung", required = false) String noiDung,
                                 @ToolParam(description = "Bắt đầu, ISO-8601 có múi giờ") String batDau,
                                 @ToolParam(description = "Kết thúc, ISO-8601 có múi giờ") String ketThuc,
                                 @ToolParam(description = "TOAN_TOA, TOA hoặc CAN_HO") String phamVi,
                                 @ToolParam(description = "Tên tòa khi phạm vi TOA, vd A1", required = false) String toa,
                                 @ToolParam(description = "Mã căn khi phạm vi CAN_HO, vd A1-101", required = false) String maCan,
                                 ToolContext ctx) {
        return run(ctx, "soan_lich_bao_tri", loai + "|" + tieuDe + "|" + phamVi, () -> {
            String l = loai == null ? "" : loai.trim().toUpperCase(Locale.ROOT);
            if (!List.of("BAO_TRI", "CAT_DIEN", "CAT_NUOC", "KHAC").contains(l)) l = "KHAC";
            String pv = phamVi == null ? "" : phamVi.trim().toUpperCase(Locale.ROOT);
            if (!List.of("TOAN_TOA", "TOA", "CAN_HO").contains(pv)) return thieu("Phạm vi phải là TOAN_TOA, TOA hoặc CAN_HO.");
            if (pv.equals("TOA") && blank(toa) == null) return thieu("Phạm vi TOA cần tên tòa.");
            if (pv.equals("CAN_HO") && blank(maCan) == null) return thieu("Phạm vi CAN_HO cần mã căn hộ.");
            if (blank(tieuDe) == null) return thieu("Thiếu tiêu đề lịch.");
            String dai = dauTien(quaDai("Tiêu đề", tieuDe, TIEU_DE_BAO_TRI), quaDai("Nội dung", noiDung, NOI_DUNG_BAO_TRI));
            if (dai != null) return thieu(dai);
            Instant tu = parse(batDau), den = parse(ketThuc);
            if (tu == null || den == null || !den.isAfter(tu)) return thieu("Thiếu hoặc sai thời gian bắt đầu/kết thúc.");
            ObjectNode body = om.createObjectNode().put("loai", l).put("tieuDe", tieuDe.trim())
                    .put("batDau", tu.toString()).put("ketThuc", den.toString()).put("phamVi", pv);
            if (blank(noiDung) != null) body.put("noiDung", noiDung.trim());
            if (pv.equals("TOA")) body.put("toa", toa.trim());
            if (pv.equals("CAN_HO")) body.put("apartmentCode", maCan.trim());
            List<String> dong = new ArrayList<>(List.of("Loại: " + l, "Tiêu đề: " + tieuDe.trim(),
                    "Từ " + GIO.format(tu) + " đến " + GIO.format(den),
                    "Phạm vi: " + (pv.equals("TOAN_TOA") ? "toàn khu" : pv.equals("TOA") ? "tòa " + toa.trim() : "căn " + maCan.trim())));
            if (blank(noiDung) != null) dong.add("Nội dung: " + noiDung.trim());
            return taoThe(store, ctx, "soan_lich_bao_tri", "POST", "/api/v1/residence/resident/admin/schedules", body, "Tạo lịch bảo trì", dong, null);
        });
    }

    // ---------------------------------------------------------------- tien ich noi bo

    record Chon(JsonNode node, String loi) {}

    /** Chon theo id, roi ten trung khop (khong dau), roi ten chua chuoi — nhieu ket qua thi bao LLM hoi lai. */
    static Chon chon(JsonNode list, String q, String truongTen, String loai, String toolTra) {
        if (blank(q) == null) return new Chon(null, "Thiếu " + loai + ".");
        List<JsonNode> all = items(list);
        UUID id = uuid(q);
        if (id != null) {
            for (JsonNode x : all) if (id.toString().equalsIgnoreCase(x.path("id").asText())) return new Chon(x, null);
            return new Chon(null, "Không tìm thấy " + loai + " có id này — gọi " + toolTra + ".");
        }
        String k = khongDau(q);
        List<JsonNode> dung = all.stream().filter(x -> khongDau(x.path(truongTen).asText()).equals(k)).toList();
        if (dung.size() == 1) return new Chon(dung.get(0), null);
        List<JsonNode> gan = dung.isEmpty() ? all.stream().filter(x -> khongDau(x.path(truongTen).asText()).contains(k)).toList() : dung;
        if (gan.size() == 1) return new Chon(gan.get(0), null);
        if (gan.isEmpty()) return new Chon(null, "Không tìm thấy " + loai + " \"" + q.trim() + "\" — gọi " + toolTra + " để xem danh sách.");
        return new Chon(null, "Có nhiều " + loai + " khớp \"" + q.trim() + "\": "
                + String.join(", ", gan.stream().map(x -> x.path(truongTen).asText()).toList()) + ". Hỏi lại người dùng chọn một.");
    }

    /** Nhan vien co vai tro SECURITY. */
    private JsonNode baoVeList(RequestUser u) {
        var out = om.createArrayNode();
        for (JsonNode n : items(gw.get(u, "/api/v1/identity/staff"))) {
            for (JsonNode r : n.path("roles")) if ("SECURITY".equals(r.asText())) { out.add(n); break; }
        }
        return out;
    }

    static JsonNode timPhanCong(JsonNode lich, LocalDate ngay, String caId, String bvId) {
        for (JsonNode p : items(lich)) {
            if (ngay.toString().equals(p.path("ngay").asText()) && caId.equalsIgnoreCase(p.path("caTrucId").asText())
                    && bvId.equalsIgnoreCase(p.path("baoVeId").asText())) return p;
        }
        return null;
    }

    /** Danh sach ngay [tu, den]; den trong = mot ngay; null neu sai hoac dai qua TOI_DA_NGAY. */
    static List<LocalDate> khoangNgay(String tu, String den) {
        LocalDate a = ngay(tu), b = blank(den) == null ? a : ngay(den);
        if (a == null || b == null || b.isBefore(a) || ChronoUnit.DAYS.between(a, b) >= TOI_DA_NGAY) return null;
        List<LocalDate> out = new ArrayList<>();
        for (LocalDate d = a; !d.isAfter(b); d = d.plusDays(1)) out.add(d);
        return out;
    }

    /** "T2,T4,CN" → tap thu; trong = moi thu; sai → null. */
    static Set<DayOfWeek> cacThu(String s) {
        if (blank(s) == null) return EnumSet.allOf(DayOfWeek.class);
        Set<DayOfWeek> out = EnumSet.noneOf(DayOfWeek.class);
        for (String p : s.split("[,;]+")) {
            String t = khongDau(p).replace(" ", "").replace("thu", "t");
            if (t.isEmpty()) continue;
            if (t.equals("cn") || t.equals("chunhat")) { out.add(DayOfWeek.SUNDAY); continue; }
            if (t.startsWith("t")) t = t.substring(1);
            try {
                int n = Integer.parseInt(t);
                if (n < 2 || n > 7) return null;
                out.add(DayOfWeek.of(n - 1));
            } catch (NumberFormatException e) { return null; }
        }
        return out.isEmpty() ? null : out;
    }

    /** Mang JSON tu API tra mang hoac trang {items}. */
    static JsonNode mang(JsonNode n) {
        return n == null ? null : n.isArray() ? n : n.path("items");
    }

    static List<JsonNode> items(JsonNode n) {
        List<JsonNode> out = new ArrayList<>();
        JsonNode arr = n == null ? null : n.isArray() ? n : n.path("items");
        if (arr != null && arr.isArray()) arr.forEach(out::add);
        return out;
    }

    static String khongDau(String s) {
        if (s == null) return "";
        String n = Normalizer.normalize(s.trim().toLowerCase(Locale.ROOT), Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return n.replace('đ', 'd').replaceAll("\\s+", " ");
    }

    private static UUID uuid(String s) {
        try { return s == null ? null : UUID.fromString(s.trim()); } catch (Exception e) { return null; }
    }

    private static LocalDate ngay(String s) {
        try { return s == null ? null : LocalDate.parse(s.trim()); } catch (Exception e) { return null; }
    }

    private static LocalTime gio(String s) {
        try { return s == null ? null : LocalTime.parse(s.trim().length() == 4 ? "0" + s.trim() : s.trim()); } catch (Exception e) { return null; }
    }

    private static String gio(JsonNode ca) {
        return hhmm(ca.path("gioBatDau").asText()) + "–" + hhmm(ca.path("gioKetThuc").asText());
    }

    private static String hhmm(String t) {
        return t.length() >= 5 ? t.substring(0, 5) : t;
    }

    private static String ngayVn(String iso) {
        LocalDate d = ngay(iso);
        return d == null ? iso : NGAY.format(d);
    }
}
