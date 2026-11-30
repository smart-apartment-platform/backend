package vn.edu.srp.agent.tools;

import static vn.edu.srp.agent.tools.QuanLyTools.chon;
import static vn.edu.srp.agent.tools.QuanLyTools.items;
import static vn.edu.srp.agent.tools.QuanLyTools.khongDau;
import static vn.edu.srp.agent.tools.WriteTools.dauTien;
import static vn.edu.srp.agent.tools.WriteTools.quaDai;
import static vn.edu.srp.agent.tools.WriteTools.taoThe;
import static vn.edu.srp.agent.tools.WriteTools.thieu;
import static vn.edu.srp.agent.tools.ResidentTools.blank;
import static vn.edu.srp.agent.tools.ToolSupport.run;
import static vn.edu.srp.agent.tools.ToolSupport.turn;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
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
import vn.edu.srp.agent.tools.QuanLyTools.Chon;
import vn.edu.srp.agent.client.GatewayClient;
import vn.edu.srp.agent.dto.RequestUser;
import vn.edu.srp.agent.repository.PendingActionStore;

/**
 * Tool cho quan tri vien: tai khoan, quyen chi tiet, tro ly AI, cau hinh tuan tra, cong/cua/camera.
 * Tool doc cat gon JSON (KHONG bao gio tra URL RTSP); tool soan_* chi tao the, bam Xac nhan moi goi API.
 * Gioi han do dai/enum lay tu DTO cua identity-service va access-service.
 */
@Component
public class QuanTriTools {

    private static final String USERS = "/api/v1/identity/users";
    private static final String PERMISSIONS = "/api/v1/identity/permissions";
    private static final String PATROL = "/api/v1/access/security/patrol/admin";
    private static final String GATES = "/api/v1/access/security/gates";
    private static final String DOORS = "/api/v1/access/security/doors";
    private static final String CAMERAS = "/api/v1/access/security/cameras";

    static final Set<String> VAI_TRO = Set.of("ADMIN", "MANAGER", "SECURITY", "RESIDENT");     // UserService.VALID_ROLES
    static final Set<String> TRANG_THAI_CUA = Set.of("CHO_DUYET", "HOAT_DONG", "VO_HIEU");      // DoorService.TRANG_THAI
    static final Set<String> TRANG_THAI_CAMERA = Set.of("ONLINE", "OFFLINE", "MAINTENANCE");
    static final Set<String> DO_PHAN_GIAI = Set.of("720P", "1080P", "2K", "4K");
    /** /identity/users khong co tim kiem: doc het cac trang 200, toi da 25 trang (5000 tai khoan). */
    static final int TRANG_TAI_KHOAN_TOI_DA = 25;
    static final int HAN_MUC_TOI_DA = 1_000_000_000;                                            // UserService.hanMucHopLe
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    private static final String HIEU_LUC_PHIEN = "Có hiệu lực từ lần cấp phiên đăng nhập kế tiếp của người đó.";

    private final PendingActionStore store;
    private final GatewayClient gw;
    private final ObjectMapper om = new ObjectMapper();

    public QuanTriTools(PendingActionStore store, GatewayClient gw) {
        this.store = store;
        this.gw = gw;
    }

    // ---------------------------------------------------------------- tai khoan (doc)

    @Tool(name = "chi_tiet_tai_khoan", description = "Chi tiết một tài khoản (tên đăng nhập, họ tên hoặc id): vai trò, khóa/tạm khóa đăng nhập, quyền bổ sung, trợ lý AI và hạn mức.")
    public String chiTietTaiKhoan(@ToolParam(description = "Tên đăng nhập, họ tên hoặc id") String taiKhoan, ToolContext ctx) {
        return run(ctx, "chi_tiet_tai_khoan", String.valueOf(taiKhoan), () -> {
            Chon tk = taiKhoan(turn(ctx).user(), taiKhoan);
            return tk.loi() != null ? thieu(tk.loi()) : tk.node();
        });
    }

    @Tool(name = "danh_muc_quyen", description = "Danh mục quyền chi tiết cấp thêm được cho nhân viên: mã, tên, mô tả, vai trò được nhận.")
    public String danhMucQuyen(ToolContext ctx) {
        return run(ctx, "danh_muc_quyen", "{}", () -> gw.get(turn(ctx).user(), PERMISSIONS));
    }

    // ---------------------------------------------------------------- tai khoan (ghi)

    @Tool(name = "soan_sua_tai_khoan", description = "Soạn sửa tài khoản: họ tên, email, vai trò, khóa/mở khóa (mở khóa cũng gỡ tạm khóa đăng nhập). Không đổi mật khẩu. Chỉ tạo thẻ chờ xác nhận.")
    public String soanSuaTaiKhoan(@ToolParam(description = "Tên đăng nhập, họ tên hoặc id") String taiKhoan,
                                  @ToolParam(description = "Họ tên mới, tối đa 100 ký tự", required = false) String hoTen,
                                  @ToolParam(description = "Email mới", required = false) String email,
                                  @ToolParam(description = "Bộ vai trò mới, vd \"MANAGER\" hoặc \"MANAGER,SECURITY\" (ADMIN, MANAGER, SECURITY, RESIDENT)", required = false) String vaiTro,
                                  @ToolParam(description = "true = mở khóa, false = khóa", required = false) Boolean dangHoatDong,
                                  ToolContext ctx) {
        return run(ctx, "soan_sua_tai_khoan", taiKhoan + "|" + vaiTro + "|" + dangHoatDong, () -> {
            RequestUser u = turn(ctx).user();
            Chon tk = taiKhoan(u, taiKhoan);
            if (tk.loi() != null) return thieu(tk.loi());
            JsonNode n = tk.node();
            UUID id = id(n);
            if (id == null) return thieu("Không đọc được id tài khoản.");
            String dai = dauTien(quaDai("Họ tên", hoTen, 100), quaDai("Email", email, 150));
            if (dai != null) return thieu(dai);
            ObjectNode body = om.createObjectNode();
            List<String> dong = new ArrayList<>(List.of("Tài khoản: " + nhanTk(n)));
            if (blank(hoTen) != null) {
                body.put("fullName", hoTen.trim());
                dong.add("Họ tên: " + hoac(n.path("fullName").asText(null)) + " → " + hoTen.trim());
            }
            if (blank(email) != null) {
                if (!EMAIL.matcher(email.trim()).matches()) return thieu("Email không hợp lệ. Hãy hỏi lại người dùng.");
                body.put("email", email.trim());
                dong.add("Email: " + hoac(n.path("email").asText(null)) + " → " + email.trim());
            }
            if (blank(vaiTro) != null) {
                List<String> vt = tachMa(vaiTro);
                if (vt.isEmpty() || !VAI_TRO.containsAll(vt)) return thieu("Vai trò phải thuộc ADMIN, MANAGER, SECURITY, RESIDENT.");
                body.set("roles", om.valueToTree(vt));
                dong.add("Vai trò: " + String.join(", ", chuoi(n.path("roles"))) + " → " + String.join(", ", vt));
                dong.add("Quyền bổ sung không hợp lệ với vai trò mới sẽ hết hiệu lực. " + HIEU_LUC_PHIEN);
            }
            if (dangHoatDong != null) {
                if (!dangHoatDong && id.equals(u.userId())) return thieu("Không thể tự khóa tài khoản của chính mình.");
                body.put("enabled", dangHoatDong);
                dong.add(dangHoatDong
                        ? (n.hasNonNull("lockedUntil") ? "Mở khóa và gỡ tạm khóa đăng nhập" : "Mở khóa tài khoản")
                        : "Khóa tài khoản: người này không đăng nhập được nữa");
            }
            if (body.isEmpty()) return thieu("Chưa có thay đổi nào. Hỏi người dùng muốn sửa gì.");
            return taoThe(store, ctx, "soan_sua_tai_khoan", "PATCH", USERS + "/" + id, body, "Sửa tài khoản", dong, null);
        });
    }

    @Tool(name = "soan_khoa_tro_ly_ai", description = "Soạn khóa hoặc mở quyền dùng trợ lý AI của một tài khoản. Chỉ tạo thẻ chờ xác nhận.")
    public String soanKhoaTroLyAi(@ToolParam(description = "Tên đăng nhập, họ tên hoặc id") String taiKhoan,
                                  @ToolParam(description = "true = khóa, false = mở") Boolean khoa,
                                  ToolContext ctx) {
        return run(ctx, "soan_khoa_tro_ly_ai", taiKhoan + "|" + khoa, () -> {
            if (khoa == null) return thieu("Thiếu quyết định khóa hay mở trợ lý AI.");
            Chon tk = taiKhoan(turn(ctx).user(), taiKhoan);
            if (tk.loi() != null) return thieu(tk.loi());
            UUID id = id(tk.node());
            if (id == null) return thieu("Không đọc được id tài khoản.");
            boolean dangBat = tk.node().path("aiAgentEnabled").asBoolean(true);
            if (dangBat != khoa) return thieu("Trợ lý AI của " + nhanTk(tk.node()) + " đang " + (dangBat ? "bật" : "khóa") + " sẵn, không cần đổi.");
            return taoThe(store, ctx, "soan_khoa_tro_ly_ai", "POST", USERS + "/" + id + (khoa ? "/ai/lock" : "/ai/unlock"), null,
                    khoa ? "Khóa trợ lý AI" : "Mở trợ lý AI",
                    List.of("Tài khoản: " + nhanTk(tk.node()), "Trợ lý AI: " + (khoa ? "đang bật → khóa" : "đang khóa → bật")), null);
        });
    }

    @Tool(name = "soan_han_muc_ai", description = "Soạn hạn mức trợ lý AI mỗi ngày của một tài khoản (số tin nhắn, số token). Để trống = giữ nguyên, 0 = theo vai trò. Chỉ tạo thẻ chờ xác nhận.")
    public String soanHanMucAi(@ToolParam(description = "Tên đăng nhập, họ tên hoặc id") String taiKhoan,
                               @ToolParam(description = "Số tin nhắn/ngày; 0 = theo vai trò", required = false) Integer soTinNhan,
                               @ToolParam(description = "Số token/ngày; 0 = theo vai trò", required = false) Integer soToken,
                               ToolContext ctx) {
        return run(ctx, "soan_han_muc_ai", taiKhoan + "|" + soTinNhan + "|" + soToken, () -> {
            if (soTinNhan == null && soToken == null) return thieu("Thiếu hạn mức cần đặt (số tin nhắn hoặc số token mỗi ngày).");
            if (!hanMucHopLe(soTinNhan) || !hanMucHopLe(soToken)) return thieu("Hạn mức phải từ 1 đến 1.000.000.000, hoặc 0 để theo vai trò.");
            Chon tk = taiKhoan(turn(ctx).user(), taiKhoan);
            if (tk.loi() != null) return thieu(tk.loi());
            JsonNode n = tk.node();
            UUID id = id(n);
            if (id == null) return thieu("Không đọc được id tài khoản.");
            Integer cuTin = soNguyen(n.path("aiDailyMessageLimit")), cuToken = soNguyen(n.path("aiDailyTokenLimit"));
            Integer moiTin = soTinNhan == null ? cuTin : soTinNhan == 0 ? null : soTinNhan;
            Integer moiToken = soToken == null ? cuToken : soToken == 0 ? null : soToken;
            ObjectNode body = om.createObjectNode();
            if (moiTin == null) body.putNull("aiDailyMessageLimit"); else body.put("aiDailyMessageLimit", moiTin);
            if (moiToken == null) body.putNull("aiDailyTokenLimit"); else body.put("aiDailyTokenLimit", moiToken);
            return taoThe(store, ctx, "soan_han_muc_ai", "PUT", USERS + "/" + id + "/ai/quota", body, "Đặt hạn mức trợ lý AI",
                    List.of("Tài khoản: " + nhanTk(n), "Tin nhắn/ngày: " + hanMuc(cuTin) + " → " + hanMuc(moiTin),
                            "Token/ngày: " + hanMuc(cuToken) + " → " + hanMuc(moiToken)), null);
        });
    }

    @Tool(name = "soan_dat_quyen", description = "Soạn thêm/bỏ quyền chi tiết cho một nhân viên (mã từ danh_muc_quyen). Chỉ tạo thẻ chờ xác nhận.")
    public String soanDatQuyen(@ToolParam(description = "Tên đăng nhập, họ tên hoặc id") String taiKhoan,
                               @ToolParam(description = "Mã quyền cần thêm, cách nhau dấu phẩy", required = false) String them,
                               @ToolParam(description = "Mã quyền cần bỏ, cách nhau dấu phẩy", required = false) String bo,
                               ToolContext ctx) {
        return run(ctx, "soan_dat_quyen", taiKhoan + "|" + them + "|" + bo, () -> {
            List<String> t = tachMa(them), b = tachMa(bo);
            if (t.isEmpty() && b.isEmpty()) return thieu("Thiếu mã quyền cần thêm hoặc bỏ.");
            RequestUser u = turn(ctx).user();
            Map<String, JsonNode> danhMuc = new LinkedHashMap<>();
            for (JsonNode q : items(gw.get(u, PERMISSIONS))) danhMuc.put(q.path("code").asText(), q);
            for (String m : t) if (!danhMuc.containsKey(m)) return thieu("Mã quyền không hợp lệ: " + m + " — gọi danh_muc_quyen.");
            for (String m : b) if (!danhMuc.containsKey(m)) return thieu("Mã quyền không hợp lệ: " + m + " — gọi danh_muc_quyen.");
            Chon tk = taiKhoan(u, taiKhoan);
            if (tk.loi() != null) return thieu(tk.loi());
            JsonNode n = tk.node();
            UUID id = id(n);
            if (id == null) return thieu("Không đọc được id tài khoản.");
            List<String> vaiTro = chuoi(n.path("roles"));
            for (String m : t) {
                List<String> cho = chuoi(danhMuc.get(m).path("grantableTo"));
                if (cho.stream().noneMatch(vaiTro::contains)) {
                    return thieu("Quyền " + m + " chỉ cấp được cho vai trò " + String.join(", ", cho)
                            + "; tài khoản này là " + String.join(", ", vaiTro) + ".");
                }
            }
            List<String> cu = chuoi(n.path("permissions"));
            Set<String> moi = new LinkedHashSet<>(cu);
            moi.addAll(t);
            b.forEach(moi::remove);
            if (moi.equals(new LinkedHashSet<>(cu))) return thieu("Không có thay đổi: tài khoản đang có " + (cu.isEmpty() ? "không quyền bổ sung nào" : String.join(", ", cu)) + ".");
            ObjectNode body = om.createObjectNode();
            body.set("permissions", om.valueToTree(List.copyOf(moi)));
            List<String> dong = new ArrayList<>(List.of("Tài khoản: " + nhanTk(n)));
            List<String> them2 = t.stream().filter(m -> !cu.contains(m)).toList();
            List<String> bo2 = b.stream().filter(cu::contains).toList();
            if (!them2.isEmpty()) dong.add("Thêm: " + String.join(", ", them2.stream().map(m -> nhanQuyen(danhMuc, m)).toList()));
            if (!bo2.isEmpty()) dong.add("Bỏ: " + String.join(", ", bo2.stream().map(m -> nhanQuyen(danhMuc, m)).toList()));
            dong.add("Sau khi lưu: " + (moi.isEmpty() ? "không còn quyền bổ sung" : String.join(", ", moi)));
            dong.add(HIEU_LUC_PHIEN);
            return taoThe(store, ctx, "soan_dat_quyen", "PUT", USERS + "/" + id + "/permissions", body, "Đặt quyền chi tiết", dong, null);
        });
    }

    // ---------------------------------------------------------------- tuan tra: khu vuc

    @Tool(name = "diem_kiem_tra", description = "Các điểm kiểm tra của một khu vực tuần tra (tên hoặc id khu): id, tên, thứ tự, hướng dẫn, đang dùng.")
    public String diemKiemTra(@ToolParam(description = "Tên hoặc id khu vực") String khuVuc, ToolContext ctx) {
        return run(ctx, "diem_kiem_tra", String.valueOf(khuVuc), () -> {
            RequestUser u = turn(ctx).user();
            Chon k = chon(gw.get(u, PATROL + "/zones"), khuVuc, "ten", "khu vực", "cau_hinh_tuan_tra");
            if (k.loi() != null) return thieu(k.loi());
            UUID kid = id(k.node());
            if (kid == null) return thieu("Không đọc được id khu vực.");
            ObjectNode o = om.createObjectNode().put("khuVuc", k.node().path("ten").asText());
            o.set("diem", gw.get(u, PATROL + "/zones/" + kid + "/checkpoints"));
            return o;
        });
    }

    @Tool(name = "soan_tao_khu_vuc", description = "Soạn tạo khu vực tuần tra mới (tên, mô tả). Chỉ tạo thẻ chờ xác nhận.")
    public String soanTaoKhuVuc(@ToolParam(description = "Tên khu, tối đa 100 ký tự") String ten,
                                @ToolParam(description = "Mô tả, tối đa 500 ký tự", required = false) String moTa,
                                ToolContext ctx) {
        return run(ctx, "soan_tao_khu_vuc", String.valueOf(ten), () -> {
            if (blank(ten) == null) return thieu("Thiếu tên khu vực.");
            String dai = dauTien(quaDai("Tên khu", ten, 100), quaDai("Mô tả", moTa, 500));
            if (dai != null) return thieu(dai);
            ObjectNode body = om.createObjectNode().put("ten", ten.trim());
            List<String> dong = new ArrayList<>(List.of("Tên khu: " + ten.trim()));
            if (blank(moTa) != null) {
                body.put("moTa", moTa.trim());
                dong.add("Mô tả: " + moTa.trim());
            }
            return taoThe(store, ctx, "soan_tao_khu_vuc", "POST", PATROL + "/zones", body, "Tạo khu vực tuần tra", dong, null);
        });
    }

    @Tool(name = "soan_sua_khu_vuc", description = "Soạn sửa khu vực tuần tra (tên hoặc id): đổi tên, mô tả, bật/tắt. Chỉ tạo thẻ chờ xác nhận.")
    public String soanSuaKhuVuc(@ToolParam(description = "Tên hoặc id khu vực") String khuVuc,
                                @ToolParam(description = "Tên mới", required = false) String tenMoi,
                                @ToolParam(description = "Mô tả mới", required = false) String moTa,
                                @ToolParam(description = "true = bật, false = tắt", required = false) Boolean dangDung,
                                ToolContext ctx) {
        return run(ctx, "soan_sua_khu_vuc", khuVuc + "|" + tenMoi + "|" + dangDung, () -> {
            if (blank(tenMoi) == null && blank(moTa) == null && dangDung == null) return thieu("Chưa có thay đổi nào. Hỏi người dùng muốn sửa gì.");
            String dai = dauTien(quaDai("Tên khu", tenMoi, 100), quaDai("Mô tả", moTa, 500));
            if (dai != null) return thieu(dai);
            Chon k = chon(gw.get(turn(ctx).user(), PATROL + "/zones"), khuVuc, "ten", "khu vực", "cau_hinh_tuan_tra");
            if (k.loi() != null) return thieu(k.loi());
            JsonNode n = k.node();
            UUID kid = id(n);
            if (kid == null) return thieu("Không đọc được id khu vực.");
            // PUT ghi de ca ten lan moTa: truong khong doi phai gui lai gia tri cu.
            String tenCu = n.path("ten").asText();
            ObjectNode body = om.createObjectNode().put("ten", blank(tenMoi) == null ? tenCu : tenMoi.trim());
            String moTaGui = blank(moTa) != null ? moTa.trim() : n.path("moTa").asText(null);
            if (moTaGui != null) body.put("moTa", moTaGui);
            if (dangDung != null) body.put("dangDung", dangDung);
            List<String> dong = new ArrayList<>(List.of("Khu vực: " + tenCu));
            if (blank(tenMoi) != null) dong.add("Tên mới: " + tenMoi.trim());
            if (blank(moTa) != null) dong.add("Mô tả: " + moTa.trim());
            if (dangDung != null) dong.add(dangDung ? "Bật lại khu" : "Tắt khu: không phân công ca hay thêm điểm mới vào khu này được");
            return taoThe(store, ctx, "soan_sua_khu_vuc", "PUT", PATROL + "/zones/" + kid, body, "Sửa khu vực tuần tra", dong, null);
        });
    }

    @Tool(name = "soan_xoa_khu_vuc", description = "Soạn xóa (tắt) một khu vực tuần tra: không phân công mới được, dữ liệu cũ giữ nguyên, bật lại được. Chỉ tạo thẻ chờ xác nhận.")
    public String soanXoaKhuVuc(@ToolParam(description = "Tên hoặc id khu vực") String khuVuc, ToolContext ctx) {
        return run(ctx, "soan_xoa_khu_vuc", String.valueOf(khuVuc), () -> {
            Chon k = chon(gw.get(turn(ctx).user(), PATROL + "/zones"), khuVuc, "ten", "khu vực", "cau_hinh_tuan_tra");
            if (k.loi() != null) return thieu(k.loi());
            UUID kid = id(k.node());
            if (kid == null) return thieu("Không đọc được id khu vực.");
            String ten = k.node().path("ten").asText();
            if (!k.node().path("dangDung").asBoolean(true)) return thieu("Khu " + ten + " đã tắt sẵn.");
            return taoThe(store, ctx, "soan_xoa_khu_vuc", "DELETE", PATROL + "/zones/" + kid, null, "Tắt khu vực tuần tra",
                    List.of("Khu vực: " + ten + " (" + k.node().path("soDiem").asLong() + " điểm kiểm tra đang dùng)",
                            "Hệ thống TẮT khu, không xóa hẳn: không phân công ca hay thêm điểm mới vào khu này được.",
                            "Lịch trực, kết quả tuần tra và báo cáo cũ giữ nguyên; bật lại bằng cách sửa khu vực."), null);
        });
    }

    // ---------------------------------------------------------------- tuan tra: diem kiem tra

    @Tool(name = "soan_tao_diem_kiem_tra", description = "Soạn thêm điểm kiểm tra vào một khu vực tuần tra (tên, thứ tự, hướng dẫn). Chỉ tạo thẻ chờ xác nhận.")
    public String soanTaoDiemKiemTra(@ToolParam(description = "Tên hoặc id khu vực") String khuVuc,
                                     @ToolParam(description = "Tên điểm, tối đa 150 ký tự") String ten,
                                     @ToolParam(description = "Thứ tự (≥ 0); để trống = cuối danh sách", required = false) Integer thuTu,
                                     @ToolParam(description = "Hướng dẫn cho bảo vệ, tối đa 500 ký tự", required = false) String huongDan,
                                     ToolContext ctx) {
        return run(ctx, "soan_tao_diem_kiem_tra", khuVuc + "|" + ten + "|" + thuTu, () -> {
            if (blank(ten) == null) return thieu("Thiếu tên điểm kiểm tra.");
            String dai = dauTien(quaDai("Tên điểm", ten, 150), quaDai("Hướng dẫn", huongDan, 500));
            if (dai != null) return thieu(dai);
            if (thuTu != null && thuTu < 0) return thieu("Thứ tự phải ≥ 0.");
            RequestUser u = turn(ctx).user();
            Chon k = chon(gw.get(u, PATROL + "/zones"), khuVuc, "ten", "khu vực", "cau_hinh_tuan_tra");
            if (k.loi() != null) return thieu(k.loi());
            UUID kid = id(k.node());
            if (kid == null) return thieu("Không đọc được id khu vực.");
            String tenKhu = k.node().path("ten").asText();
            if (!k.node().path("dangDung").asBoolean(true)) return thieu("Khu " + tenKhu + " đã tắt, bật lại khu trước khi thêm điểm.");
            List<JsonNode> diem = items(gw.get(u, PATROL + "/zones/" + kid + "/checkpoints"));
            if (diem.stream().anyMatch(d -> khongDau(d.path("ten").asText()).equals(khongDau(ten)))) {
                return thieu("Khu " + tenKhu + " đã có điểm tên \"" + ten.trim() + "\".");
            }
            int tt = thuTu != null ? thuTu : diem.stream().mapToInt(d -> d.path("thuTu").asInt()).max().orElse(0) + 1;
            ObjectNode body = om.createObjectNode().put("ten", ten.trim()).put("thuTu", tt);
            if (blank(huongDan) != null) body.put("huongDan", huongDan.trim());
            List<String> dong = new ArrayList<>(List.of("Khu vực: " + tenKhu, "Điểm: " + ten.trim(), "Thứ tự: " + tt));
            if (blank(huongDan) != null) dong.add("Hướng dẫn: " + huongDan.trim());
            return taoThe(store, ctx, "soan_tao_diem_kiem_tra", "POST", PATROL + "/zones/" + kid + "/checkpoints", body,
                    "Thêm điểm kiểm tra", dong, null);
        });
    }

    @Tool(name = "soan_sua_diem_kiem_tra", description = "Soạn sửa một điểm kiểm tra (khu + tên hoặc id điểm): tên, thứ tự, hướng dẫn, bật/tắt. Chỉ tạo thẻ chờ xác nhận.")
    public String soanSuaDiemKiemTra(@ToolParam(description = "Tên hoặc id khu vực") String khuVuc,
                                     @ToolParam(description = "Tên hoặc id điểm") String diem,
                                     @ToolParam(description = "Tên mới", required = false) String tenMoi,
                                     @ToolParam(description = "Thứ tự mới (≥ 0)", required = false) Integer thuTu,
                                     @ToolParam(description = "Hướng dẫn mới", required = false) String huongDan,
                                     @ToolParam(description = "true = bật, false = tắt", required = false) Boolean dangDung,
                                     ToolContext ctx) {
        return run(ctx, "soan_sua_diem_kiem_tra", khuVuc + "|" + diem + "|" + tenMoi + "|" + thuTu + "|" + dangDung, () -> {
            if (blank(tenMoi) == null && thuTu == null && blank(huongDan) == null && dangDung == null) {
                return thieu("Chưa có thay đổi nào. Hỏi người dùng muốn sửa gì.");
            }
            String dai = dauTien(quaDai("Tên điểm", tenMoi, 150), quaDai("Hướng dẫn", huongDan, 500));
            if (dai != null) return thieu(dai);
            if (thuTu != null && thuTu < 0) return thieu("Thứ tự phải ≥ 0.");
            RequestUser u = turn(ctx).user();
            Chon k = chon(gw.get(u, PATROL + "/zones"), khuVuc, "ten", "khu vực", "cau_hinh_tuan_tra");
            if (k.loi() != null) return thieu(k.loi());
            UUID kid = id(k.node());
            if (kid == null) return thieu("Không đọc được id khu vực.");
            Chon d = chon(gw.get(u, PATROL + "/zones/" + kid + "/checkpoints"), diem, "ten", "điểm kiểm tra", "diem_kiem_tra");
            if (d.loi() != null) return thieu(d.loi());
            UUID did = id(d.node());
            if (did == null) return thieu("Không đọc được id điểm kiểm tra.");
            String tenKhu = k.node().path("ten").asText();
            if (Boolean.TRUE.equals(dangDung) && !d.node().path("dangDung").asBoolean(true) && !k.node().path("dangDung").asBoolean(true)) {
                return thieu("Khu " + tenKhu + " đã tắt, bật lại khu trước khi bật điểm.");
            }
            // PUT ghi de toan bo: truong khong doi gui lai gia tri cu.
            JsonNode n = d.node();
            String tenCu = n.path("ten").asText();
            ObjectNode body = om.createObjectNode().put("ten", blank(tenMoi) == null ? tenCu : tenMoi.trim())
                    .put("thuTu", thuTu != null ? thuTu : n.path("thuTu").asInt());
            String hd = blank(huongDan) != null ? huongDan.trim() : n.path("huongDan").asText(null);
            if (hd != null) body.put("huongDan", hd);
            if (dangDung != null) body.put("dangDung", dangDung);
            List<String> dong = new ArrayList<>(List.of("Điểm: " + tenCu + " (khu " + tenKhu + ")"));
            if (blank(tenMoi) != null) dong.add("Tên mới: " + tenMoi.trim());
            if (thuTu != null) dong.add("Thứ tự: " + n.path("thuTu").asInt() + " → " + thuTu);
            if (blank(huongDan) != null) dong.add("Hướng dẫn: " + huongDan.trim());
            if (dangDung != null) dong.add(dangDung ? "Bật lại điểm" : "Tắt điểm: không còn trong danh sách kiểm của bảo vệ");
            return taoThe(store, ctx, "soan_sua_diem_kiem_tra", "PUT", PATROL + "/checkpoints/" + did, body, "Sửa điểm kiểm tra", dong, null);
        });
    }

    @Tool(name = "soan_xoa_diem_kiem_tra", description = "Soạn xóa (tắt) một điểm kiểm tra: bảo vệ không phải kiểm nữa, kết quả cũ giữ nguyên. Chỉ tạo thẻ chờ xác nhận.")
    public String soanXoaDiemKiemTra(@ToolParam(description = "Tên hoặc id khu vực") String khuVuc,
                                     @ToolParam(description = "Tên hoặc id điểm") String diem,
                                     ToolContext ctx) {
        return run(ctx, "soan_xoa_diem_kiem_tra", khuVuc + "|" + diem, () -> {
            RequestUser u = turn(ctx).user();
            Chon k = chon(gw.get(u, PATROL + "/zones"), khuVuc, "ten", "khu vực", "cau_hinh_tuan_tra");
            if (k.loi() != null) return thieu(k.loi());
            UUID kid = id(k.node());
            if (kid == null) return thieu("Không đọc được id khu vực.");
            Chon d = chon(gw.get(u, PATROL + "/zones/" + kid + "/checkpoints"), diem, "ten", "điểm kiểm tra", "diem_kiem_tra");
            if (d.loi() != null) return thieu(d.loi());
            UUID did = id(d.node());
            if (did == null) return thieu("Không đọc được id điểm kiểm tra.");
            String ten = d.node().path("ten").asText();
            if (!d.node().path("dangDung").asBoolean(true)) return thieu("Điểm " + ten + " đã tắt sẵn.");
            return taoThe(store, ctx, "soan_xoa_diem_kiem_tra", "DELETE", PATROL + "/checkpoints/" + did, null, "Tắt điểm kiểm tra",
                    List.of("Điểm: " + ten + " (khu " + k.node().path("ten").asText() + ")",
                            "Hệ thống TẮT điểm, không xóa hẳn: điểm không còn trong danh sách kiểm của bảo vệ.",
                            "Kết quả tuần tra đã ghi giữ nguyên; bật lại bằng cách sửa điểm."), null);
        });
    }

    // ---------------------------------------------------------------- tuan tra: ca truc

    @Tool(name = "soan_sua_ca_truc", description = "Soạn sửa ca trực (tên hoặc id): đổi tên, giờ, bật/tắt. Ca đã có lịch trực thì không đổi giờ được. Chỉ tạo thẻ chờ xác nhận.")
    public String soanSuaCaTruc(@ToolParam(description = "Tên hoặc id ca") String ca,
                                @ToolParam(description = "Tên mới, tối đa 50 ký tự", required = false) String tenMoi,
                                @ToolParam(description = "Giờ bắt đầu mới HH:mm", required = false) String gioBatDau,
                                @ToolParam(description = "Giờ kết thúc mới HH:mm", required = false) String gioKetThuc,
                                @ToolParam(description = "true = bật, false = tắt", required = false) Boolean dangDung,
                                ToolContext ctx) {
        return run(ctx, "soan_sua_ca_truc", ca + "|" + tenMoi + "|" + gioBatDau + "|" + gioKetThuc + "|" + dangDung, () -> {
            if (blank(tenMoi) == null && blank(gioBatDau) == null && blank(gioKetThuc) == null && dangDung == null) {
                return thieu("Chưa có thay đổi nào. Hỏi người dùng muốn sửa gì.");
            }
            String dai = quaDai("Tên ca", tenMoi, 50);
            if (dai != null) return thieu(dai);
            LocalTime bdMoi = gio(gioBatDau), ktMoi = gio(gioKetThuc);
            if ((blank(gioBatDau) != null && bdMoi == null) || (blank(gioKetThuc) != null && ktMoi == null)) return thieu("Giờ phải dạng HH:mm.");
            Chon c = chon(gw.get(turn(ctx).user(), PATROL + "/shifts"), ca, "ten", "ca trực", "cau_hinh_tuan_tra");
            if (c.loi() != null) return thieu(c.loi());
            UUID cid = id(c.node());
            if (cid == null) return thieu("Không đọc được id ca trực.");
            JsonNode n = c.node();
            LocalTime bdCu = gio(n.path("gioBatDau").asText()), ktCu = gio(n.path("gioKetThuc").asText());
            if (bdCu == null || ktCu == null) return thieu("Không đọc được giờ hiện tại của ca.");
            LocalTime bd = bdMoi != null ? bdMoi : bdCu, kt = ktMoi != null ? ktMoi : ktCu;
            if (bd.equals(kt)) return thieu("Giờ bắt đầu và kết thúc phải khác nhau.");
            String tenCu = n.path("ten").asText();
            ObjectNode body = om.createObjectNode().put("ten", blank(tenMoi) == null ? tenCu : tenMoi.trim())
                    .put("gioBatDau", bd.toString()).put("gioKetThuc", kt.toString());
            if (dangDung != null) body.put("dangDung", dangDung);
            List<String> dong = new ArrayList<>(List.of("Ca: " + tenCu));
            if (blank(tenMoi) != null) dong.add("Tên mới: " + tenMoi.trim());
            if (!bd.equals(bdCu) || !kt.equals(ktCu)) {
                dong.add("Giờ: " + bdCu + "–" + ktCu + " → " + bd + "–" + kt + (kt.isBefore(bd) ? " (qua đêm)" : ""));
                dong.add("Lưu ý: ca đã có lịch trực thì hệ thống từ chối đổi giờ — khi đó hãy tạo ca mới.");
            }
            if (dangDung != null) dong.add(dangDung ? "Bật lại ca" : "Tắt ca: không phân công mới vào ca này được");
            return taoThe(store, ctx, "soan_sua_ca_truc", "PUT", PATROL + "/shifts/" + cid, body, "Sửa ca trực", dong, null);
        });
    }

    @Tool(name = "soan_xoa_ca_truc", description = "Soạn xóa (tắt) một ca trực: không phân công mới vào ca được, lịch và báo cáo cũ giữ nguyên. Chỉ tạo thẻ chờ xác nhận.")
    public String soanXoaCaTruc(@ToolParam(description = "Tên hoặc id ca") String ca, ToolContext ctx) {
        return run(ctx, "soan_xoa_ca_truc", String.valueOf(ca), () -> {
            Chon c = chon(gw.get(turn(ctx).user(), PATROL + "/shifts"), ca, "ten", "ca trực", "cau_hinh_tuan_tra");
            if (c.loi() != null) return thieu(c.loi());
            UUID cid = id(c.node());
            if (cid == null) return thieu("Không đọc được id ca trực.");
            String ten = c.node().path("ten").asText();
            if (!c.node().path("dangDung").asBoolean(true)) return thieu("Ca " + ten + " đã tắt sẵn.");
            return taoThe(store, ctx, "soan_xoa_ca_truc", "DELETE", PATROL + "/shifts/" + cid, null, "Tắt ca trực",
                    List.of("Ca: " + ten, "Hệ thống TẮT ca, không xóa hẳn: không phân công mới vào ca này được.",
                            "Lịch đã phân công và báo cáo cũ giữ nguyên; bật lại bằng cách sửa ca."), null);
        });
    }

    // ---------------------------------------------------------------- cong, cua, camera

    @Tool(name = "danh_sach_cong_cua", description = "Cổng ra vào (mã, cửa gắn, camera quét mặt) và bộ cửa tự động (trạng thái duyệt, trực tuyến, khóa/mở).")
    public String danhSachCongCua(ToolContext ctx) {
        return run(ctx, "danh_sach_cong_cua", "{}", () -> {
            RequestUser u = turn(ctx).user();
            ObjectNode o = om.createObjectNode();
            ArrayNode cong = o.putArray("cong");
            for (JsonNode g : items(gw.get(u, GATES))) {
                ObjectNode x = giu(g, "id", "ten", "ma");
                if (g.hasNonNull("door")) x.set("cua", giu(g.get("door"), "id", "ten", "trangThai", "trucTuyen"));
                // Camera cong: bo rtspUrl (du da che mat khau van lo tai khoan/IP).
                if (g.hasNonNull("camera")) x.set("camera", giu(g.get("camera"), "id", "ten", "loai", "direction", "trucTuyen"));
                cong.add(x);
            }
            ArrayNode cua = o.putArray("cua");
            for (JsonNode d : items(gw.get(u, DOORS))) {
                cua.add(giu(d, "id", "deviceId", "ten", "trangThai", "trucTuyen", "dangKhoa", "cuaDangMo", "cameras"));
            }
            return o;
        });
    }

    @Tool(name = "danh_sach_camera", description = "Camera an ninh: id, tên, vị trí, trạng thái, IP, độ phân giải, hãng, đã cấu hình xem trực tiếp chưa.")
    public String danhSachCamera(ToolContext ctx) {
        return run(ctx, "danh_sach_camera", "{}", () -> {
            ArrayNode out = om.createArrayNode();
            for (JsonNode c : items(gw.get(turn(ctx).user(), CAMERAS))) {
                out.add(giu(c, "id", "name", "location", "status", "ipAddress", "resolution", "brand")
                        .put("coXemTrucTiep", c.hasNonNull("rtspUrl")));
            }
            return out;
        });
    }

    @Tool(name = "soan_tao_cong", description = "Soạn tạo cổng ra vào: tên, cửa gắn (tùy chọn), camera kiosk (tùy chọn). Camera IP cần mật khẩu RTSP nên thêm trên giao diện. Chỉ tạo thẻ chờ xác nhận.")
    public String soanTaoCong(@ToolParam(description = "Tên cổng, tối đa 120 ký tự") String ten,
                              @ToolParam(description = "Tên, mã thiết bị hoặc id cửa để gắn", required = false) String cua,
                              @ToolParam(description = "Tên camera kiosk quét mặt", required = false) String tenCamera,
                              @ToolParam(description = "Chiều camera: IN hoặc OUT", required = false) String chieuCamera,
                              ToolContext ctx) {
        return run(ctx, "soan_tao_cong", ten + "|" + cua + "|" + tenCamera + "|" + chieuCamera, () -> {
            if (blank(ten) == null) return thieu("Thiếu tên cổng.");
            String dai = dauTien(quaDai("Tên cổng", ten, 120), quaDai("Tên camera", tenCamera, 120));
            if (dai != null) return thieu(dai);
            String chieu = chieu(chieuCamera);
            if (blank(tenCamera) != null && chieu == null) return thieu("Camera cần chiều IN (vào) hoặc OUT (ra).");
            RequestUser u = turn(ctx).user();
            List<JsonNode> cong = items(gw.get(u, GATES));
            if (cong.stream().anyMatch(g -> g.path("ten").asText().equalsIgnoreCase(ten.trim()))) return thieu("Đã có cổng tên \"" + ten.trim() + "\".");
            ObjectNode body = om.createObjectNode().put("ten", ten.trim());
            List<String> dong = new ArrayList<>(List.of("Tên cổng: " + ten.trim()));
            if (blank(cua) != null) {
                Chon d = chonCua(u, cua, cong, null);
                if (d.loi() != null) return thieu(d.loi());
                body.put("doorId", d.node().path("id").asText());
                dong.add("Cửa: " + d.node().path("nhan").asText() + " — gắn vào cổng sẽ duyệt cửa (HOẠT ĐỘNG) và đổi tên cửa theo tên cổng");
            }
            if (blank(tenCamera) != null) {
                body.putObject("camera").put("ten", tenCamera.trim()).put("loai", "KIOSK").put("direction", chieu);
                dong.add("Camera kiosk: " + tenCamera.trim() + " (" + ("IN".equals(chieu) ? "vào" : "ra") + ")");
            }
            return taoThe(store, ctx, "soan_tao_cong", "POST", GATES, body, "Tạo cổng ra vào", dong, null);
        });
    }

    @Tool(name = "soan_sua_cong", description = "Soạn sửa cổng (tên hoặc id): đổi tên, gắn cửa khác hoặc gỡ cửa. Camera của cổng giữ nguyên. Chỉ tạo thẻ chờ xác nhận.")
    public String soanSuaCong(@ToolParam(description = "Tên, mã hoặc id cổng") String cong,
                              @ToolParam(description = "Tên mới", required = false) String tenMoi,
                              @ToolParam(description = "Tên, mã thiết bị hoặc id cửa mới để gắn", required = false) String cua,
                              @ToolParam(description = "true = gỡ cửa khỏi cổng", required = false) Boolean goCua,
                              ToolContext ctx) {
        return run(ctx, "soan_sua_cong", cong + "|" + tenMoi + "|" + cua + "|" + goCua, () -> {
            boolean go = Boolean.TRUE.equals(goCua);
            if (blank(tenMoi) == null && blank(cua) == null && !go) return thieu("Chưa có thay đổi nào. Hỏi người dùng muốn sửa gì.");
            if (go && blank(cua) != null) return thieu("Chọn gắn cửa mới hoặc gỡ cửa, không làm cả hai.");
            String dai = quaDai("Tên cổng", tenMoi, 120);
            if (dai != null) return thieu(dai);
            RequestUser u = turn(ctx).user();
            JsonNode dsCong = gw.get(u, GATES);
            Chon c = chonCong(dsCong, cong);
            if (c.loi() != null) return thieu(c.loi());
            JsonNode g = c.node();
            UUID gid = id(g);
            if (gid == null) return thieu("Không đọc được id cổng.");
            String tenCu = g.path("ten").asText();
            // PUT ghi de: camera null = XOA camera cua cong, nen luon gui lai camera hien tai (rtspUrl da che *** = giu mat khau cu).
            ObjectNode body = om.createObjectNode().put("ten", blank(tenMoi) == null ? tenCu : tenMoi.trim());
            List<String> dong = new ArrayList<>(List.of("Cổng: " + tenCu));
            if (blank(tenMoi) != null) dong.add("Tên mới: " + tenMoi.trim());
            JsonNode cuaCu = g.path("door");
            if (go) {
                if (!cuaCu.hasNonNull("id")) return thieu("Cổng " + tenCu + " chưa gắn cửa nào.");
                body.putNull("doorId");
                dong.add("Gỡ cửa " + hoac(cuaCu.path("ten").asText(null)) + " khỏi cổng (cửa giữ nguyên trạng thái)");
            } else if (blank(cua) != null) {
                Chon d = chonCua(u, cua, items(dsCong), gid);
                if (d.loi() != null) return thieu(d.loi());
                body.put("doorId", d.node().path("id").asText());
                dong.add("Cửa: " + hoac(cuaCu.path("ten").asText(null)) + " → " + d.node().path("nhan").asText()
                        + " (cửa mới được duyệt HOẠT ĐỘNG và mang tên cổng)");
            } else if (cuaCu.hasNonNull("id")) {
                body.put("doorId", cuaCu.path("id").asText());
            }
            JsonNode cam = g.path("camera");
            if (cam.hasNonNull("id")) {
                ObjectNode cb = body.putObject("camera").put("id", cam.path("id").asText()).put("ten", cam.path("ten").asText())
                        .put("loai", cam.path("loai").asText()).put("direction", cam.path("direction").asText());
                if (cam.hasNonNull("rtspUrl")) cb.put("rtspUrl", cam.path("rtspUrl").asText());
                dong.add("Camera " + cam.path("ten").asText() + " giữ nguyên");
            }
            return taoThe(store, ctx, "soan_sua_cong", "PUT", GATES + "/" + gid, body, "Sửa cổng ra vào", dong, null);
        });
    }

    @Tool(name = "soan_sua_cua", description = "Soạn sửa bộ cửa tự động (tên, mã thiết bị hoặc id): đặt tên, đổi trạng thái CHO_DUYET/HOAT_DONG/VO_HIEU. Chỉ tạo thẻ chờ xác nhận.")
    public String soanSuaCua(@ToolParam(description = "Tên, mã thiết bị hoặc id cửa") String cua,
                             @ToolParam(description = "Tên mới, tối đa 120 ký tự", required = false) String ten,
                             @ToolParam(description = "CHO_DUYET, HOAT_DONG hoặc VO_HIEU", required = false) String trangThai,
                             ToolContext ctx) {
        return run(ctx, "soan_sua_cua", cua + "|" + ten + "|" + trangThai, () -> {
            if (blank(ten) == null && blank(trangThai) == null) return thieu("Chưa có thay đổi nào. Hỏi người dùng muốn sửa gì.");
            String dai = quaDai("Tên cửa", ten, 120);
            if (dai != null) return thieu(dai);
            String ttMoi = blank(trangThai) == null ? null : trangThai.trim().toUpperCase(Locale.ROOT);
            if (ttMoi != null && !TRANG_THAI_CUA.contains(ttMoi)) return thieu("Trạng thái cửa phải là CHO_DUYET, HOAT_DONG hoặc VO_HIEU.");
            Chon d = chon(dsCua(turn(ctx).user()), cua, "nhan", "cửa", "danh_sach_cong_cua");
            if (d.loi() != null) return thieu(d.loi());
            JsonNode n = d.node();
            UUID did = id(n);
            if (did == null) return thieu("Không đọc được id cửa.");
            // PATCH van ghi de ten (null = xoa ten) nen giu ten cu khi khong doi.
            String tenGui = blank(ten) != null ? ten.trim() : n.path("ten").asText(null);
            String ttCu = n.path("trangThai").asText();
            String tt = ttMoi != null ? ttMoi : ttCu;
            if ("HOAT_DONG".equals(tt) && tenGui == null) return thieu("Cần đặt tên cửa trước khi duyệt HOAT_DONG.");
            ObjectNode body = om.createObjectNode().put("trangThai", tt);
            if (tenGui != null) body.put("ten", tenGui);
            List<String> dong = new ArrayList<>(List.of("Cửa: " + n.path("nhan").asText()));
            if (blank(ten) != null) dong.add("Tên mới: " + ten.trim());
            if (!tt.equals(ttCu)) dong.add("Trạng thái: " + ttCu + " → " + tt);
            if ("VO_HIEU".equals(tt) && !tt.equals(ttCu)) dong.add("Cửa vô hiệu sẽ không tự mở và không mở từ xa được.");
            return taoThe(store, ctx, "soan_sua_cua", "PATCH", DOORS + "/" + did, body, "Sửa cửa tự động", dong, null);
        });
    }

    @Tool(name = "soan_tao_camera", description = "Soạn thêm camera an ninh (tên, vị trí, IP, độ phân giải, hãng, trạng thái). Không nhận URL RTSP — cấu hình xem trực tiếp trên giao diện. Chỉ tạo thẻ chờ xác nhận.")
    public String soanTaoCamera(@ToolParam(description = "Tên camera, tối đa 160 ký tự") String ten,
                                @ToolParam(description = "Vị trí, tối đa 180 ký tự") String viTri,
                                @ToolParam(description = "Địa chỉ IP") String ip,
                                @ToolParam(description = "720P, 1080P, 2K hoặc 4K") String doPhanGiai,
                                @ToolParam(description = "Hãng camera") String hang,
                                @ToolParam(description = "ONLINE, OFFLINE hoặc MAINTENANCE; mặc định ONLINE", required = false) String trangThai,
                                ToolContext ctx) {
        return run(ctx, "soan_tao_camera", ten + "|" + viTri + "|" + ip, () -> {
            if (blank(ten) == null || blank(viTri) == null || blank(ip) == null || blank(doPhanGiai) == null || blank(hang) == null) {
                return thieu("Thiếu tên, vị trí, IP, độ phân giải hoặc hãng camera.");
            }
            String loi = kiemCamera(ten, viTri, ip, doPhanGiai, hang, trangThai);
            if (loi != null) return thieu(loi);
            String tt = blank(trangThai) == null ? "ONLINE" : trangThai.trim().toUpperCase(Locale.ROOT);
            String pg = doPhanGiai.trim().toUpperCase(Locale.ROOT);
            ObjectNode body = om.createObjectNode().put("name", ten.trim()).put("location", viTri.trim()).put("status", tt)
                    .put("ipAddress", ip.trim()).put("resolution", pg).put("brand", hang.trim());
            return taoThe(store, ctx, "soan_tao_camera", "POST", CAMERAS, body, "Thêm camera an ninh",
                    List.of("Camera: " + ten.trim(), "Vị trí: " + viTri.trim(), "IP: " + ip.trim(),
                            "Độ phân giải: " + pg + ", hãng " + hang.trim(), "Trạng thái: " + tt,
                            "Chưa có URL xem trực tiếp — thêm trên giao diện nếu cần."), null);
        });
    }

    @Tool(name = "soan_sua_camera", description = "Soạn sửa camera an ninh (tên hoặc id): tên, vị trí, IP, độ phân giải, hãng, trạng thái. URL xem trực tiếp giữ nguyên. Chỉ tạo thẻ chờ xác nhận.")
    public String soanSuaCamera(@ToolParam(description = "Tên hoặc id camera") String camera,
                                @ToolParam(description = "Tên mới", required = false) String ten,
                                @ToolParam(description = "Vị trí mới", required = false) String viTri,
                                @ToolParam(description = "IP mới", required = false) String ip,
                                @ToolParam(description = "720P, 1080P, 2K hoặc 4K", required = false) String doPhanGiai,
                                @ToolParam(description = "Hãng mới", required = false) String hang,
                                @ToolParam(description = "ONLINE, OFFLINE hoặc MAINTENANCE", required = false) String trangThai,
                                ToolContext ctx) {
        return run(ctx, "soan_sua_camera", camera + "|" + ten + "|" + trangThai, () -> {
            if (blank(ten) == null && blank(viTri) == null && blank(ip) == null && blank(doPhanGiai) == null
                    && blank(hang) == null && blank(trangThai) == null) {
                return thieu("Chưa có thay đổi nào. Hỏi người dùng muốn sửa gì.");
            }
            String loi = kiemCamera(ten, viTri, ip, doPhanGiai, hang, trangThai);
            if (loi != null) return thieu(loi);
            Chon c = chon(gw.get(turn(ctx).user(), CAMERAS), camera, "name", "camera", "danh_sach_camera");
            if (c.loi() != null) return thieu(c.loi());
            JsonNode n = c.node();
            UUID cid = id(n);
            if (cid == null) return thieu("Không đọc được id camera.");
            // PATCH van doi du truong; rtspUrl null = XOA URL, nen gui lai URL da che (*** = giu mat khau cu).
            ObjectNode body = om.createObjectNode();
            List<String> dong = new ArrayList<>(List.of("Camera: " + n.path("name").asText()));
            doi(body, dong, n, "name", "Tên", ten, false);
            doi(body, dong, n, "location", "Vị trí", viTri, false);
            doi(body, dong, n, "status", "Trạng thái", trangThai, true);
            doi(body, dong, n, "ipAddress", "IP", ip, false);
            doi(body, dong, n, "resolution", "Độ phân giải", doPhanGiai, true);
            doi(body, dong, n, "brand", "Hãng", hang, false);
            if (n.hasNonNull("rtspUrl")) body.put("rtspUrl", n.path("rtspUrl").asText());
            return taoThe(store, ctx, "soan_sua_camera", "PATCH", CAMERAS + "/" + cid, body, "Sửa camera an ninh", dong, null);
        });
    }

    // ---------------------------------------------------------------- tien ich noi bo

    /** Tai khoan theo id (GET thang), ten dang nhap khop chinh xac, roi ho ten (qua chon). */
    private Chon taiKhoan(RequestUser u, String q) {
        if (blank(q) == null) return new Chon(null, "Thiếu tên đăng nhập hoặc id tài khoản.");
        UUID id = uuid(q);
        if (id != null) return new Chon(gw.get(u, USERS + "/" + id), null);
        ArrayNode ds = om.createArrayNode();
        for (int p = 0; p < TRANG_TAI_KHOAN_TOI_DA; p++) {
            JsonNode trang = gw.get(u, USERS + "?size=200&page=" + p);
            items(trang).forEach(ds::add);
            if (trang == null || p + 1 >= trang.path("pages").asInt(1)) break;
        }
        for (JsonNode x : items(ds)) if (x.path("username").asText().equalsIgnoreCase(q.trim())) return new Chon(x, null);
        return chon(ds, q, "fullName", "tài khoản", "thong_ke_tai_khoan");
    }

    /** Cong theo id, ma cong, roi ten. */
    private static Chon chonCong(JsonNode ds, String q) {
        if (blank(q) != null) {
            for (JsonNode g : items(ds)) if (g.path("ma").asText().equalsIgnoreCase(q.trim())) return new Chon(g, null);
        }
        return chon(ds, q, "ten", "cổng", "danh_sach_cong_cua");
    }

    /** Danh sach cua kem truong "nhan" = ten, hoac ma thiet bi khi cua chua dat ten (CHO_DUYET). */
    private ArrayNode dsCua(RequestUser u) {
        ArrayNode out = om.createArrayNode();
        for (JsonNode d : items(gw.get(u, DOORS))) {
            ObjectNode x = d.deepCopy();
            x.put("nhan", blank(d.path("ten").asText(null)) != null ? d.path("ten").asText() : d.path("deviceId").asText());
            out.add(x);
        }
        return out;
    }

    /** Chon cua de gan vao cong {@code gateId} (null = cong moi): khong vo hieu, khong dang gan cong khac. */
    private Chon chonCua(RequestUser u, String q, List<JsonNode> cong, UUID gateId) {
        ArrayNode ds = dsCua(u);
        for (JsonNode d : ds) if (d.path("deviceId").asText().equalsIgnoreCase(q.trim())) return kiemCua(d, cong, gateId);
        Chon d = chon(ds, q, "nhan", "cửa", "danh_sach_cong_cua");
        return d.loi() != null ? d : kiemCua(d.node(), cong, gateId);
    }

    private static Chon kiemCua(JsonNode d, List<JsonNode> cong, UUID gateId) {
        if (uuid(d.path("id").asText()) == null) return new Chon(null, "Không đọc được id cửa.");
        if ("VO_HIEU".equals(d.path("trangThai").asText())) return new Chon(null, "Cửa " + d.path("nhan").asText() + " đã bị vô hiệu, không gắn được.");
        for (JsonNode g : cong) {
            if (d.path("id").asText().equalsIgnoreCase(g.path("door").path("id").asText())
                    && (gateId == null || !gateId.toString().equalsIgnoreCase(g.path("id").asText()))) {
                return new Chon(null, "Cửa " + d.path("nhan").asText() + " đang gắn với cổng " + g.path("ten").asText() + ".");
            }
        }
        return new Chon(d, null);
    }

    /** Kiem do dai/enum camera theo AccessDto.CameraRequest; tham so trong bo qua. */
    private static String kiemCamera(String ten, String viTri, String ip, String doPhanGiai, String hang, String trangThai) {
        String dai = dauTien(quaDai("Tên camera", ten, 160), quaDai("Vị trí", viTri, 180),
                quaDai("IP", ip, 120), quaDai("Hãng", hang, 80));
        if (dai != null) return dai;
        if (blank(doPhanGiai) != null && !DO_PHAN_GIAI.contains(doPhanGiai.trim().toUpperCase(Locale.ROOT))) return "Độ phân giải phải là 720P, 1080P, 2K hoặc 4K.";
        if (blank(trangThai) != null && !TRANG_THAI_CAMERA.contains(trangThai.trim().toUpperCase(Locale.ROOT))) return "Trạng thái camera phải là ONLINE, OFFLINE hoặc MAINTENANCE.";
        return null;
    }

    /** Ghi truong vao body: gia tri moi neu co (ghi them dong cu → moi), khong thi gia tri cu. */
    private static void doi(ObjectNode body, List<String> dong, JsonNode cu, String truong, String nhan, String moi, boolean hoa) {
        String c = cu.path(truong).asText();
        if (blank(moi) == null) { body.put(truong, c); return; }
        String m = hoa ? moi.trim().toUpperCase(Locale.ROOT) : moi.trim();
        body.put(truong, m);
        dong.add(nhan + ": " + c + " → " + m);
    }

    private ObjectNode giu(JsonNode n, String... truong) {
        ObjectNode o = om.createObjectNode();
        for (String t : truong) if (n.has(t)) o.set(t, n.get(t));
        return o;
    }

    /** "a, b;c" → [A, B, C] khong trung. */
    static List<String> tachMa(String s) {
        if (blank(s) == null) return List.of();
        return Arrays.stream(s.split("[,;\\s]+")).map(x -> x.trim().toUpperCase(Locale.ROOT)).filter(x -> !x.isEmpty()).distinct().toList();
    }

    private static List<String> chuoi(JsonNode arr) {
        List<String> out = new ArrayList<>();
        if (arr != null && arr.isArray()) arr.forEach(x -> out.add(x.asText()));
        return out;
    }

    private static String nhanTk(JsonNode n) {
        String ten = n.path("fullName").asText(null);
        return n.path("username").asText() + (blank(ten) == null ? "" : " (" + ten + ")");
    }

    private static String nhanQuyen(Map<String, JsonNode> danhMuc, String ma) {
        String nhan = danhMuc.get(ma).path("label").asText(null);
        return blank(nhan) == null ? ma : nhan + " (" + ma + ")";
    }

    private static String hoac(String s) {
        return blank(s) == null ? "(trống)" : s;
    }

    private static boolean hanMucHopLe(Integer v) {
        return v == null || (v >= 0 && v <= HAN_MUC_TOI_DA);
    }

    private static Integer soNguyen(JsonNode n) {
        return n == null || !n.isNumber() ? null : n.asInt();
    }

    private static String hanMuc(Integer v) {
        return v == null ? "theo vai trò" : String.format(Locale.ROOT, "%,d", v).replace(',', '.');
    }

    private static String chieu(String s) {
        String c = blank(s) == null ? null : s.trim().toUpperCase(Locale.ROOT);
        return "IN".equals(c) || "OUT".equals(c) ? c : null;
    }

    private static UUID id(JsonNode n) {
        return n == null ? null : uuid(n.path("id").asText());
    }

    private static UUID uuid(String s) {
        try { return s == null ? null : UUID.fromString(s.trim()); } catch (Exception e) { return null; }
    }

    private static LocalTime gio(String s) {
        if (blank(s) == null) return null;
        String t = s.trim();
        try { return LocalTime.parse(t.length() == 4 ? "0" + t : t); } catch (Exception e) { return null; }
    }
}
