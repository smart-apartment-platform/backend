package vn.edu.srp.agent.tools;

import static vn.edu.srp.agent.tools.QuanLyTools.chon;
import static vn.edu.srp.agent.tools.QuanLyTools.items;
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

import java.net.URI;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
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
import vn.edu.srp.agent.repository.PendingActionStore;

/**
 * Tool cho CU DAN: huy khach/yeu cau/dat tien ich, danh gia, da doc thong bao, mang buu kien len,
 * xe, so ho, doi thong tin, khan cap, cai dat thong bao. Tool soan_* chi soan the nhu WriteTools;
 * id luon parse UUID va doi chieu voi danh sach CUA CHINH nguoi hoi truoc khi ghep path.
 */
@Component
public class CuDanTools {

    private static final String R = "/api/v1/residence";
    private static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter NGAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    /** Gioi han theo residence: DTO @Size / cot VARCHAR (xe: brand 80, color 40, bien so 20 do service kiem). */
    static final int GHI_CHU_DANH_GIA = 1000, GHI_CHU_KHAN_CAP = 500, LY_DO_DOI = 1000;
    static final int HANG_XE = 80, MAU_XE = 40, BIEN_SO = 20, HO_TEN = 100, DIA_CHI = 500, QUOC_TICH = 100, EMAIL = 150;
    static final Set<String> LOAI_XE = Set.of("CAR", "MOTORBIKE", "BICYCLE");
    static final Set<String> MAU_BIEN = Set.of("WHITE", "YELLOW", "BLUE", "RED");
    static final Set<String> QUAN_HE = Set.of("SPOUSE", "CHILD", "PARENT", "SIBLING", "GRANDPARENT", "GRANDCHILD", "RELATIVE", "TENANT", "OTHER");
    static final Set<String> LOAI_KHAN_CAP = Set.of("FIRE", "MEDICAL", "SECURITY", "GAS_LEAK", "OTHER");

    private final PendingActionStore store;
    private final GatewayClient gw;
    private final ObjectMapper om = new ObjectMapper();

    public CuDanTools(PendingActionStore store, GatewayClient gw) {
        this.store = store;
        this.gw = gw;
    }

    // ---------------------------------------------------------------- doc

    @Tool(name = "ho_gia_dinh_cua_toi", description = "Sổ hộ của người đang hỏi: có phải chủ hộ không, thành viên (memberId, tên, quan hệ, ngày sinh, có tài khoản chưa).")
    public String hoGiaDinhCuaToi(ToolContext ctx) {
        return run(ctx, "ho_gia_dinh_cua_toi", "{}", () -> {
            JsonNode v = gw.get(turn(ctx).user(), R + "/resident/household");
            ObjectNode o = om.createObjectNode().put("apartmentCode", v.path("apartmentCode").asText(null))
                    .put("laChuHo", v.path("laChuHo").asBoolean());
            ArrayNode tv = o.putArray("members");
            for (JsonNode m : v.path("members")) {
                tv.addObject().put("memberId", m.path("memberId").asText()).put("fullName", m.path("fullName").asText())
                        .put("relation", m.path("relation").asText(null)).put("dob", m.path("dob").asText(null))
                        .put("isHead", m.path("isHead").asBoolean()).put("laToi", m.path("laToi").asBoolean())
                        .put("coTaiKhoan", m.path("coTaiKhoan").asBoolean());
            }
            return o;
        });
    }

    @Tool(name = "cai_dat_thong_bao", description = "Cài đặt nhận thông báo của người đang hỏi: có nhận bản sao qua email không.")
    public String caiDatThongBao(ToolContext ctx) {
        return run(ctx, "cai_dat_thong_bao", "{}", () -> gw.get(turn(ctx).user(), R + "/resident/notification-settings"));
    }

    @Tool(name = "lich_su_thanh_toan", description = "Lịch sử giao dịch thanh toán hóa đơn của người đang hỏi (20 giao dịch mới nhất trong khoảng ngày).")
    public String lichSuThanhToan(@ToolParam(description = "Từ ngày YYYY-MM-DD", required = false) String from,
                                  @ToolParam(description = "Đến ngày YYYY-MM-DD", required = false) String to,
                                  ToolContext ctx) {
        // Ngay sai dinh dang thi bo qua thay vi de billing tra 400.
        URI uri = GatewayClient.uri("/api/v1/billing/payments/toi",
                "from", ngayStr(from), "to", ngayStr(to), "size", "20");
        return run(ctx, "lich_su_thanh_toan", uri.toString(), () -> gw.get(turn(ctx).user(), uri));
    }

    // ---------------------------------------------------------------- huy, danh gia, da doc, buu kien

    @Tool(name = "soan_huy_khach", description = "Soạn hủy một lượt khách đã đăng ký còn chờ duyệt/còn hiệu lực (id từ khach_cua_toi). Chỉ tạo thẻ chờ xác nhận.")
    public String soanHuyKhach(@ToolParam(description = "id lượt khách") String visitorId, ToolContext ctx) {
        return run(ctx, "soan_huy_khach", String.valueOf(visitorId), () -> {
            UUID id = uuid(visitorId);
            if (id == null) return thieu("Thiếu id lượt khách hợp lệ — gọi khach_cua_toi để lấy id.");
            JsonNode v = findById(QuanLyTools.mang(gw.get(turn(ctx).user(), R + "/visitors/toi?size=200")), id);
            if (v == null) return thieu("Không tìm thấy lượt khách này trong danh sách của bạn — gọi khach_cua_toi để lấy id đúng.");
            String st = v.path("status").asText();
            if (!st.equals("CHO_DUYET") && !st.equals("HIEU_LUC")) return thieu("Lượt khách này không còn hủy được (trạng thái " + st + ").");
            List<String> dong = new ArrayList<>(List.of("Khách: " + v.path("fullName").asText()));
            Instant tu = parse(v.path("validFrom").asText(null)), den = parse(v.path("validTo").asText(null));
            if (tu != null && den != null) dong.add("Từ " + GIO.format(tu) + " đến " + GIO.format(den));
            return taoThe(store, ctx, "soan_huy_khach", "PATCH", R + "/visitors/" + id + "/huy", null, "Hủy khách thăm", dong, null);
        });
    }

    @Tool(name = "soan_huy_yeu_cau", description = "Soạn hủy một yêu cầu sửa chữa còn ở trạng thái mới tạo (id từ yeu_cau_cua_toi). Chỉ tạo thẻ chờ xác nhận.")
    public String soanHuyYeuCau(@ToolParam(description = "id yêu cầu") String requestId, ToolContext ctx) {
        return run(ctx, "soan_huy_yeu_cau", String.valueOf(requestId), () -> {
            UUID id = uuid(requestId);
            if (id == null) return thieu("Thiếu id yêu cầu hợp lệ — gọi yeu_cau_cua_toi để lấy id.");
            JsonNode r = findById(gw.get(turn(ctx).user(), R + "/resident/requests"), id);
            if (r == null) return thieu("Không tìm thấy yêu cầu này — gọi yeu_cau_cua_toi để lấy id đúng.");
            if (!"NEW".equals(r.path("status").asText())) return thieu("Chỉ hủy được yêu cầu đang ở trạng thái mới tạo (hiện là " + r.path("status").asText() + ").");
            return taoThe(store, ctx, "soan_huy_yeu_cau", "DELETE", R + "/resident/requests/" + id, null, "Hủy yêu cầu sửa chữa",
                    List.of("Yêu cầu: " + r.path("title").asText(), "Loại: " + r.path("category").asText()), null);
        });
    }

    @Tool(name = "soan_danh_gia_yeu_cau", description = "Soạn đánh giá 1–5 sao cho yêu cầu sửa chữa đã hoàn tất (id từ yeu_cau_cua_toi), mỗi yêu cầu một lần. Chỉ tạo thẻ chờ xác nhận.")
    public String soanDanhGiaYeuCau(@ToolParam(description = "id yêu cầu") String requestId,
                                    @ToolParam(description = "Số sao 1–5") Integer rating,
                                    @ToolParam(description = "Nhận xét", required = false) String comment,
                                    ToolContext ctx) {
        return run(ctx, "soan_danh_gia_yeu_cau", requestId + "|" + rating, () -> {
            UUID id = uuid(requestId);
            if (id == null) return thieu("Thiếu id yêu cầu hợp lệ — gọi yeu_cau_cua_toi để lấy id.");
            if (rating == null || rating < 1 || rating > 5) return thieu("Số sao phải từ 1 đến 5. Hãy hỏi lại người dùng.");
            String dai = quaDai("Nhận xét", comment, GHI_CHU_DANH_GIA);
            if (dai != null) return thieu(dai);
            JsonNode r = findById(gw.get(turn(ctx).user(), R + "/resident/requests"), id);
            if (r == null) return thieu("Không tìm thấy yêu cầu này — gọi yeu_cau_cua_toi để lấy id đúng.");
            if (!"DONE".equals(r.path("status").asText())) return thieu("Chỉ đánh giá được yêu cầu đã hoàn tất (hiện là " + r.path("status").asText() + ").");
            if (r.hasNonNull("rating")) return thieu("Yêu cầu này đã được đánh giá " + r.path("rating").asInt() + " sao rồi.");
            ObjectNode body = om.createObjectNode().put("rating", rating);
            if (blank(comment) != null) body.put("comment", comment.trim());
            List<String> dong = new ArrayList<>(List.of("Yêu cầu: " + r.path("title").asText(), "Đánh giá: " + rating + "/5 sao"));
            if (blank(comment) != null) dong.add("Nhận xét: " + comment.trim());
            return taoThe(store, ctx, "soan_danh_gia_yeu_cau", "POST", R + "/resident/requests/" + id + "/rating", body,
                    "Đánh giá yêu cầu", dong, null);
        });
    }

    @Tool(name = "soan_huy_dat_tien_ich", description = "Soạn hủy một lượt đặt tiện ích của người đang hỏi (id lấy từ luotDatCuaToi của tool tien_ich). Chỉ tạo thẻ chờ xác nhận.")
    public String soanHuyDatTienIch(@ToolParam(description = "id lượt đặt") String bookingId, ToolContext ctx) {
        return run(ctx, "soan_huy_dat_tien_ich", String.valueOf(bookingId), () -> {
            UUID id = uuid(bookingId);
            if (id == null) return thieu("Thiếu id lượt đặt hợp lệ — gọi tien_ich để lấy id.");
            JsonNode b = findById(gw.get(turn(ctx).user(), R + "/resident/bookings"), id);
            if (b == null) return thieu("Không tìm thấy lượt đặt này — gọi tien_ich để lấy id đúng.");
            if ("CANCELLED".equals(b.path("status").asText())) return thieu("Lượt đặt này đã hủy rồi.");
            return taoThe(store, ctx, "soan_huy_dat_tien_ich", "DELETE", R + "/resident/bookings/" + id, null, "Hủy đặt tiện ích",
                    List.of("Tiện ích: " + b.path("facility").asText(),
                            "Ngày " + ngayVn(b.path("date").asText()) + ", " + hhmm(b.path("startTime").asText()) + "–" + hhmm(b.path("endTime").asText())), null);
        });
    }

    @Tool(name = "soan_danh_dau_da_doc", description = "Soạn đánh dấu đã đọc một thông báo (id từ thong_bao_cua_toi) hoặc tất cả khi để trống id. Chỉ tạo thẻ chờ xác nhận.")
    public String soanDanhDauDaDoc(@ToolParam(description = "id thông báo; để trống = tất cả", required = false) String notificationId,
                                   ToolContext ctx) {
        return run(ctx, "soan_danh_dau_da_doc", String.valueOf(notificationId), () -> {
            JsonNode ds = gw.get(turn(ctx).user(), R + "/resident/notifications");
            if (blank(notificationId) == null) {
                long chuaDoc = items(ds).stream().filter(n -> !n.path("read").asBoolean()).count();
                if (chuaDoc == 0) return thieu("Không có thông báo nào chưa đọc.");
                return taoThe(store, ctx, "soan_danh_dau_da_doc", "POST", R + "/resident/notifications/read-all", null,
                        "Đánh dấu đã đọc tất cả thông báo", List.of(chuaDoc + " thông báo chưa đọc sẽ được đánh dấu đã đọc"), null);
            }
            UUID id = uuid(notificationId);
            if (id == null) return thieu("id thông báo không hợp lệ — gọi thong_bao_cua_toi để lấy id.");
            JsonNode n = findById(ds, id);
            if (n == null) return thieu("Không tìm thấy thông báo này — gọi thong_bao_cua_toi để lấy id đúng.");
            if (n.path("read").asBoolean()) return thieu("Thông báo này đã đọc rồi.");
            return taoThe(store, ctx, "soan_danh_dau_da_doc", "POST", R + "/resident/notifications/" + id + "/read", null,
                    "Đánh dấu đã đọc thông báo", List.of("Thông báo: " + n.path("title").asText()), null);
        });
    }

    @Tool(name = "soan_yeu_cau_mang_hang", description = "Soạn yêu cầu bảo vệ mang bưu kiện đang chờ lấy lên căn hộ (id từ don_hang_cua_toi). Chỉ tạo thẻ chờ xác nhận.")
    public String soanYeuCauMangHang(@ToolParam(description = "id đơn hàng") String parcelId, ToolContext ctx) {
        return run(ctx, "soan_yeu_cau_mang_hang", String.valueOf(parcelId), () -> {
            UUID id = uuid(parcelId);
            if (id == null) return thieu("Thiếu id đơn hàng hợp lệ — gọi don_hang_cua_toi để lấy id.");
            JsonNode p = findById(QuanLyTools.mang(gw.get(turn(ctx).user(), R + "/parcels?status=WAITING&size=200")), id);
            if (p == null) return thieu("Không tìm thấy đơn hàng đang chờ lấy này — gọi don_hang_cua_toi để lấy id đúng.");
            Instant nhan = parse(p.path("receivedAt").asText(null));
            List<String> dong = new ArrayList<>(List.of("Đơn hàng: " + p.path("quantity").asInt(1) + " kiện"
                    + (nhan == null ? "" : ", nhận lúc " + GIO.format(nhan))));
            if (blank(p.path("note").asText(null)) != null) dong.add("Ghi chú: " + p.path("note").asText());
            return taoThe(store, ctx, "soan_yeu_cau_mang_hang", "POST", R + "/parcels/" + id + "/request-pickup", null,
                    "Yêu cầu mang bưu kiện lên", dong, null);
        });
    }

    // ---------------------------------------------------------------- xe

    @Tool(name = "soan_them_xe", description = "Soạn đăng ký thêm xe của người đang hỏi (chờ ban quản lý duyệt). Chỉ tạo thẻ chờ xác nhận.")
    public String soanThemXe(@ToolParam(description = "CAR, MOTORBIKE hoặc BICYCLE") String vehicleType,
                             @ToolParam(description = "Biển số (xe đạp để trống)", required = false) String licensePlate,
                             @ToolParam(description = "Hãng xe", required = false) String brand,
                             @ToolParam(description = "Màu xe", required = false) String color,
                             @ToolParam(description = "Màu biển: WHITE, YELLOW, BLUE, RED; mặc định WHITE", required = false) String licensePlateColor,
                             ToolContext ctx) {
        return run(ctx, "soan_them_xe", vehicleType + "|" + licensePlate, () -> {
            Xe x = xe(vehicleType, licensePlate, brand, color, licensePlateColor);
            if (x.loi != null) return thieu(x.loi);
            return taoThe(store, ctx, "soan_them_xe", "POST", R + "/resident/vehicles", x.body(om), "Đăng ký xe", x.dong(), null);
        });
    }

    @Tool(name = "soan_sua_xe", description = "Soạn sửa thông tin xe chưa được duyệt (id từ can_ho_cua_toi); trường để trống giữ nguyên. Chỉ tạo thẻ chờ xác nhận.")
    public String soanSuaXe(@ToolParam(description = "id xe") String vehicleId,
                            @ToolParam(description = "CAR, MOTORBIKE hoặc BICYCLE", required = false) String vehicleType,
                            @ToolParam(description = "Biển số", required = false) String licensePlate,
                            @ToolParam(description = "Hãng xe", required = false) String brand,
                            @ToolParam(description = "Màu xe", required = false) String color,
                            @ToolParam(description = "Màu biển: WHITE, YELLOW, BLUE, RED", required = false) String licensePlateColor,
                            ToolContext ctx) {
        return run(ctx, "soan_sua_xe", vehicleId + "|" + vehicleType + "|" + licensePlate, () -> {
            UUID id = uuid(vehicleId);
            if (id == null) return thieu("Thiếu id xe hợp lệ — gọi can_ho_cua_toi để lấy id.");
            JsonNode cu = xeCuaToi(turn(ctx).user(), id);
            if (cu == null) return thieu("Không tìm thấy xe này — gọi can_ho_cua_toi để lấy id đúng.");
            if ("APPROVED".equals(cu.path("status").asText())) return thieu("Xe đã được duyệt, muốn sửa phải liên hệ ban quản lý.");
            // PATCH thay toan bo ban ghi: truong LLM bo trong lay lai gia tri hien tai.
            Xe x = xe(giuNguyen(vehicleType, cu, "vehicleType"), giuNguyen(licensePlate, cu, "licensePlate"),
                    giuNguyen(brand, cu, "brand"), giuNguyen(color, cu, "color"), giuNguyen(licensePlateColor, cu, "licensePlateColor"));
            if (x.loi != null) return thieu(x.loi);
            List<String> dong = new ArrayList<>(List.of("Xe hiện tại: " + moTaXe(cu)));
            dong.addAll(x.dong());
            dong.add("Sau khi sửa xe quay về trạng thái chờ duyệt");
            return taoThe(store, ctx, "soan_sua_xe", "PATCH", R + "/resident/vehicles/" + id, x.body(om), "Sửa thông tin xe", dong, null);
        });
    }

    @Tool(name = "soan_xoa_xe", description = "Soạn xóa xe còn chờ duyệt của người đang hỏi (id từ can_ho_cua_toi). Chỉ tạo thẻ chờ xác nhận.")
    public String soanXoaXe(@ToolParam(description = "id xe") String vehicleId, ToolContext ctx) {
        return run(ctx, "soan_xoa_xe", String.valueOf(vehicleId), () -> {
            UUID id = uuid(vehicleId);
            if (id == null) return thieu("Thiếu id xe hợp lệ — gọi can_ho_cua_toi để lấy id.");
            JsonNode cu = xeCuaToi(turn(ctx).user(), id);
            if (cu == null) return thieu("Không tìm thấy xe này — gọi can_ho_cua_toi để lấy id đúng.");
            if (!"PENDING".equals(cu.path("status").asText())) return thieu("Chỉ xóa được xe còn chờ duyệt; xe đã xử lý phải liên hệ ban quản lý.");
            return taoThe(store, ctx, "soan_xoa_xe", "DELETE", R + "/resident/vehicles/" + id, null, "Xóa xe",
                    List.of("Xe: " + moTaXe(cu)), null);
        });
    }

    // ---------------------------------------------------------------- so ho

    @Tool(name = "soan_them_thanh_vien", description = "Soạn thêm thành viên vào sổ hộ (chỉ chủ hộ). Chỉ tạo thẻ chờ xác nhận.")
    public String soanThemThanhVien(@ToolParam(description = "Họ tên") String fullName,
                                    @ToolParam(description = "SPOUSE, CHILD, PARENT, SIBLING, GRANDPARENT, GRANDCHILD, RELATIVE, TENANT, OTHER") String relation,
                                    @ToolParam(description = "Ngày sinh YYYY-MM-DD") String dob,
                                    @ToolParam(description = "MALE hoặc FEMALE") String gender,
                                    @ToolParam(description = "CCCD 12 số hoặc CMND 9 số", required = false) String idCard,
                                    @ToolParam(description = "SĐT 10 số bắt đầu bằng 0", required = false) String phone,
                                    ToolContext ctx) {
        return run(ctx, "soan_them_thanh_vien", fullName + "|" + relation + "|" + dob, () -> {
            if (blank(fullName) == null) return thieu("Thiếu họ tên thành viên.");
            String dai = quaDai("Họ tên", fullName, HO_TEN);
            if (dai != null) return thieu(dai);
            String qh = hoa(relation), gt = hoa(gender);
            if (!QUAN_HE.contains(qh)) return thieu("Quan hệ phải là một trong " + String.join(", ", QUAN_HE.stream().sorted().toList()) + ".");
            if (!Set.of("MALE", "FEMALE").contains(gt)) return thieu("Thiếu giới tính (MALE hoặc FEMALE).");
            LocalDate ns = ngay(dob);
            if (ns == null || ns.isAfter(LocalDate.now(VN))) return thieu("Thiếu hoặc sai ngày sinh (YYYY-MM-DD, không ở tương lai).");
            if (blank(idCard) != null && !idCard.trim().matches("\\d{9}|\\d{12}")) return thieu("CCCD phải có 12 chữ số (hoặc CMND 9 chữ số).");
            if (blank(phone) != null && !phone.trim().matches("0\\d{9}")) return thieu("Số điện thoại phải gồm 10 chữ số và bắt đầu bằng 0.");
            JsonNode ho = gw.get(turn(ctx).user(), R + "/resident/household");
            if (!ho.path("laChuHo").asBoolean()) return thieu("Chỉ chủ hộ mới thêm được thành viên vào sổ hộ.");
            ObjectNode body = om.createObjectNode().put("fullName", fullName.trim()).put("relation", qh)
                    .put("dob", ns.toString()).put("gender", gt);
            if (blank(idCard) != null) body.put("idCard", idCard.trim());
            if (blank(phone) != null) body.put("phone", phone.trim());
            List<String> dong = new ArrayList<>(List.of("Họ tên: " + fullName.trim(), "Quan hệ: " + qh,
                    "Ngày sinh: " + NGAY.format(ns), "Giới tính: " + (gt.equals("MALE") ? "Nam" : "Nữ")));
            if (blank(idCard) != null) dong.add("CCCD: " + idCard.trim());
            if (blank(phone) != null) dong.add("SĐT: " + phone.trim());
            return taoThe(store, ctx, "soan_them_thanh_vien", "POST", R + "/resident/household/members", body,
                    "Thêm thành viên hộ", dong, null);
        });
    }

    @Tool(name = "soan_xoa_thanh_vien", description = "Soạn xóa một thành viên chưa có tài khoản khỏi sổ hộ (chỉ chủ hộ; nhận memberId hoặc tên). Chỉ tạo thẻ chờ xác nhận.")
    public String soanXoaThanhVien(@ToolParam(description = "memberId hoặc họ tên thành viên") String thanhVien, ToolContext ctx) {
        return run(ctx, "soan_xoa_thanh_vien", String.valueOf(thanhVien), () -> {
            JsonNode ho = gw.get(turn(ctx).user(), R + "/resident/household");
            if (!ho.path("laChuHo").asBoolean()) return thieu("Chỉ chủ hộ mới xóa được thành viên khỏi sổ hộ.");
            // chon() so theo truong "id": chep memberId sang id.
            ArrayNode ds = om.createArrayNode();
            for (JsonNode m : ho.path("members")) ds.add(((ObjectNode) m.deepCopy()).put("id", m.path("memberId").asText()));
            QuanLyTools.Chon c = chon(ds, thanhVien, "fullName", "thành viên", "ho_gia_dinh_cua_toi");
            if (c.loi() != null) return thieu(c.loi());
            JsonNode m = c.node();
            if (m.path("isHead").asBoolean() || m.path("laToi").asBoolean()) return thieu("Không thể xóa chủ hộ khỏi sổ hộ.");
            if (m.path("coTaiKhoan").asBoolean()) return thieu("Thành viên đã có tài khoản, phải liên hệ ban quản lý để xóa.");
            return taoThe(store, ctx, "soan_xoa_thanh_vien", "DELETE", R + "/resident/household/members/" + m.path("memberId").asText(), null,
                    "Xóa thành viên hộ", List.of("Thành viên: " + m.path("fullName").asText()
                                    + (m.hasNonNull("relation") ? " (" + m.path("relation").asText() + ")" : ""),
                            "Hồ sơ chuyển sang đã chuyển đi, dữ liệu khuôn mặt bị xóa"), null);
        });
    }

    // ---------------------------------------------------------------- doi thong tin

    @Tool(name = "soan_doi_thong_tin", description = "Soạn đề nghị đổi thông tin cá nhân gửi ban quản lý duyệt; chỉ điền trường cần đổi. Chỉ tạo thẻ chờ xác nhận.")
    public String soanDoiThongTin(@ToolParam(description = "Họ tên", required = false) String fullName,
                                  @ToolParam(description = "Ngày sinh YYYY-MM-DD", required = false) String dateOfBirth,
                                  @ToolParam(description = "MALE hoặc FEMALE", required = false) String gender,
                                  @ToolParam(description = "SĐT 10 số", required = false) String phone,
                                  @ToolParam(description = "Email", required = false) String email,
                                  @ToolParam(description = "Địa chỉ thường trú", required = false) String address,
                                  @ToolParam(description = "Quê quán", required = false) String hometown,
                                  @ToolParam(description = "Quốc tịch", required = false) String nationality,
                                  @ToolParam(description = "Lý do", required = false) String reason,
                                  ToolContext ctx) {
        return run(ctx, "soan_doi_thong_tin", fullName + "|" + dateOfBirth + "|" + gender + "|" + phone, () -> {
            ObjectNode doi = om.createObjectNode();
            List<String> dong = new ArrayList<>();
            String loi = dauTien(quaDai("Họ tên", fullName, HO_TEN), quaDai("Email", email, EMAIL), quaDai("Địa chỉ", address, DIA_CHI),
                    quaDai("Quê quán", hometown, DIA_CHI), quaDai("Quốc tịch", nationality, QUOC_TICH), quaDai("Lý do", reason, LY_DO_DOI));
            if (loi != null) return thieu(loi);
            if (blank(fullName) != null) { doi.put("fullName", fullName.trim()); dong.add("Họ tên: " + fullName.trim()); }
            if (blank(dateOfBirth) != null) {
                LocalDate ns = ngay(dateOfBirth);
                if (ns == null || ns.isAfter(LocalDate.now(VN))) return thieu("Ngày sinh phải dạng YYYY-MM-DD và không ở tương lai.");
                doi.put("dateOfBirth", ns.toString());
                dong.add("Ngày sinh: " + NGAY.format(ns));
            }
            if (blank(gender) != null) {
                String gt = hoa(gender);
                if (!Set.of("MALE", "FEMALE").contains(gt)) return thieu("Giới tính phải là MALE hoặc FEMALE.");
                doi.put("gender", gt);
                dong.add("Giới tính: " + (gt.equals("MALE") ? "Nam" : "Nữ"));
            }
            if (blank(phone) != null) {
                if (!phone.trim().matches("0\\d{9}")) return thieu("Số điện thoại phải gồm 10 chữ số và bắt đầu bằng 0.");
                doi.put("phone", phone.trim());
                dong.add("SĐT: " + phone.trim());
            }
            if (blank(email) != null) {
                if (!email.trim().matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) return thieu("Email không hợp lệ.");
                doi.put("email", email.trim());
                dong.add("Email: " + email.trim());
            }
            if (blank(address) != null) { doi.put("address", address.trim()); dong.add("Địa chỉ: " + address.trim()); }
            if (blank(hometown) != null) { doi.put("hometown", hometown.trim()); dong.add("Quê quán: " + hometown.trim()); }
            if (blank(nationality) != null) { doi.put("nationality", nationality.trim()); dong.add("Quốc tịch: " + nationality.trim()); }
            if (doi.isEmpty()) return thieu("Chưa có thông tin nào cần đổi. Hãy hỏi người dùng muốn đổi gì.");
            for (JsonNode r : items(gw.get(turn(ctx).user(), R + "/resident/change-requests"))) {
                if ("PENDING".equals(r.path("status").asText())) return thieu("Bạn đang có một đề nghị đổi thông tin chờ duyệt; phải chờ duyệt hoặc hủy đề nghị đó trước.");
            }
            ObjectNode body = om.createObjectNode();
            body.set("changes", doi);
            if (blank(reason) != null) { body.put("reason", reason.trim()); dong.add("Lý do: " + reason.trim()); }
            return taoThe(store, ctx, "soan_doi_thong_tin", "POST", R + "/resident/change-requests", body,
                    "Đề nghị đổi thông tin", dong, null);
        });
    }

    @Tool(name = "soan_huy_doi_thong_tin", description = "Soạn hủy đề nghị đổi thông tin đang chờ duyệt của người đang hỏi. Chỉ tạo thẻ chờ xác nhận.")
    public String soanHuyDoiThongTin(ToolContext ctx) {
        return run(ctx, "soan_huy_doi_thong_tin", "{}", () -> {
            // Moi cu dan chi co toi da MOT de nghi PENDING (service chan) nen khong can id.
            JsonNode cho = null;
            for (JsonNode r : items(gw.get(turn(ctx).user(), R + "/resident/change-requests"))) {
                if ("PENDING".equals(r.path("status").asText())) { cho = r; break; }
            }
            if (cho == null) return thieu("Bạn không có đề nghị đổi thông tin nào đang chờ duyệt.");
            UUID id = uuid(cho.path("id").asText());
            if (id == null) return thieu("Không đọc được mã đề nghị.");
            List<String> dong = new ArrayList<>();
            cho.path("changes").fields().forEachRemaining(e -> dong.add(e.getKey() + ": " + e.getValue().asText()));
            dong.add("Gửi lúc: " + (parse(cho.path("createdAt").asText(null)) == null ? "?" : GIO.format(parse(cho.path("createdAt").asText()))));
            return taoThe(store, ctx, "soan_huy_doi_thong_tin", "DELETE", R + "/resident/change-requests/" + id, null,
                    "Hủy đề nghị đổi thông tin", dong, null);
        });
    }

    // ---------------------------------------------------------------- khan cap

    @Tool(name = "soan_bao_khan_cap", description = "Soạn BÁO ĐỘNG KHẨN CẤP THẬT tới bảo vệ (cháy, y tế, an ninh, rò gas) cho căn hộ người đang hỏi. Chỉ tạo thẻ chờ xác nhận.")
    public String soanBaoKhanCap(@ToolParam(description = "FIRE, MEDICAL, SECURITY, GAS_LEAK hoặc OTHER") String type,
                                 @ToolParam(description = "Ghi chú cho bảo vệ", required = false) String note,
                                 ToolContext ctx) {
        return run(ctx, "soan_bao_khan_cap", type + "|" + note, () -> {
            String loai = hoa(type);
            if (!LOAI_KHAN_CAP.contains(loai)) return thieu("Thiếu loại khẩn cấp: FIRE, MEDICAL, SECURITY, GAS_LEAK hoặc OTHER.");
            String dai = quaDai("Ghi chú", note, GHI_CHU_KHAN_CAP);
            if (dai != null) return thieu(dai);
            JsonNode dang = gw.get(turn(ctx).user(), R + "/resident/emergencies/active");
            String st = dang.path("status").asText("");
            if (st.equals("NEW") || st.equals("ACKNOWLEDGED")) return thieu("Bạn đang có một ca khẩn cấp chưa xử lý xong (trạng thái " + st + ").");
            ObjectNode body = om.createObjectNode().put("type", loai);
            if (blank(note) != null) body.put("note", note.trim());
            List<String> dong = new ArrayList<>(List.of("ĐÂY LÀ BÁO ĐỘNG THẬT: bảo vệ sẽ nhận cảnh báo và tới căn hộ của bạn ngay",
                    "Loại: " + tenKhanCap(loai)));
            if (blank(note) != null) dong.add("Ghi chú: " + note.trim());
            dong.add("Nếu nguy hiểm tính mạng, gọi ngay 114 (cháy) hoặc 115 (cấp cứu)");
            return taoThe(store, ctx, "soan_bao_khan_cap", "POST", R + "/resident/emergencies", body, "Báo khẩn cấp", dong, null);
        });
    }

    @Tool(name = "soan_huy_khan_cap", description = "Soạn hủy ca khẩn cấp người đang hỏi vừa báo, khi bảo vệ chưa tiếp nhận. Chỉ tạo thẻ chờ xác nhận.")
    public String soanHuyKhanCap(ToolContext ctx) {
        return run(ctx, "soan_huy_khan_cap", "{}", () -> {
            JsonNode dang = gw.get(turn(ctx).user(), R + "/resident/emergencies/active");
            UUID id = uuid(dang.path("id").asText(null));
            String st = dang.path("status").asText("");
            if (id == null || (!st.equals("NEW") && !st.equals("ACKNOWLEDGED"))) return thieu("Bạn không có ca khẩn cấp nào đang mở.");
            if (st.equals("ACKNOWLEDGED")) return thieu("Bảo vệ đã tiếp nhận ca khẩn cấp, không hủy được nữa — hãy liên hệ trực tiếp bảo vệ.");
            String luc = parse(dang.path("createdAt").asText(null)) == null ? "?" : GIO.format(parse(dang.path("createdAt").asText()));
            return taoThe(store, ctx, "soan_huy_khan_cap", "POST", R + "/resident/emergencies/" + id + "/cancel", null, "Hủy báo khẩn cấp",
                    List.of("Ca: " + tenKhanCap(dang.path("type").asText()) + ", báo lúc " + luc, "Bảo vệ sẽ nhận thông báo ca đã hủy"), null);
        });
    }

    // ---------------------------------------------------------------- cai dat

    @Tool(name = "soan_cai_dat_thong_bao", description = "Soạn bật/tắt nhận bản sao thông báo qua email của người đang hỏi. Chỉ tạo thẻ chờ xác nhận.")
    public String soanCaiDatThongBao(@ToolParam(description = "true = bật, false = tắt") Boolean emailEnabled, ToolContext ctx) {
        return run(ctx, "soan_cai_dat_thong_bao", String.valueOf(emailEnabled), () -> {
            if (emailEnabled == null) return thieu("Người dùng muốn bật hay tắt nhận thông báo qua email? Hãy hỏi lại.");
            JsonNode hien = gw.get(turn(ctx).user(), R + "/resident/notification-settings");
            if (hien.has("emailEnabled") && hien.path("emailEnabled").asBoolean() == emailEnabled)
                return thieu("Nhận thông báo qua email đang " + (emailEnabled ? "bật" : "tắt") + " sẵn rồi.");
            return taoThe(store, ctx, "soan_cai_dat_thong_bao", "PUT", R + "/resident/notification-settings",
                    om.createObjectNode().put("emailEnabled", emailEnabled), "Cài đặt nhận thông báo",
                    List.of("Nhận bản sao thông báo qua email: " + (emailEnabled ? "BẬT" : "TẮT")), null);
        });
    }

    // ---------------------------------------------------------------- tien ich noi bo

    /** Ket qua kiem tham so xe; loi khac null = tra thieu(). */
    record Xe(String loai, String bienSo, String hang, String mau, String mauBien, String loi) {
        static Xe sai(String loi) { return new Xe(null, null, null, null, null, loi); }

        ObjectNode body(ObjectMapper om) {
            ObjectNode b = om.createObjectNode().put("vehicleType", loai);
            if (bienSo != null) b.put("licensePlate", bienSo);
            if (hang != null) b.put("brand", hang);
            if (mau != null) b.put("color", mau);
            if (mauBien != null) b.put("licensePlateColor", mauBien);
            return b;
        }

        List<String> dong() {
            List<String> d = new ArrayList<>(List.of("Loại: " + loai));
            if (bienSo != null) d.add("Biển số: " + bienSo + (mauBien == null ? "" : " (biển " + mauBien + ")"));
            if (hang != null) d.add("Hãng: " + hang);
            if (mau != null) d.add("Màu: " + mau);
            return d;
        }
    }

    /** Kiem giong ResidentPortalService.normalize*: loai bat buoc, bien so bat buoc tru xe dap. */
    static Xe xe(String vehicleType, String licensePlate, String brand, String color, String licensePlateColor) {
        String loai = hoa(vehicleType);
        if (!LOAI_XE.contains(loai)) return Xe.sai("Thiếu loại xe: CAR (ô tô), MOTORBIKE (xe máy) hoặc BICYCLE (xe đạp).");
        String bien = blank(licensePlate) == null ? null : licensePlate.trim().toUpperCase(Locale.ROOT);
        if (bien == null && !loai.equals("BICYCLE")) return Xe.sai("Thiếu biển số xe. Hãy hỏi lại người dùng.");
        String dai = dauTien(quaDai("Biển số", bien, BIEN_SO), quaDai("Hãng xe", brand, HANG_XE), quaDai("Màu xe", color, MAU_XE));
        if (dai != null) return Xe.sai(dai);
        String mauBien = null;
        if (bien != null && !loai.equals("BICYCLE")) {
            mauBien = blank(licensePlateColor) == null ? "WHITE" : hoa(licensePlateColor);
            if (!MAU_BIEN.contains(mauBien)) return Xe.sai("Màu biển phải là WHITE, YELLOW, BLUE hoặc RED.");
        }
        return new Xe(loai, bien, blank(brand), blank(color), mauBien, null);
    }

    private JsonNode xeCuaToi(RequestUser u, UUID id) {
        return findById(gw.get(u, R + "/resident/apartment").path("vehicles"), id);
    }

    private static String giuNguyen(String moi, JsonNode cu, String truong) {
        return blank(moi) != null ? moi : cu.path(truong).asText(null);
    }

    private static String moTaXe(JsonNode x) {
        String bien = x.path("licensePlate").asText(null);
        return x.path("vehicleType").asText() + (bien == null ? "" : " " + bien)
                + (x.hasNonNull("brand") ? " – " + x.path("brand").asText() : "");
    }

    private static String tenKhanCap(String loai) {
        return switch (loai) {
            case "FIRE" -> "Cháy";
            case "MEDICAL" -> "Y tế";
            case "SECURITY" -> "An ninh";
            case "GAS_LEAK" -> "Rò rỉ gas";
            default -> "Khác";
        };
    }

    private static String hoa(String s) {
        return s == null ? "" : s.trim().toUpperCase(Locale.ROOT);
    }

    private static UUID uuid(String s) {
        try { return s == null ? null : UUID.fromString(s.trim()); } catch (Exception e) { return null; }
    }

    private static LocalDate ngay(String s) {
        try { return s == null ? null : LocalDate.parse(s.trim()); } catch (Exception e) { return null; }
    }

    private static String ngayStr(String s) {
        LocalDate d = ngay(s);
        return d == null ? null : d.toString();
    }

    private static String ngayVn(String iso) {
        LocalDate d = ngay(iso);
        return d == null ? iso : NGAY.format(d);
    }

    private static String hhmm(String t) {
        return t.length() >= 5 ? t.substring(0, 5) : t;
    }
}
