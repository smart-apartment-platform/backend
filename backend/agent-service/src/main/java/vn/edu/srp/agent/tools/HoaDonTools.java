package vn.edu.srp.agent.tools;

import static vn.edu.srp.agent.tools.WriteTools.dauTien;
import static vn.edu.srp.agent.tools.WriteTools.quaDai;
import static vn.edu.srp.agent.tools.WriteTools.taoThe;
import static vn.edu.srp.agent.tools.WriteTools.thieu;
import static vn.edu.srp.agent.tools.ResidentTools.blank;
import static vn.edu.srp.agent.tools.ToolSupport.run;
import static vn.edu.srp.agent.tools.ToolSupport.turn;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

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
import vn.edu.srp.agent.repository.PendingActionStore;

/**
 * Hoa don cho ban quan ly (billing-service): tra cuu, tao/sua/huy, phat hanh hang loat, chay tu dong,
 * sua don gia loai phi. Tool ghi chi soan the (giong WriteTools). billing-service chan ghi theo X-Roles
 * (chi ADMIN/MANAGER) — gateway cho ca RESIDENT vao billing/**, nen luat RULES phai la MANAGER.
 * Ghi nhan thanh toan tay: API bat buoc header Idempotency-Key, ActionService gui id the lam khoa.
 */
@Component
public class HoaDonTools {

    private static final String INV = "/api/v1/billing/invoices";
    private static final String FEE = "/api/v1/billing/fee-types";
    private static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter NGAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final Pattern KY = Pattern.compile("\\d{4}-(0[1-9]|1[0-2])");
    private static final Pattern MA_PHI = Pattern.compile("[A-Z0-9_]{1,30}");
    private static final Set<String> TRANG_THAI = Set.of("PAID", "UNPAID", "PROCESSING", "OVERDUE", "CANCELLED");
    private static final Map<String, String> TEN_TT = Map.of("PAID", "Đã thanh toán", "UNPAID", "Chưa thanh toán",
            "PROCESSING", "Đang xử lý", "OVERDUE", "Quá hạn", "CANCELLED", "Đã hủy");
    private static final Set<String> CO_CHI_SO = Set.of("ELECTRIC", "WATER");
    /** Gioi han theo DTO billing: CreateInvoiceRequest/UpdateInvoiceRequest/ItemRequest/UpdateFeeTypeRequest. */
    static final int MA_CAN = 20, GHI_CHU = 500, TEN_KHOAN = 100, TEN_PHI = 100, DON_VI = 20;
    static final long DON_GIA_TOI_DA = 10_000_000L;
    static final BigDecimal CHI_SO_TOI_DA = new BigDecimal("99999999");
    static final int HIEN_TOI_DA = 50, CAN_TOI_DA = 500;

    private final PendingActionStore store;
    private final GatewayClient gw;
    private final ObjectMapper om = new ObjectMapper();

    public HoaDonTools(PendingActionStore store, GatewayClient gw) {
        this.store = store;
        this.gw = gw;
    }

    /** Mot dong hoa don LLM truyen vao. Dien/nuoc co chi so thi server tu tinh tien. */
    public record Khoan(
            @ToolParam(description = "Mã loại phí, vd MANAGEMENT, ELECTRIC, WATER (xem don_gia_loai_phi)") String loaiPhi,
            @ToolParam(description = "Tên dòng; trống = tên loại phí", required = false) String ten,
            @ToolParam(description = "Số tiền VND (bỏ qua nếu điện/nước có chỉ số)", required = false) Long soTien,
            @ToolParam(description = "Chỉ số cũ (điện/nước)", required = false) BigDecimal chiSoCu,
            @ToolParam(description = "Chỉ số mới (điện/nước)", required = false) BigDecimal chiSoMoi,
            @ToolParam(description = "Đơn giá; trống = đơn giá hiện hành", required = false) Long donGia) { }

    // ---------------------------------------------------------------- doc

    @Tool(name = "tra_hoa_don", description = "Tra hóa đơn theo mã căn, kỳ YYYY-MM, trạng thái (PAID, UNPAID, PROCESSING, OVERDUE, CANCELLED). Trả id, tổng tiền, đã thu, còn nợ.")
    public String traHoaDon(@ToolParam(description = "Mã căn, vd A1-101", required = false) String maCan,
                            @ToolParam(description = "Kỳ YYYY-MM", required = false) String ky,
                            @ToolParam(description = "Trạng thái, có thể nhiều: UNPAID,OVERDUE", required = false) String trangThai,
                            ToolContext ctx) {
        return run(ctx, "tra_hoa_don", maCan + "|" + ky + "|" + trangThai, () -> {
            String k = blank(ky) == null ? null : ky.trim();
            if (k != null && !KY.matcher(k).matches()) return thieu("Kỳ phải dạng YYYY-MM.");
            String tt = trangThai(trangThai);
            if (tt == null) return thieu("Trạng thái chỉ gồm PAID, UNPAID, PROCESSING, OVERDUE, CANCELLED.");
            JsonNode trang = hoaDon(turn(ctx).user(), tt, blank(maCan), k, HIEN_TOI_DA);
            ArrayNode out = om.createArrayNode();
            for (JsonNode n : trang.path("items")) out.add(gon(n));
            long tong = trang.path("total").asLong(out.size());
            ObjectNode o = om.createObjectNode().put("soHoaDon", tong);
            if (tong > HIEN_TOI_DA) o.put("ghiChu", "Chỉ hiện " + HIEN_TOI_DA + " hóa đơn mới nhất, lọc thêm theo căn/kỳ/trạng thái.");
            o.set("hoaDon", out);
            return o;
        });
    }

    @Tool(name = "chi_tiet_hoa_don", description = "Chi tiết một hóa đơn (các khoản, chỉ số điện nước, lần thanh toán). Nhận id, hoặc mã căn + kỳ.")
    public String chiTietHoaDon(@ToolParam(description = "id hóa đơn", required = false) String hoaDonId,
                                @ToolParam(description = "Mã căn (khi không có id)", required = false) String maCan,
                                @ToolParam(description = "Kỳ YYYY-MM (khi không có id)", required = false) String ky,
                                ToolContext ctx) {
        return run(ctx, "chi_tiet_hoa_don", hoaDonId + "|" + maCan + "|" + ky, () -> {
            Tim t = tim(turn(ctx).user(), hoaDonId, maCan, ky);
            if (t.loi != null) return thieu(t.loi);
            JsonNode n = t.node;
            ObjectNode o = gon(n).put("ngayPhatHanh", n.path("issueDate").asText(null)).put("ghiChu", n.path("note").asText(null));
            ArrayNode khoan = o.putArray("khoan");
            for (JsonNode it : n.path("items")) {
                ObjectNode k = khoan.addObject().put("ten", it.path("name").asText()).put("loaiPhi", it.path("feeTypeCode").asText())
                        .put("soTien", it.path("amount").asLong());
                if (it.hasNonNull("chiSoCu")) {
                    k.set("chiSoCu", it.get("chiSoCu"));
                    k.set("chiSoMoi", it.get("chiSoMoi"));
                    k.set("soLuong", it.get("soLuong"));
                    k.set("donGia", it.get("donGia"));
                    k.put("donVi", it.path("unit").asText(null));
                }
            }
            ArrayNode tt = o.putArray("thanhToan");
            for (JsonNode p : n.path("payments")) {
                tt.addObject().put("soTien", p.path("amount").asLong()).put("hinhThuc", p.path("method").asText())
                        .put("luc", p.path("paidAt").asText(null));
            }
            return o;
        });
    }

    @Tool(name = "don_gia_loai_phi", description = "Danh mục loại phí: mã, tên, đơn vị, đơn giá VND, đang dùng hay đã tắt.")
    public String donGiaLoaiPhi(ToolContext ctx) {
        return run(ctx, "don_gia_loai_phi", "{}", () -> gw.get(turn(ctx).user(), FEE));
    }

    // ---------------------------------------------------------------- ghi

    @Tool(name = "soan_tao_hoa_don", description = "Soạn tạo một hóa đơn lẻ cho một căn trong một kỳ, gồm các khoản phí. Chỉ tạo thẻ chờ xác nhận.")
    public String soanTaoHoaDon(@ToolParam(description = "Mã căn, vd A1-101") String maCan,
                                @ToolParam(description = "Kỳ YYYY-MM") String ky,
                                @ToolParam(description = "Hạn thanh toán YYYY-MM-DD") String hanThanhToan,
                                @ToolParam(description = "Các khoản phí") List<Khoan> cacKhoan,
                                @ToolParam(description = "Ghi chú", required = false) String ghiChu,
                                ToolContext ctx) {
        return run(ctx, "soan_tao_hoa_don", maCan + "|" + ky + "|" + hanThanhToan, () -> {
            if (blank(maCan) == null) return thieu("Thiếu mã căn hộ.");
            String k = blank(ky) == null ? null : ky.trim();
            if (k == null || !KY.matcher(k).matches()) return thieu("Thiếu hoặc sai kỳ (YYYY-MM).");
            LocalDate han = ngay(hanThanhToan);
            if (han == null) return thieu("Thiếu hoặc sai hạn thanh toán (YYYY-MM-DD).");
            if (cacKhoan == null || cacKhoan.isEmpty()) return thieu("Hóa đơn cần ít nhất một khoản phí.");
            String dai = dauTien(quaDai("Mã căn", maCan, MA_CAN), quaDai("Ghi chú", ghiChu, GHI_CHU));
            if (dai != null) return thieu(dai);
            RequestUser u = turn(ctx).user();
            String can = maCan.trim();
            JsonNode daCo = timTheoCanKy(u, can, k);
            if (daCo != null) return thieu("Căn " + can + " đã có hóa đơn kỳ " + k + " (" + daCo.path("code").asText()
                    + ", " + tenTT(daCo.path("status").asText()) + ", id " + daCo.path("id").asText() + "). Dùng soan_sua_hoa_don nếu cần sửa.");
            Map<String, JsonNode> phi = loaiPhi(u);
            ArrayNode items = om.createArrayNode();
            List<String> dong = new ArrayList<>(List.of("Căn: " + can + " – kỳ " + k, "Hạn thanh toán: " + NGAY.format(han)));
            long tong = 0;
            for (Khoan kh : cacKhoan) {
                Object loi = khoan(kh, phi, items, dong);
                if (loi instanceof String s) return thieu(s);
                tong += (Long) loi;
            }
            dong.add("Tổng (dự kiến): " + tien(tong));
            ObjectNode body = om.createObjectNode().put("apartmentCode", can).put("period", k).put("dueDate", han.toString());
            body.set("items", items);
            if (blank(ghiChu) != null) {
                body.put("note", ghiChu.trim());
                dong.add("Ghi chú: " + ghiChu.trim());
            }
            return taoThe(store, ctx, "soan_tao_hoa_don", "POST", INV, body, "Tạo hóa đơn", dong, null);
        });
    }

    @Tool(name = "soan_sua_hoa_don", description = "Soạn sửa hóa đơn: đổi hạn (chỉ khi chưa thanh toán), ghi chú, hoặc hủy. Nhận id, hoặc mã căn + kỳ. Chỉ tạo thẻ chờ xác nhận.")
    public String soanSuaHoaDon(@ToolParam(description = "id hóa đơn", required = false) String hoaDonId,
                                @ToolParam(description = "Mã căn (khi không có id)", required = false) String maCan,
                                @ToolParam(description = "Kỳ YYYY-MM (khi không có id)", required = false) String ky,
                                @ToolParam(description = "Hạn mới YYYY-MM-DD", required = false) String hanMoi,
                                @ToolParam(description = "Ghi chú mới", required = false) String ghiChu,
                                @ToolParam(description = "true = hủy hóa đơn", required = false) Boolean huy,
                                ToolContext ctx) {
        return run(ctx, "soan_sua_hoa_don", hoaDonId + "|" + maCan + "|" + ky + "|" + hanMoi + "|" + huy, () -> {
            boolean h = Boolean.TRUE.equals(huy);
            LocalDate han = ngay(hanMoi);
            if (blank(hanMoi) != null && han == null) return thieu("Hạn mới phải dạng YYYY-MM-DD.");
            if (!h && han == null && blank(ghiChu) == null) return thieu("Chưa rõ cần sửa gì: hạn, ghi chú hay hủy hóa đơn.");
            if (h && han != null) return thieu("Hủy hóa đơn thì không đổi hạn cùng lúc.");
            String dai = quaDai("Ghi chú", ghiChu, GHI_CHU);
            if (dai != null) return thieu(dai);
            Tim t = tim(turn(ctx).user(), hoaDonId, maCan, ky);
            if (t.loi != null) return thieu(t.loi);
            JsonNode n = t.node;
            String st = n.path("status").asText();
            if (h && (st.equals("PAID") || st.equals("CANCELLED"))) return thieu("Hóa đơn đang " + tenTT(st) + ", không hủy được.");
            if (han != null && !st.equals("UNPAID")) return thieu("Chỉ đổi hạn được khi hóa đơn chưa thanh toán (đang " + tenTT(st) + ").");
            ObjectNode body = om.createObjectNode();
            List<String> dong = new ArrayList<>(List.of("Hóa đơn: " + n.path("code").asText() + " – căn " + n.path("apartmentCode").asText()
                    + " kỳ " + n.path("period").asText() + " (" + tien(n.path("totalAmount").asLong()) + ", " + tenTT(st) + ")"));
            if (han != null) {
                body.put("dueDate", han.toString());
                dong.add("Hạn: " + ngayVn(n.path("dueDate").asText()) + " → " + NGAY.format(han));
            }
            if (blank(ghiChu) != null) {
                body.put("note", ghiChu.trim());
                dong.add("Ghi chú: " + ghiChu.trim());
            }
            if (h) {
                body.put("status", "CANCELLED");
                dong.add("Hủy hóa đơn");
            }
            return taoThe(store, ctx, "soan_sua_hoa_don", "PATCH", INV + "/" + n.path("id").asText(), body,
                    h ? "Hủy hóa đơn" : "Sửa hóa đơn", dong, null);
        });
    }

    @Tool(name = "soan_ghi_nhan_thanh_toan", description = "Soạn ghi nhận cư dân đã trả tiền mặt/chuyển khoản cho một hóa đơn (id, hoặc mã căn + kỳ). Trống số tiền = trả hết phần còn nợ. Chỉ tạo thẻ.")
    public String soanGhiNhanThanhToan(@ToolParam(description = "id hóa đơn", required = false) String hoaDonId,
                                       @ToolParam(description = "Mã căn (khi không có id)", required = false) String maCan,
                                       @ToolParam(description = "Kỳ YYYY-MM (khi không có id)", required = false) String ky,
                                       @ToolParam(description = "Số tiền VND; trống = toàn bộ còn nợ", required = false) Long soTien,
                                       ToolContext ctx) {
        return run(ctx, "soan_ghi_nhan_thanh_toan", hoaDonId + "|" + maCan + "|" + ky + "|" + soTien, () -> {
            if (soTien != null && soTien <= 0) return thieu("Số tiền phải lớn hơn 0.");
            Tim t = tim(turn(ctx).user(), hoaDonId, maCan, ky);
            if (t.loi != null) return thieu(t.loi);
            ObjectNode g = gon(t.node);
            String st = g.path("trangThai").asText();
            long conNo = g.path("conNo").asLong();
            if (st.equals("PAID") || st.equals("CANCELLED") || conNo <= 0) return thieu("Hóa đơn đang " + tenTT(st) + ", không còn nợ để ghi nhận.");
            long tra = soTien == null ? conNo : soTien;
            if (tra > conNo) return thieu("Số tiền " + tien(tra) + " vượt phần còn nợ " + tien(conNo) + ".");
            // Idempotency-Key = id the (ActionService gui kem): bam Xac nhan hai lan khong thu hai lan.
            return taoThe(store, ctx, "soan_ghi_nhan_thanh_toan", "POST", INV + "/" + g.path("id").asText() + "/payments",
                    om.createObjectNode().put("amount", tra), "Ghi nhận thanh toán",
                    List.of("Hóa đơn: " + g.path("ma").asText() + " – căn " + g.path("can").asText() + " kỳ " + g.path("ky").asText(),
                            "Tổng " + tien(g.path("tongTien").asLong()) + ", đã thu " + tien(g.path("daThu").asLong()) + ", còn nợ " + tien(conNo),
                            "Ghi nhận thu: " + tien(tra) + (tra == conNo ? " (trả hết)" : " (trả một phần)")), null);
        });
    }

    @Tool(name = "soan_phat_hanh_hoa_don", description = "Soạn phát hành hóa đơn phí quản lý hàng loạt cho một kỳ: mọi căn đang ở hoặc danh sách mã căn. Căn đã có hóa đơn kỳ đó bị bỏ qua. Chỉ tạo thẻ.")
    public String soanPhatHanhHoaDon(@ToolParam(description = "Kỳ YYYY-MM") String ky,
                                     @ToolParam(description = "Hạn thanh toán YYYY-MM-DD") String hanThanhToan,
                                     @ToolParam(description = "Mã căn cách nhau dấu phẩy; trống = mọi căn đang ở", required = false) String cacCan,
                                     ToolContext ctx) {
        return run(ctx, "soan_phat_hanh_hoa_don", ky + "|" + hanThanhToan + "|" + cacCan, () -> {
            String k = blank(ky) == null ? null : ky.trim();
            if (k == null || !KY.matcher(k).matches()) return thieu("Thiếu hoặc sai kỳ (YYYY-MM).");
            LocalDate han = ngay(hanThanhToan);
            if (han == null) return thieu("Thiếu hoặc sai hạn thanh toán (YYYY-MM-DD).");
            Set<String> can = new LinkedHashSet<>();
            if (blank(cacCan) != null) {
                for (String c : cacCan.split("[,;\\s]+")) {
                    if (c.isBlank()) continue;
                    if (c.length() > MA_CAN) return thieu("Mã căn \"" + c + "\" dài quá " + MA_CAN + " ký tự.");
                    can.add(c.trim());
                }
                if (can.isEmpty()) return thieu("Danh sách mã căn trống.");
                if (can.size() > CAN_TOI_DA) return thieu("Tối đa " + CAN_TOI_DA + " căn mỗi lần; để trống để phát hành cho mọi căn đang ở.");
            }
            ObjectNode body = om.createObjectNode().put("period", k).put("dueDate", han.toString());
            if (!can.isEmpty()) can.forEach(body.putArray("apartmentCodes")::add);
            return taoThe(store, ctx, "soan_phat_hanh_hoa_don", "POST", INV + "/generate", body, "Phát hành hóa đơn hàng loạt",
                    List.of("Kỳ: " + k, "Hạn thanh toán: " + NGAY.format(han),
                            "Căn: " + (can.isEmpty() ? "mọi căn đang ở" : can.size() + " căn – " + String.join(", ", can)),
                            "Mỗi căn một dòng phí quản lý theo mức phí của căn; căn đã có hóa đơn kỳ này hoặc phí 0đ bị bỏ qua."), null);
        });
    }

    @Tool(name = "soan_chay_hoa_don_tu_dong", description = "Soạn chạy ngay đợt tạo hóa đơn tự động cho kỳ hiện tại (mỗi kỳ chỉ chạy một lần). Chỉ tạo thẻ chờ xác nhận.")
    public String soanChayHoaDonTuDong(ToolContext ctx) {
        return run(ctx, "soan_chay_hoa_don_tu_dong", "{}", () -> {
            String ky = YearMonth.from(Instant.ofEpochMilli(turn(ctx).startedAt()).atZone(VN)).toString();
            JsonNode runs = gw.get(turn(ctx).user(), INV + "/auto-runs");
            for (JsonNode r : runs) {
                if (ky.equals(r.path("period").asText()) && !r.hasNonNull("error")) {
                    return thieu("Kỳ " + ky + " đã chạy tạo hóa đơn tự động (tạo " + r.path("createdCount").asText("?")
                            + ", bỏ qua " + r.path("skippedCount").asText("?") + "), không chạy lại được. Dùng soan_phat_hanh_hoa_don nếu cần.");
                }
            }
            return taoThe(store, ctx, "soan_chay_hoa_don_tu_dong", "POST", INV + "/auto-runs/run-now", null, "Chạy tạo hóa đơn tự động",
                    List.of("Kỳ: " + ky, "Phát hành hóa đơn phí quản lý cho mọi căn đang ở, hạn theo cấu hình hệ thống."), null);
        });
    }

    @Tool(name = "soan_sua_don_gia", description = "Soạn sửa một loại phí (mã từ don_gia_loai_phi): đơn giá, tên, đơn vị, bật/tắt. Trường để trống giữ nguyên. Chỉ tạo thẻ chờ xác nhận.")
    public String soanSuaDonGia(@ToolParam(description = "Mã loại phí, vd ELECTRIC") String maLoaiPhi,
                                @ToolParam(description = "Đơn giá mới VND", required = false) Long donGia,
                                @ToolParam(description = "Tên mới", required = false) String ten,
                                @ToolParam(description = "Đơn vị mới, vd kWh", required = false) String donVi,
                                @ToolParam(description = "true = đang dùng, false = tắt", required = false) Boolean dangDung,
                                ToolContext ctx) {
        return run(ctx, "soan_sua_don_gia", maLoaiPhi + "|" + donGia + "|" + ten + "|" + donVi + "|" + dangDung, () -> {
            if (blank(maLoaiPhi) == null) return thieu("Thiếu mã loại phí.");
            if (donGia == null && blank(ten) == null && blank(donVi) == null && dangDung == null) return thieu("Chưa rõ cần sửa gì của loại phí.");
            if (donGia != null && (donGia < 0 || donGia > DON_GIA_TOI_DA)) return thieu("Đơn giá phải từ 0 đến " + tien(DON_GIA_TOI_DA) + ".");
            String dai = dauTien(quaDai("Tên", ten, TEN_PHI), quaDai("Đơn vị", donVi, DON_VI));
            if (dai != null) return thieu(dai);
            JsonNode f = loaiPhi(turn(ctx).user()).get(maLoaiPhi.trim().toUpperCase(Locale.ROOT));
            if (f == null) return thieu("Không có loại phí \"" + maLoaiPhi.trim() + "\" — gọi don_gia_loai_phi để xem mã.");
            String code = f.path("code").asText();
            if (!MA_PHI.matcher(code).matches()) return thieu("Mã loại phí không hợp lệ.");
            String tenMoi = blank(ten) == null ? f.path("name").asText() : ten.trim();
            String dvMoi = blank(donVi) == null ? f.path("unit").asText() : donVi.trim();
            long giaCu = f.path("unitPrice").asLong(), giaMoi = donGia == null ? giaCu : donGia;
            boolean dungCu = f.path("active").asBoolean(), dungMoi = dangDung == null ? dungCu : dangDung;
            ObjectNode body = om.createObjectNode().put("name", tenMoi).put("unit", dvMoi).put("unitPrice", giaMoi).put("active", dungMoi);
            List<String> dong = new ArrayList<>(List.of("Loại phí: " + f.path("name").asText() + " (" + code + ")"));
            dong.add("Đơn giá: " + tien(giaCu) + "/" + f.path("unit").asText() + (giaMoi == giaCu && dvMoi.equals(f.path("unit").asText())
                    ? " (giữ nguyên)" : " → " + tien(giaMoi) + "/" + dvMoi));
            if (!tenMoi.equals(f.path("name").asText())) dong.add("Tên mới: " + tenMoi);
            if (dungMoi != dungCu) dong.add(dungMoi ? "Bật lại loại phí" : "Tắt loại phí (hóa đơn mới không dùng được)");
            dong.add("Chỉ áp dụng cho hóa đơn tạo sau khi sửa.");
            return taoThe(store, ctx, "soan_sua_don_gia", "PUT", FEE + "/" + code, body, "Sửa đơn giá loại phí", dong, null);
        });
    }

    // ---------------------------------------------------------------- noi bo

    record Tim(JsonNode node, String loi) {}

    /** Tim hoa don theo id (GET /invoices/{id}) hoac theo ma can + ky (billing loc). */
    private Tim tim(RequestUser u, String id, String maCan, String ky) {
        if (blank(id) != null) {
            UUID uid;
            try { uid = UUID.fromString(id.trim()); } catch (Exception e) { return new Tim(null, "id hóa đơn không hợp lệ — gọi tra_hoa_don để lấy id."); }
            return new Tim(gw.get(u, INV + "/" + uid), null);
        }
        if (blank(maCan) == null || blank(ky) == null) return new Tim(null, "Thiếu id hóa đơn, hoặc mã căn + kỳ.");
        if (!KY.matcher(ky.trim()).matches()) return new Tim(null, "Kỳ phải dạng YYYY-MM.");
        JsonNode n = timTheoCanKy(u, maCan.trim(), ky.trim());
        if (n == null) return new Tim(null, "Không tìm thấy hóa đơn của căn " + maCan.trim() + " kỳ " + ky.trim() + ".");
        return new Tim(n, null);
    }

    /** Moi can moi ky toi da mot hoa don (billing kiem existsByApartmentCodeAndPeriod, ke ca da huy). */
    private JsonNode timTheoCanKy(RequestUser u, String can, String ky) {
        JsonNode n = hoaDon(u, "", can, ky, 1).path("items").path(0);
        return n.isMissingNode() ? null : n;
    }

    /** Trang dau (moi nhat truoc) danh sach hoa don, billing loc theo trang thai/can/ky; tham so null/rong = khong loc. */
    private JsonNode hoaDon(RequestUser u, String status, String can, String ky, int size) {
        JsonNode trang = gw.get(u, GatewayClient.uri(INV, "size", String.valueOf(size), "page", "0",
                "status", blank(status), "apartmentCode", blank(can), "period", ky));
        return trang == null ? om.createObjectNode() : trang;
    }

    /** "" = khong loc; null = sai. Chi gia tri trong TRANG_THAI nen ghep vao query an toan. */
    static String trangThai(String s) {
        if (blank(s) == null) return "";
        List<String> out = new ArrayList<>();
        for (String p : s.split("[,;\\s]+")) {
            if (p.isBlank()) continue;
            String v = p.trim().toUpperCase(Locale.ROOT);
            if (!TRANG_THAI.contains(v)) return null;
            if (!out.contains(v)) out.add(v);
        }
        return String.join(",", out);
    }

    private ObjectNode gon(JsonNode n) {
        long tong = n.path("totalAmount").asLong(), daThu = 0;
        for (JsonNode p : n.path("payments")) daThu += p.path("amount").asLong();
        return om.createObjectNode().put("id", n.path("id").asText()).put("ma", n.path("code").asText())
                .put("can", n.path("apartmentCode").asText()).put("ky", n.path("period").asText())
                .put("trangThai", n.path("status").asText()).put("han", n.path("dueDate").asText(null))
                .put("tongTien", tong).put("daThu", daThu)
                .put("conNo", n.path("status").asText().equals("CANCELLED") ? 0 : Math.max(0, tong - daThu));
    }

    private Map<String, JsonNode> loaiPhi(RequestUser u) {
        Map<String, JsonNode> m = new java.util.HashMap<>();
        JsonNode list = gw.get(u, FEE);
        if (list != null) for (JsonNode f : list) m.put(f.path("code").asText().toUpperCase(Locale.ROOT), f);
        return m;
    }

    /** Kiem mot khoan, them vao items + dong mo ta; tra so tien du kien (Long) hoac cau loi (String). */
    private Object khoan(Khoan kh, Map<String, JsonNode> phi, ArrayNode items, List<String> dong) {
        if (kh == null || blank(kh.loaiPhi()) == null) return "Khoản phí thiếu mã loại phí.";
        JsonNode f = phi.get(kh.loaiPhi().trim().toUpperCase(Locale.ROOT));
        if (f == null || !f.path("active").asBoolean()) return "Loại phí \"" + kh.loaiPhi().trim() + "\" không có hoặc đã tắt — gọi don_gia_loai_phi.";
        String code = f.path("code").asText();
        String ten = blank(kh.ten()) == null ? f.path("name").asText() : kh.ten().trim();
        String dai = quaDai("Tên khoản", ten, TEN_KHOAN);
        if (dai != null) return dai;
        ObjectNode it = items.addObject().put("name", ten).put("feeTypeCode", code);
        boolean coChiSo = CO_CHI_SO.contains(code) && (kh.chiSoCu() != null || kh.chiSoMoi() != null);
        if (coChiSo) {
            BigDecimal cu = kh.chiSoCu(), moi = kh.chiSoMoi();
            if (cu == null || moi == null) return ten + ": cần cả chỉ số cũ và chỉ số mới.";
            if (cu.signum() < 0 || moi.compareTo(cu) < 0) return ten + ": chỉ số mới phải lớn hơn hoặc bằng chỉ số cũ (không âm).";
            if (moi.compareTo(CHI_SO_TOI_DA) > 0 || cu.scale() > 2 || moi.scale() > 2) return ten + ": chỉ số tối đa 99.999.999, 2 chữ số thập phân.";
            long gia = kh.donGia() != null ? kh.donGia() : f.path("unitPrice").asLong();
            if (gia <= 0 || gia > DON_GIA_TOI_DA) return ten + ": đơn giá phải từ 1 đến " + tien(DON_GIA_TOI_DA) + ".";
            it.put("amount", 0).put("chiSoCu", cu).put("chiSoMoi", moi);
            if (kh.donGia() != null) it.put("donGia", kh.donGia());
            long soTien = moi.subtract(cu).multiply(BigDecimal.valueOf(gia)).setScale(0, RoundingMode.HALF_UP).longValue();
            dong.add(ten + ": " + cu.stripTrailingZeros().toPlainString() + " → " + moi.stripTrailingZeros().toPlainString()
                    + " " + f.path("unit").asText() + " × " + tien(gia) + " = " + tien(soTien));
            return soTien;
        }
        if (kh.soTien() == null || kh.soTien() < 0) return ten + ": thiếu số tiền.";
        it.put("amount", kh.soTien());
        dong.add(ten + ": " + tien(kh.soTien()));
        return kh.soTien();
    }

    private static String tenTT(String st) {
        return TEN_TT.getOrDefault(st, st);
    }

    /** 1850000 → "1.850.000đ". */
    static String tien(long v) {
        return String.format(Locale.ROOT, "%,d", v).replace(',', '.') + "đ";
    }

    private static LocalDate ngay(String s) {
        try { return blank(s) == null ? null : LocalDate.parse(s.trim()); } catch (Exception e) { return null; }
    }

    private static String ngayVn(String iso) {
        LocalDate d = ngay(iso);
        return d == null ? "?" : NGAY.format(d);
    }
}
