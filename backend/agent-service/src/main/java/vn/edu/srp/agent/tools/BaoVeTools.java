package vn.edu.srp.agent.tools;

import static vn.edu.srp.agent.tools.QuanLyTools.items;
import static vn.edu.srp.agent.tools.QuanLyTools.khongDau;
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

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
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
 * Tool cho bao ve: buu kien, canh bao AI, khan cap, cua, xac minh ra vao, nhan dien mat cho chot,
 * khach vang lai, tuan tra cua chinh minh. Tool soan_* chi soan the (giong WriteTools).
 * Gateway (ShiftGuardFilter) khoa ghi cua nguoi CHI co vai tro SECURITY ngoai ca voi /access/**,
 * /residence/visitors, /residence/parcels — tool kiem truoc de bao dung ly do thay vi "khong co quyen".
 */
@Component
public class BaoVeTools {

    /** Gioi han theo DTO dich vu dich. */
    static final int GHI_CHU_BUU_KIEN = 255;                     // CreateParcelRequest.note @Size(255)
    static final int GHI_CHU_CANH_BAO = 500;                     // security_alert.ghi_chu VARCHAR(500)
    static final int GHI_CHU_KHAN_CAP = 1000;                    // ResolveEmergencyRequest.note @Size(1000)
    static final int LY_DO_MO_CUA = 200;                         // DoorOpenRequest.lyDo @Size(200)
    static final int TEN_DOI_TUONG = 150, DINH_DANH = 120, MA_CAN = 50, GHI_CHU_RA_VAO = 500; // VerifyRequest
    static final int TEN_KHACH = 100, SDT_KHACH = 20, BIEN_SO = 20, MA_CAN_KHACH = 20, GHI_CHU_KHACH = 500; // CreateVisitorRequest
    static final int GHI_CHU_TUAN_TRA = 1000;                    // DanhDauRequest/GiaoRequest.ghiChu @Size(1000)

    private static final String ACCESS = "/api/v1/access/security";
    private static final String PATROL_ME = ACCESS + "/patrol/me";
    private static final String PARCELS = "/api/v1/residence/parcels";
    private static final String DON_MO = PARCELS + "?status=WAITING&status=REQUESTED&size=200";
    private static final String EMERGENCIES = "/api/v1/residence/emergencies";
    private static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");

    private final PendingActionStore store;
    private final GatewayClient gw;
    private final ObjectMapper om = new ObjectMapper();

    public BaoVeTools(PendingActionStore store, GatewayClient gw) {
        this.store = store;
        this.gw = gw;
    }

    // ---------------------------------------------------------------- tool doc

    @Tool(name = "khan_cap_dang_mo", description = "Các ca khẩn cấp cư dân báo đang mở (mới hoặc đã tiếp nhận): id, loại, căn hộ, người báo, giờ báo.")
    public String khanCapDangMo(ToolContext ctx) {
        return run(ctx, "khan_cap_dang_mo", "{}", () -> chon(gw.get(turn(ctx).user(), EMERGENCIES + "/active"),
                "id", "type", "status", "note", "apartmentCode", "block", "floor", "reporterName", "reporterPhone",
                "createdAt", "acknowledgedAt"));
    }

    @Tool(name = "danh_sach_cua", description = "Danh sách cửa tự động: id, tên, trạng thái (HOAT_DONG/CHO_DUYET/VO_HIEU), trực tuyến, đang khóa/mở, camera gắn.")
    public String danhSachCua(ToolContext ctx) {
        return run(ctx, "danh_sach_cua", "{}", () -> chon(gw.get(turn(ctx).user(), ACCESS + "/doors"),
                "id", "ten", "trangThai", "trucTuyen", "dangKhoa", "cuaDangMo", "cameras"));
    }

    @Tool(name = "mat_cho_xac_nhan", description = "Lượt nhận diện khuôn mặt từ camera đang chờ bảo vệ chốt (hiệu lực ~2 phút): pendingId, người, căn, cổng, độ giống, lý do hỏi.")
    public String matChoXacNhan(ToolContext ctx) {
        return run(ctx, "mat_cho_xac_nhan", "{}", () -> chon(gw.get(turn(ctx).user(), ACCESS + "/face/pending"),
                "pendingId", "cameraName", "gate", "direction", "subjectName", "apartmentCode", "residentStatus",
                "similarity", "liveness", "taoLuc", "lyDo"));
    }

    @Tool(name = "tuan_tra_cua_toi", description = "Tuần tra của bảo vệ đang hỏi: ca hiện tại và checklist điểm, biên bản bàn giao chờ nhận/đã giao, lịch trực trong khoảng ngày (mặc định 7 ngày tới).")
    public String tuanTraCuaToi(@ToolParam(description = "Từ ngày YYYY-MM-DD", required = false) String tuNgay,
                                @ToolParam(description = "Đến ngày YYYY-MM-DD", required = false) String denNgay,
                                ToolContext ctx) {
        return run(ctx, "tuan_tra_cua_toi", tuNgay + "|" + denNgay, () -> {
            LocalDate homNay = LocalDate.now(VN);
            LocalDate tu = ngay(tuNgay, homNay);
            LocalDate den = tu == null ? null : ngay(denNgay, tu.plusDays(6));
            if (tu == null || den == null || den.isBefore(tu)) return thieu("Ngày phải dạng YYYY-MM-DD và đến ngày không trước từ ngày.");
            RequestUser u = turn(ctx).user();
            ObjectNode o = om.createObjectNode();
            JsonNode ca = gw.get(u, PATROL_ME + "/current");
            if (ca != null && ca.isObject()) {
                ObjectNode c = ((ObjectNode) ca).deepCopy();
                c.set("diem", chon(ca.path("diem"), "diemId", "ten", "huongDan", "trangThai", "ghiChu", "kiemTraLuc"));
                o.set("caHienTai", c);
            }
            JsonNode bg = gw.get(u, PATROL_ME + "/handovers");
            String[] truongBg = {"id", "ngay", "caTruc", "khuVuc", "nguoiGiao", "ghiChu", "giaoLuc", "nhanCaTruc", "nguoiNhan", "nhanLuc", "coTheNhan"};
            o.set("banGiaoChoNhan", chon(bg == null ? null : bg.path("choNhan"), truongBg));
            o.set("banGiaoDaGiao", chon(bg == null ? null : bg.path("daGiao"), truongBg));
            o.set("lichTruc", gw.get(u, PATROL_ME + "/assignments?from=" + tu + "&to=" + den));
            return o;
        });
    }

    // ---------------------------------------------------------------- buu kien

    private static final java.util.regex.Pattern MAU_MA_CAN = java.util.regex.Pattern.compile("[A-Za-z]+\\d*-\\d+");

    /**
     * API tim nguoi nhan chi khop MOT chuoi (ten, SDT hoac ma can); LLM hay gop "Nguyen Van An A1-101" → rong.
     * Rong ma co ma can thi tim theo ma can roi loc theo phan ten con lai.
     */
    private List<JsonNode> timNguoiNhan(RequestUser u, String q) {
        List<JsonNode> ds = items(gw.get(u, GatewayClient.uri(PARCELS + "/recipients", "query", q)));
        var m = MAU_MA_CAN.matcher(q);
        if (!ds.isEmpty() || !m.find()) return ds;
        List<JsonNode> theoCan = items(gw.get(u, GatewayClient.uri(PARCELS + "/recipients", "query", m.group())));
        String ten = khongDau(q.replace(m.group(), " ")).replaceAll("[^a-z0-9 ]", " ")
                .replaceAll("\\bcan( ho)?\\b", " ").replaceAll("\\s+", " ").trim();
        if (ten.isEmpty()) return theoCan;
        List<JsonNode> loc = theoCan.stream().filter(x -> khongDau(x.path("fullName").asText()).contains(ten)).toList();
        return loc.isEmpty() ? theoCan : loc;
    }

    @Tool(name = "soan_ghi_nhan_buu_kien", description = "Soạn ghi nhận bưu kiện mới về chốt cho một cư dân (tìm theo tên, SĐT hoặc mã căn). Chỉ tạo thẻ chờ xác nhận.")
    public String soanGhiNhanBuuKien(@ToolParam(description = "Tên, SĐT hoặc mã căn người nhận") String nguoiNhan,
                                     @ToolParam(description = "residentId khi có nhiều người khớp", required = false) String residentId,
                                     @ToolParam(description = "Số kiện 1-99, mặc định 1", required = false) Integer soKien,
                                     @ToolParam(description = "Ghi chú, vd hãng vận chuyển", required = false) String ghiChu,
                                     ToolContext ctx) {
        return run(ctx, "soan_ghi_nhan_buu_kien", nguoiNhan + "|" + residentId + "|" + soKien, () -> {
            if (blank(nguoiNhan) == null) return thieu("Thiếu tên, SĐT hoặc mã căn của người nhận.");
            int sl = soKien == null ? 1 : soKien;
            if (sl < 1 || sl > 99) return thieu("Số kiện phải từ 1 đến 99.");
            String dai = quaDai("Ghi chú", ghiChu, GHI_CHU_BUU_KIEN);
            if (dai != null) return thieu(dai);
            RequestUser u = turn(ctx).user();
            String khoa = ngoaiCa(u);
            if (khoa != null) return thieu(khoa);
            List<JsonNode> ds = timNguoiNhan(u, nguoiNhan.trim());
            JsonNode r = null;
            UUID rid = uuid(residentId);
            if (rid != null) {
                for (JsonNode x : ds) if (rid.toString().equalsIgnoreCase(x.path("residentId").asText())) r = x;
                if (r == null) return thieu("residentId không nằm trong kết quả tìm \"" + nguoiNhan.trim() + "\".");
            } else if (ds.size() == 1) {
                r = ds.get(0);
            } else {
                String k = khongDau(nguoiNhan);
                List<JsonNode> dung = ds.stream().filter(x -> khongDau(x.path("fullName").asText()).equals(k)).toList();
                if (dung.size() == 1) r = dung.get(0);
            }
            if (r == null) {
                if (ds.isEmpty()) return thieu("Không tìm thấy cư dân đang ở có tài khoản khớp \"" + nguoiNhan.trim() + "\".");
                List<String> lua = ds.stream().map(x -> x.path("fullName").asText() + " (căn " + x.path("apartmentCode").asText("?")
                        + ", SĐT " + x.path("phone").asText("?") + ") residentId=" + x.path("residentId").asText()).toList();
                return thieu("Có nhiều cư dân khớp: " + String.join("; ", lua) + ". Hỏi lại người dùng chọn một rồi truyền residentId.");
            }
            ObjectNode body = om.createObjectNode().put("residentId", r.path("residentId").asText()).put("quantity", sl);
            List<String> dong = new ArrayList<>(List.of("Người nhận: " + r.path("fullName").asText() + " (căn " + r.path("apartmentCode").asText("?") + ")",
                    "Số kiện: " + sl));
            if (blank(ghiChu) != null) {
                body.put("note", ghiChu.trim());
                dong.add("Ghi chú: " + ghiChu.trim());
            }
            return taoThe(store, ctx, "soan_ghi_nhan_buu_kien", "POST", PARCELS, body, "Ghi nhận bưu kiện", dong, null);
        });
    }

    @Tool(name = "soan_giao_buu_kien", description = "Soạn giao bưu kiện cho cư dân: theo id (từ don_hang_cho_giao), mã căn hoặc tên cư dân — gom mọi đơn đang chờ khớp. Chỉ tạo thẻ chờ xác nhận.")
    public String soanGiaoBuuKien(@ToolParam(description = "id đơn, mã căn hoặc tên cư dân") String donHang, ToolContext ctx) {
        return run(ctx, "soan_giao_buu_kien", donHang, () -> {
            if (blank(donHang) == null) return thieu("Thiếu id đơn, mã căn hoặc tên cư dân nhận hàng.");
            RequestUser u = turn(ctx).user();
            String khoa = ngoaiCa(u);
            if (khoa != null) return thieu(khoa);
            List<JsonNode> mo = items(gw.get(u, DON_MO));
            List<JsonNode> khop = new ArrayList<>();
            UUID id = uuid(donHang);
            if (id != null) {
                JsonNode p = findById(arr(mo), id);
                if (p == null) return thieu("Không có đơn đang chờ giao với id này — gọi don_hang_cho_giao.");
                khop.add(p);
            } else {
                String k = khongDau(donHang);
                for (JsonNode p : mo) {
                    if (k.equals(khongDau(p.path("apartmentCode").asText())) || k.equals(khongDau(p.path("residentName").asText()))) khop.add(p);
                }
                if (khop.isEmpty()) for (JsonNode p : mo) if (khongDau(p.path("residentName").asText()).contains(k)) khop.add(p);
                if (khop.isEmpty()) return thieu("Không có đơn đang chờ giao khớp \"" + donHang.trim() + "\".");
            }
            if (khop.size() == 1) {
                JsonNode p = khop.get(0);
                return taoThe(store, ctx, "soan_giao_buu_kien", "POST", PARCELS + "/" + p.path("id").asText() + "/hand-over", null,
                        "Giao bưu kiện", List.of(moTaDon(p)), null);
            }
            List<PendingAction.Goi> loat = new ArrayList<>();
            List<String> dong = new ArrayList<>(List.of("Giao " + khop.size() + " đơn:"));
            for (JsonNode p : khop) {
                loat.add(new PendingAction.Goi("POST", PARCELS + "/" + p.path("id").asText() + "/hand-over", null, moTaDon(p)));
                dong.add("• " + moTaDon(p));
            }
            return taoThe(store, ctx, "soan_giao_buu_kien", null, null, null, "Giao bưu kiện", dong, loat);
        });
    }

    @Tool(name = "soan_huy_buu_kien", description = "Soạn hủy một đơn bưu kiện ghi nhầm (id từ don_hang_cho_giao; chỉ đơn còn chờ, chưa yêu cầu mang lên). Chỉ tạo thẻ chờ xác nhận.")
    public String soanHuyBuuKien(@ToolParam(description = "id đơn") String parcelId, ToolContext ctx) {
        return run(ctx, "soan_huy_buu_kien", parcelId, () -> {
            UUID id = uuid(parcelId);
            if (id == null) return thieu("Thiếu id đơn hợp lệ — gọi don_hang_cho_giao để lấy id.");
            RequestUser u = turn(ctx).user();
            String khoa = ngoaiCa(u);
            if (khoa != null) return thieu(khoa);
            JsonNode p = findById(arr(items(gw.get(u, DON_MO))), id);
            if (p == null) return thieu("Không có đơn đang chờ với id này — gọi don_hang_cho_giao.");
            if (!"WAITING".equals(p.path("status").asText())) return thieu("Cư dân đã yêu cầu mang lên, không hủy được đơn này nữa.");
            return taoThe(store, ctx, "soan_huy_buu_kien", "POST", PARCELS + "/" + id + "/cancel", null, "Hủy bưu kiện",
                    List.of(moTaDon(p)), null);
        });
    }

    // ---------------------------------------------------------------- canh bao, khan cap

    @Tool(name = "soan_xu_ly_canh_bao", description = "Soạn chốt một cảnh báo AI mới (id từ su_kien_an_ninh): đánh dấu đã xử lý hoặc chuyển thành sự cố. Chỉ tạo thẻ chờ xác nhận.")
    public String soanXuLyCanhBao(@ToolParam(description = "id cảnh báo") String alertId,
                                  @ToolParam(description = "true = chuyển thành sự cố, false = đánh dấu đã xử lý") Boolean chuyenSuCo,
                                  @ToolParam(description = "Ghi chú", required = false) String ghiChu,
                                  ToolContext ctx) {
        return run(ctx, "soan_xu_ly_canh_bao", alertId + "|" + chuyenSuCo, () -> {
            UUID id = uuid(alertId);
            if (id == null || chuyenSuCo == null) return thieu("Thiếu id cảnh báo hoặc cách xử lý (đã xử lý / chuyển sự cố).");
            String dai = quaDai("Ghi chú", ghiChu, GHI_CHU_CANH_BAO);
            if (dai != null) return thieu(dai);
            RequestUser u = turn(ctx).user();
            String khoa = ngoaiCa(u);
            if (khoa != null) return thieu(khoa);
            JsonNode a = findById(gw.get(u, ACCESS + "/alerts?trangThai=MOI&size=200"), id);
            if (a == null) return thieu("Không có cảnh báo mới với id này (có thể đã được xử lý) — gọi su_kien_an_ninh.");
            ObjectNode body = om.createObjectNode();
            if (blank(ghiChu) != null) body.put("ghiChu", ghiChu.trim());
            List<String> dong = new ArrayList<>(List.of("Cảnh báo: " + a.path("moTa").asText() + " (" + a.path("loai").asText() + ", mức " + a.path("mucDo").asText() + ")",
                    "Cổng: " + a.path("cong").asText("không rõ") + ", lặp " + a.path("soLan").asInt() + " lần",
                    "Xử lý: " + (chuyenSuCo ? "chuyển thành sự cố" : "đánh dấu đã xử lý")));
            if (blank(ghiChu) != null) dong.add("Ghi chú: " + ghiChu.trim());
            return taoThe(store, ctx, "soan_xu_ly_canh_bao", chuyenSuCo ? "POST" : "PATCH",
                    ACCESS + "/alerts/" + id + (chuyenSuCo ? "/chuyen-su-co" : "/xu-ly"), body,
                    chuyenSuCo ? "Chuyển cảnh báo thành sự cố" : "Xử lý cảnh báo", dong, null);
        });
    }

    @Tool(name = "soan_xu_ly_khan_cap", description = "Soạn tiếp nhận (ca mới) hoặc kết thúc (ca đã tiếp nhận) một ca khẩn cấp; id từ khan_cap_dang_mo, bỏ trống nếu chỉ có một ca phù hợp. Chỉ tạo thẻ chờ xác nhận.")
    public String soanXuLyKhanCap(@ToolParam(description = "TIEP_NHAN hoặc KET_THUC") String hanhDong,
                                  @ToolParam(description = "id ca khẩn cấp", required = false) String emergencyId,
                                  @ToolParam(description = "Ghi chú kết quả khi KET_THUC", required = false) String ghiChu,
                                  ToolContext ctx) {
        return run(ctx, "soan_xu_ly_khan_cap", hanhDong + "|" + emergencyId, () -> {
            String hd = hanhDong == null ? "" : hanhDong.trim().toUpperCase(Locale.ROOT);
            if (!List.of("TIEP_NHAN", "KET_THUC").contains(hd)) return thieu("Hành động phải là TIEP_NHAN hoặc KET_THUC.");
            boolean tiepNhan = hd.equals("TIEP_NHAN");
            String dai = quaDai("Ghi chú", ghiChu, GHI_CHU_KHAN_CAP);
            if (dai != null) return thieu(dai);
            String canTrangThai = tiepNhan ? "NEW" : "ACKNOWLEDGED";
            List<JsonNode> hopLe = items(gw.get(turn(ctx).user(), EMERGENCIES + "/active")).stream()
                    .filter(e -> canTrangThai.equals(e.path("status").asText())).toList();
            JsonNode e;
            UUID id = uuid(emergencyId);
            if (id != null) {
                e = findById(arr(hopLe), id);
                if (e == null) return thieu("Không có ca khẩn cấp " + (tiepNhan ? "mới chưa tiếp nhận" : "đã tiếp nhận") + " với id này — gọi khan_cap_dang_mo.");
            } else if (hopLe.size() == 1) {
                e = hopLe.get(0);
            } else {
                return thieu(hopLe.isEmpty() ? "Không có ca khẩn cấp nào " + (tiepNhan ? "đang chờ tiếp nhận." : "đã tiếp nhận để kết thúc.")
                        : "Có " + hopLe.size() + " ca phù hợp — gọi khan_cap_dang_mo rồi hỏi người dùng chọn id.");
            }
            ObjectNode body = null;
            List<String> dong = new ArrayList<>(List.of("Ca: " + e.path("type").asText() + " – căn " + e.path("apartmentCode").asText("?")
                            + (e.hasNonNull("reporterName") ? " (" + e.path("reporterName").asText() + ")" : ""),
                    "Báo lúc: " + gio(e.path("createdAt").asText())));
            if (blank(e.path("note").asText(null)) != null) dong.add("Mô tả: " + e.path("note").asText());
            if (!tiepNhan && blank(ghiChu) != null) {
                body = om.createObjectNode().put("note", ghiChu.trim());
                dong.add("Ghi chú kết quả: " + ghiChu.trim());
            }
            return taoThe(store, ctx, "soan_xu_ly_khan_cap", "POST",
                    EMERGENCIES + "/" + e.path("id").asText() + (tiepNhan ? "/acknowledge" : "/resolve"), body,
                    tiepNhan ? "Tiếp nhận ca khẩn cấp" : "Kết thúc ca khẩn cấp", dong, null);
        });
    }

    // ---------------------------------------------------------------- cua, ra vao, nhan dien

    @Tool(name = "soan_mo_cua", description = "Soạn mở một cửa tự động từ xa (tên hoặc id từ danh_sach_cua). Chỉ tạo thẻ chờ xác nhận.")
    public String soanMoCua(@ToolParam(description = "Tên hoặc id cửa") String cua,
                            @ToolParam(description = "Lý do mở", required = false) String lyDo,
                            ToolContext ctx) {
        return run(ctx, "soan_mo_cua", cua, () -> {
            String dai = quaDai("Lý do", lyDo, LY_DO_MO_CUA);
            if (dai != null) return thieu(dai);
            RequestUser u = turn(ctx).user();
            String khoa = ngoaiCa(u);
            if (khoa != null) return thieu(khoa);
            QuanLyTools.Chon c = QuanLyTools.chon(gw.get(u, ACCESS + "/doors"), cua, "ten", "cửa", "danh_sach_cua");
            if (c.loi() != null) return thieu(c.loi());
            JsonNode d = c.node();
            String ten = d.path("ten").asText(d.path("deviceId").asText());
            if ("VO_HIEU".equals(d.path("trangThai").asText())) return thieu("Cửa " + ten + " đã bị vô hiệu, không mở được.");
            if (!d.path("trucTuyen").asBoolean(false)) return thieu("Cửa " + ten + " đang mất kết nối, không mở được.");
            ObjectNode body = null;
            List<String> dong = new ArrayList<>(List.of("Cửa: " + ten));
            if (d.path("cameras").isArray() && !d.path("cameras").isEmpty()) {
                List<String> cams = new ArrayList<>();
                d.path("cameras").forEach(x -> cams.add(x.asText()));
                dong.add("Camera: " + String.join(", ", cams));
            }
            if (blank(lyDo) != null) {
                body = om.createObjectNode().put("lyDo", lyDo.trim());
                dong.add("Lý do: " + lyDo.trim());
            }
            return taoThe(store, ctx, "soan_mo_cua", "POST", ACCESS + "/doors/" + d.path("id").asText() + "/open", body,
                    "Mở cửa từ xa", dong, null);
        });
    }

    @Tool(name = "soan_ghi_luot_ra_vao", description = "Soạn ghi lượt ra/vào kiểm tra tay: cư dân (số CCCD), xe (biển số) do hệ thống tự đối chiếu; nhân viên (STAFF) ghi tên và quyết định. Chỉ tạo thẻ.")
    public String soanGhiLuotRaVao(@ToolParam(description = "RESIDENT, VEHICLE hoặc STAFF") String doiTuong,
                                   @ToolParam(description = "Số CCCD (RESIDENT), biển số (VEHICLE) hoặc mã nhân viên (STAFF)") String dinhDanh,
                                   @ToolParam(description = "IN hoặc OUT") String huong,
                                   @ToolParam(description = "Họ tên (bắt buộc với STAFF)", required = false) String hoTen,
                                   @ToolParam(description = "Mã căn hộ", required = false) String maCan,
                                   @ToolParam(description = "STAFF: true = cho qua, false = từ chối", required = false) Boolean choQua,
                                   @ToolParam(description = "Ghi chú (bắt buộc khi từ chối)", required = false) String ghiChu,
                                   ToolContext ctx) {
        return run(ctx, "soan_ghi_luot_ra_vao", doiTuong + "|" + huong + "|" + choQua, () -> {
            String loai = doiTuong == null ? "" : doiTuong.trim().toUpperCase(Locale.ROOT);
            if (!List.of("RESIDENT", "VEHICLE", "STAFF").contains(loai))
                return thieu("Đối tượng phải là RESIDENT, VEHICLE hoặc STAFF. Khách thăm quét mã QR, bưu kiện dùng soan_ghi_nhan_buu_kien.");
            String h = huong == null ? "" : huong.trim().toUpperCase(Locale.ROOT);
            if (!List.of("IN", "OUT").contains(h)) return thieu("Hướng phải là IN (vào) hoặc OUT (ra).");
            if (blank(dinhDanh) == null) return thieu("Thiếu " + (loai.equals("RESIDENT") ? "số CCCD" : loai.equals("VEHICLE") ? "biển số" : "mã nhân viên") + ".");
            boolean tuDoiChieu = !loai.equals("STAFF");
            if (!tuDoiChieu && (blank(hoTen) == null || choQua == null)) return thieu("Nhân viên cần họ tên và quyết định cho qua hay từ chối.");
            boolean tuChoi = !tuDoiChieu && !choQua;
            if (tuChoi && blank(ghiChu) == null) return thieu("Từ chối phải có ghi chú lý do.");
            String dai = dauTien(quaDai("Định danh", dinhDanh, DINH_DANH), quaDai("Họ tên", hoTen, TEN_DOI_TUONG),
                    quaDai("Mã căn", maCan, MA_CAN), quaDai("Ghi chú", ghiChu, GHI_CHU_RA_VAO));
            if (dai != null) return thieu(dai);
            String khoa = ngoaiCa(turn(ctx).user());
            if (khoa != null) return thieu(khoa);
            // RESIDENT/VEHICLE: service tu doi chieu va GHI DE decision; van phai gui vi @NotBlank.
            ObjectNode body = om.createObjectNode().put("subjectType", loai).put("identifier", dinhDanh.trim())
                    .put("accessMethod", loai.equals("RESIDENT") ? "ID_CARD" : loai.equals("VEHICLE") ? "PLATE" : "MANUAL")
                    .put("direction", h).put("decision", tuChoi ? "DENIED" : "ALLOWED");
            if (blank(hoTen) != null) body.put("subjectName", hoTen.trim());
            if (blank(maCan) != null) body.put("apartmentCode", maCan.trim());
            if (blank(ghiChu) != null) body.put("note", ghiChu.trim());
            String nhan = loai.equals("RESIDENT") ? "Cư dân, CCCD " : loai.equals("VEHICLE") ? "Xe, biển số " : "Nhân viên, mã ";
            List<String> dong = new ArrayList<>(List.of("Đối tượng: " + nhan + dinhDanh.trim() + (blank(hoTen) != null ? " – " + hoTen.trim() : ""),
                    "Hướng: " + (h.equals("IN") ? "vào" : "ra"),
                    "Quyết định: " + (tuDoiChieu ? "hệ thống tự đối chiếu dữ liệu đăng ký" : tuChoi ? "từ chối" : "cho qua")));
            if (blank(maCan) != null) dong.add("Căn hộ: " + maCan.trim());
            if (blank(ghiChu) != null) dong.add("Ghi chú: " + ghiChu.trim());
            return taoThe(store, ctx, "soan_ghi_luot_ra_vao", "POST", ACCESS + "/access-events/verify", body, "Ghi lượt ra vào", dong, null);
        });
    }

    @Tool(name = "soan_chot_nhan_dien", description = "Soạn cho qua hoặc từ chối một lượt nhận diện mặt đang chờ (pendingId từ mat_cho_xac_nhan; bỏ trống nếu chỉ có một lượt). Chỉ tạo thẻ chờ xác nhận.")
    public String soanChotNhanDien(@ToolParam(description = "true = cho qua (mở cửa), false = từ chối") Boolean choQua,
                                   @ToolParam(description = "pendingId", required = false) String pendingId,
                                   ToolContext ctx) {
        return run(ctx, "soan_chot_nhan_dien", pendingId + "|" + choQua, () -> {
            if (choQua == null) return thieu("Thiếu quyết định cho qua hay từ chối.");
            RequestUser u = turn(ctx).user();
            String khoa = ngoaiCa(u);
            if (khoa != null) return thieu(khoa);
            List<JsonNode> cho = items(gw.get(u, ACCESS + "/face/pending"));
            JsonNode l = null;
            UUID id = uuid(pendingId);
            if (id != null) {
                for (JsonNode x : cho) if (id.toString().equalsIgnoreCase(x.path("pendingId").asText())) l = x;
                if (l == null) return thieu("Lượt chờ này đã hết hạn hoặc đã được chốt — gọi mat_cho_xac_nhan.");
            } else if (cho.size() == 1) {
                l = cho.get(0);
            } else {
                return thieu(cho.isEmpty() ? "Không có lượt nhận diện nào đang chờ chốt."
                        : "Có " + cho.size() + " lượt đang chờ — gọi mat_cho_xac_nhan rồi hỏi người dùng chọn pendingId.");
            }
            String nguoi = l.path("subjectName").asText(null);
            List<String> dong = new ArrayList<>(List.of("Người: " + (nguoi == null ? "chưa rõ" : nguoi)
                            + (l.hasNonNull("apartmentCode") ? " (căn " + l.path("apartmentCode").asText() + ")" : ""),
                    "Cổng: " + l.path("gate").asText("?") + ", " + ("OUT".equals(l.path("direction").asText()) ? "ra" : "vào")
                            + (l.hasNonNull("cameraName") ? " – camera " + l.path("cameraName").asText() : ""),
                    "Độ giống: " + l.path("similarity").asText() + ", liveness: " + l.path("liveness").asText()));
            if (l.hasNonNull("residentStatus") && !"ACTIVE".equals(l.path("residentStatus").asText()))
                dong.add("Lưu ý: hồ sơ cư dân đang ở trạng thái " + l.path("residentStatus").asText());
            if (blank(l.path("lyDo").asText(null)) != null) dong.add("Lý do hỏi: " + l.path("lyDo").asText());
            dong.add("Quyết định: " + (choQua ? "cho qua" : "từ chối") + " (lượt chờ chỉ hiệu lực ~2 phút từ lúc quét)");
            ObjectNode body = om.createObjectNode().put("pendingId", l.path("pendingId").asText()).put("allow", choQua);
            return taoThe(store, ctx, "soan_chot_nhan_dien", "POST", ACCESS + "/face/confirm", body,
                    choQua ? "Cho qua lượt nhận diện" : "Từ chối lượt nhận diện", dong, null);
        });
    }

    @Tool(name = "soan_khach_vang_lai", description = "Soạn đăng ký khách vãng lai tại cổng (bảo vệ tạo, kèm mã căn được thăm). Chỉ tạo thẻ chờ xác nhận.")
    public String soanKhachVangLai(@ToolParam(description = "Họ tên khách") String hoTen,
                                   @ToolParam(description = "Mã căn được thăm, vd A1-101") String maCan,
                                   @ToolParam(description = "Bắt đầu, ISO-8601 có múi giờ") String tu,
                                   @ToolParam(description = "Kết thúc, ISO-8601 có múi giờ") String den,
                                   @ToolParam(description = "SĐT khách", required = false) String sdt,
                                   @ToolParam(description = "Biển số xe", required = false) String bienSo,
                                   @ToolParam(description = "Ghi chú", required = false) String ghiChu,
                                   ToolContext ctx) {
        return run(ctx, "soan_khach_vang_lai", hoTen + "|" + maCan + "|" + tu + "|" + den, () -> {
            if (blank(hoTen) == null || blank(maCan) == null) return thieu("Thiếu họ tên khách hoặc mã căn được thăm.");
            Instant a = parse(tu), b = parse(den);
            if (a == null || b == null || !b.isAfter(a)) return thieu("Thiếu hoặc sai thời gian bắt đầu/kết thúc của khách.");
            String dai = dauTien(quaDai("Họ tên", hoTen, TEN_KHACH), quaDai("Mã căn", maCan, MA_CAN_KHACH), quaDai("SĐT", sdt, SDT_KHACH),
                    quaDai("Biển số", bienSo, BIEN_SO), quaDai("Ghi chú", ghiChu, GHI_CHU_KHACH));
            if (dai != null) return thieu(dai);
            String khoa = ngoaiCa(turn(ctx).user());
            if (khoa != null) return thieu(khoa);
            ObjectNode body = om.createObjectNode().put("fullName", hoTen.trim()).put("apartmentCode", maCan.trim())
                    .put("validFrom", a.toString()).put("validTo", b.toString());
            List<String> dong = new ArrayList<>(List.of("Khách: " + hoTen.trim(), "Thăm căn: " + maCan.trim(),
                    "Từ " + GIO.format(a) + " đến " + GIO.format(b)));
            if (blank(sdt) != null) { body.put("phone", sdt.trim()); dong.add("SĐT: " + sdt.trim()); }
            if (blank(bienSo) != null) { body.put("plateNumber", bienSo.trim()); dong.add("Biển số: " + bienSo.trim()); }
            if (blank(ghiChu) != null) { body.put("note", ghiChu.trim()); dong.add("Ghi chú: " + ghiChu.trim()); }
            return taoThe(store, ctx, "soan_khach_vang_lai", "POST", "/api/v1/residence/visitors", body, "Đăng ký khách vãng lai", dong, null);
        });
    }

    // ---------------------------------------------------------------- tuan tra cua toi

    @Tool(name = "soan_cham_diem_tuan_tra", description = "Soạn đánh dấu OK các điểm kiểm tra của ca đang trực (tên/id, cách nhau dấu phẩy; trống = mọi điểm chưa kiểm). Điểm có vấn đề cần ảnh: làm trên app.")
    public String soanChamDiemTuanTra(@ToolParam(description = "Tên hoặc id các điểm, cách nhau dấu phẩy", required = false) String diem,
                                      @ToolParam(description = "Ghi chú", required = false) String ghiChu,
                                      ToolContext ctx) {
        return run(ctx, "soan_cham_diem_tuan_tra", diem, () -> {
            String dai = quaDai("Ghi chú", ghiChu, GHI_CHU_TUAN_TRA);
            if (dai != null) return thieu(dai);
            JsonNode ca = gw.get(turn(ctx).user(), PATROL_ME + "/current");
            String loi = loiCa(ca);
            if (loi != null) return thieu(loi);
            String pcId = ca.path("phanCong").path("id").asText();
            ArrayNode ds = om.createArrayNode();
            for (JsonNode d : items(ca.path("diem"))) {
                if (d.path("dangDung").asBoolean(true)) ds.add(((ObjectNode) d.deepCopy()).put("id", d.path("diemId").asText()));
            }
            List<JsonNode> chon = new ArrayList<>();
            if (blank(diem) == null) {
                for (JsonNode d : ds) if (d.path("trangThai").isNull() || d.path("trangThai").isMissingNode()) chon.add(d);
                if (chon.isEmpty()) return thieu("Mọi điểm của ca này đã được kiểm tra.");
            } else {
                Set<String> daChon = new LinkedHashSet<>();
                for (String p : diem.split("[,;]+")) {
                    if (blank(p) == null) continue;
                    QuanLyTools.Chon c = QuanLyTools.chon(ds, p, "ten", "điểm kiểm tra", "tuan_tra_cua_toi");
                    if (c.loi() != null) return thieu(c.loi());
                    if (daChon.add(c.node().path("id").asText())) chon.add(c.node());
                }
                if (chon.isEmpty()) return thieu("Thiếu tên điểm kiểm tra.");
            }
            String path = PATROL_ME + "/assignments/" + pcId + "/checkpoints/";
            ObjectNode body = om.createObjectNode().put("trangThai", "OK");
            if (blank(ghiChu) != null) body.put("ghiChu", ghiChu.trim());
            List<String> dong = new ArrayList<>(List.of("Ca: " + moTaCa(ca), "Kết quả: OK"));
            if (blank(ghiChu) != null) dong.add("Ghi chú: " + ghiChu.trim());
            if (chon.size() == 1) {
                JsonNode d = chon.get(0);
                dong.add(1, "Điểm: " + d.path("ten").asText());
                return taoThe(store, ctx, "soan_cham_diem_tuan_tra", "PUT", path + d.path("id").asText(), body,
                        "Chấm điểm tuần tra", dong, null);
            }
            List<PendingAction.Goi> loat = new ArrayList<>();
            for (JsonNode d : chon) loat.add(new PendingAction.Goi("PUT", path + d.path("id").asText(), body, d.path("ten").asText()));
            dong.add(1, chon.size() + " điểm: " + String.join(", ", loat.stream().map(PendingAction.Goi::moTa).toList()));
            return taoThe(store, ctx, "soan_cham_diem_tuan_tra", null, null, null, "Chấm điểm tuần tra", dong, loat);
        });
    }

    @Tool(name = "soan_ban_giao_ca", description = "Soạn biên bản bàn giao ca đang trực (hệ thống tự chụp tiến độ điểm và sự cố đang mở). Chỉ tạo thẻ chờ xác nhận.")
    public String soanBanGiaoCa(@ToolParam(description = "Ghi chú bàn giao", required = false) String ghiChu, ToolContext ctx) {
        return run(ctx, "soan_ban_giao_ca", "{}", () -> {
            String dai = quaDai("Ghi chú", ghiChu, GHI_CHU_TUAN_TRA);
            if (dai != null) return thieu(dai);
            JsonNode ca = gw.get(turn(ctx).user(), PATROL_ME + "/current");
            String loi = loiCa(ca);
            if (loi != null) return thieu(loi);
            ObjectNode body = om.createObjectNode();
            if (blank(ghiChu) != null) body.put("ghiChu", ghiChu.trim());
            List<String> dong = new ArrayList<>(List.of("Ca: " + moTaCa(ca),
                    "Đã kiểm tra: " + ca.path("daKiemTra").asInt() + "/" + ca.path("tongDiem").asInt() + " điểm"));
            if (blank(ghiChu) != null) dong.add("Ghi chú: " + ghiChu.trim());
            return taoThe(store, ctx, "soan_ban_giao_ca", "POST", PATROL_ME + "/assignments/" + ca.path("phanCong").path("id").asText() + "/handover",
                    body, "Bàn giao ca", dong, null);
        });
    }

    @Tool(name = "soan_nhan_ban_giao", description = "Soạn nhận biên bản bàn giao ca (id từ tuan_tra_cua_toi; bỏ trống nếu chỉ có một biên bản chờ nhận). Chỉ tạo thẻ chờ xác nhận.")
    public String soanNhanBanGiao(@ToolParam(description = "id biên bản", required = false) String banGiaoId, ToolContext ctx) {
        return run(ctx, "soan_nhan_ban_giao", banGiaoId, () -> {
            RequestUser u = turn(ctx).user();
            String khoa = ngoaiCa(u);
            if (khoa != null) return thieu(khoa);
            JsonNode bg = gw.get(u, PATROL_ME + "/handovers");
            List<JsonNode> cho = items(bg == null ? null : bg.path("choNhan")).stream()
                    .filter(x -> x.path("coTheNhan").asBoolean(false)).toList();
            JsonNode b;
            UUID id = uuid(banGiaoId);
            if (id != null) {
                b = findById(arr(cho), id);
                if (b == null) return thieu("Không có biên bản chờ bạn nhận với id này — gọi tuan_tra_cua_toi.");
            } else if (cho.size() == 1) {
                b = cho.get(0);
            } else {
                return thieu(cho.isEmpty() ? "Không có biên bản bàn giao nào đang chờ bạn nhận."
                        : "Có " + cho.size() + " biên bản chờ nhận — gọi tuan_tra_cua_toi rồi hỏi người dùng chọn id.");
            }
            List<String> dong = new ArrayList<>(List.of("Người giao: " + b.path("nguoiGiao").asText("?"),
                    "Ca giao: " + b.path("caTruc").asText() + " – " + b.path("khuVuc").asText() + ", " + b.path("ngay").asText(),
                    "Giao lúc: " + gio(b.path("giaoLuc").asText())));
            if (blank(b.path("ghiChu").asText(null)) != null) dong.add("Ghi chú: " + b.path("ghiChu").asText());
            return taoThe(store, ctx, "soan_nhan_ban_giao", "POST", PATROL_ME + "/handovers/" + b.path("id").asText() + "/receive",
                    null, "Nhận bàn giao ca", dong, null);
        });
    }

    // ---------------------------------------------------------------- tien ich noi bo

    /**
     * Gateway khoa ghi cua nguoi CHI la SECURITY khi ngoai ca (ShiftGuardFilter); khi do API tra 403 va
     * the se bao "khong co quyen" — sai ly do. Hoi truoc /patrol/me/trong-ca; loi khi hoi thi bo qua.
     */
    String ngoaiCa(RequestUser u) {
        if (!u.hasRole("SECURITY") || u.hasRole("ADMIN") || u.hasRole("MANAGER")) return null;
        try {
            JsonNode k = gw.get(u, PATROL_ME + "/trong-ca");
            if (k != null && k.path("batBuoc").asBoolean(false) && !k.path("dangTrongCa").asBoolean(true)) {
                return "Bạn đang ngoài ca trực nên hệ thống chỉ cho xem, chưa ghi được thao tác này. Báo người dùng chờ vào ca hoặc nhờ bảo vệ đang trực / ban quản lý.";
            }
        } catch (Exception e) {
            // khong chan: gateway van kiem lai khi xac nhan
        }
        return null;
    }

    /** Ca hien tai dung duoc de ghi: co phan cong, dang trong gio, chua ban giao. */
    private static String loiCa(JsonNode ca) {
        if (ca == null || ca.path("phanCong").isNull() || ca.path("phanCong").isMissingNode())
            return "Bạn không có ca trực nào đang diễn ra.";
        if (!ca.path("dangTrongCa").asBoolean(false)) return "Chưa tới giờ ca " + moTaCa(ca) + " — chỉ ghi được trong giờ ca.";
        if (ca.path("daBanGiao").asBoolean(false)) return "Ca " + moTaCa(ca) + " đã bàn giao, không sửa được nữa.";
        return null;
    }

    private static String moTaCa(JsonNode ca) {
        JsonNode p = ca.path("phanCong");
        return p.path("caTrucTen").asText() + " – " + p.path("khuVucTen").asText() + ", " + p.path("ngay").asText();
    }

    private static String moTaDon(JsonNode p) {
        return p.path("residentName").asText() + " (căn " + p.path("apartmentCode").asText("?") + ") – "
                + p.path("quantity").asInt() + " kiện" + (blank(p.path("note").asText(null)) != null ? ", " + p.path("note").asText() : "");
    }

    /** Cat gon mang JSON (hoac trang {items}) chi giu cac truong can cho LLM. */
    private ArrayNode chon(JsonNode n, String... truong) {
        ArrayNode out = om.createArrayNode();
        for (JsonNode x : items(n)) {
            ObjectNode o = out.addObject();
            for (String t : truong) if (x.has(t)) o.set(t, x.get(t));
        }
        return out;
    }

    private ArrayNode arr(List<JsonNode> l) {
        ArrayNode a = om.createArrayNode();
        l.forEach(a::add);
        return a;
    }

    private static String gio(String iso) {
        Instant t = parse(iso);
        return t == null ? iso : GIO.format(t);
    }

    private static LocalDate ngay(String s, LocalDate macDinh) {
        if (blank(s) == null) return macDinh;
        try { return LocalDate.parse(s.trim()); } catch (Exception e) { return null; }
    }

    private static UUID uuid(String s) {
        try { return s == null ? null : UUID.fromString(s.trim()); } catch (Exception e) { return null; }
    }
}
