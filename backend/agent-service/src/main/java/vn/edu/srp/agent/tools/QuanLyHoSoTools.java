package vn.edu.srp.agent.tools;

import static vn.edu.srp.agent.tools.QuanLyTools.chon;
import static vn.edu.srp.agent.tools.QuanLyTools.items;
import static vn.edu.srp.agent.tools.QuanLyTools.khongDau;
import static vn.edu.srp.agent.tools.WriteTools.dauTien;
import static vn.edu.srp.agent.tools.WriteTools.findById;
import static vn.edu.srp.agent.tools.WriteTools.GIO;
import static vn.edu.srp.agent.tools.WriteTools.quaDai;
import static vn.edu.srp.agent.tools.WriteTools.taoThe;
import static vn.edu.srp.agent.tools.WriteTools.thieu;
import static vn.edu.srp.agent.tools.ResidentTools.blank;
import static vn.edu.srp.agent.tools.ToolSupport.run;
import static vn.edu.srp.agent.tools.ToolSupport.turn;

import java.math.BigDecimal;
import java.net.URI;
import java.text.NumberFormat;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Function;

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
import vn.edu.srp.agent.entity.PendingAction;
import vn.edu.srp.agent.repository.PendingActionStore;

/**
 * Ho so cu tru & van hanh cho ban quan ly: cu dan, can ho, ho gia dinh, hop dong thue, phuong tien,
 * trang thai yeu cau dich vu, lich bao tri, tien ich, lich su khan cap. Tool doc tra JSON da cat gon
 * (kem id cho tool ghi); tool ghi chi soan the, nguoi dung bam Xac nhan moi goi API.
 * Khong co xoa cung cu dan/can ho/ho (DELETE) — chuyen di/ngung hoat dong qua PATCH.
 */
@Component
public class QuanLyHoSoTools {

    static final String R = "/api/v1/residence";
    static final String CU_DAN = R + "/residents", CAN_HO = R + "/apartments", HO = R + "/households",
            HOP_DONG = R + "/leases", XE = R + "/resident/admin/vehicles", YEU_CAU = R + "/resident/admin/requests",
            LICH = R + "/resident/admin/schedules", TIEN_ICH = R + "/resident/admin/facilities", KHAN_CAP = R + "/emergencies";

    /** Gioi han theo residence-service (DTO @Size / cot VARCHAR). */
    static final int HO_TEN = 100, EMAIL = 150, TOA = 10, GHI_CHU_CAN_HO = 500, NGUOI_THUE = 120, SDT = 20,
            GHI_CHU_HOP_DONG = 2000, GHI_CHU_CHAM_DUT = 1000, HANG_XE = 80, MAU_XE = 40, BIEN_SO = 20, LY_DO_XE = 500,
            GHI_CHU_YEU_CAU = 1000, TEN_TIEN_ICH = 120, MO_TA_TIEN_ICH = 500, VI_TRI_TIEN_ICH = 120;
    /** Danh sach phan trang toi da 200/trang; doc toi da 5 trang (1000 ban ghi) de tra theo tu khoa. */
    private static final int TRANG_TOI_DA = 5;
    private static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter NGAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final PendingActionStore store;
    private final GatewayClient gw;
    private final ObjectMapper om = new ObjectMapper();

    public QuanLyHoSoTools(PendingActionStore store, GatewayClient gw) {
        this.store = store;
        this.gw = gw;
    }

    // ---------------------------------------------------------------- tool doc

    @Tool(name = "tim_cu_dan", description = "Tìm cư dân theo tên, SĐT hoặc mã căn (trống = mới nhất): id, căn, SĐT, trạng thái, có tài khoản. Tối đa 20 dòng.")
    public String timCuDan(@ToolParam(description = "Tên, SĐT hoặc mã căn", required = false) String tuKhoa, ToolContext ctx) {
        return run(ctx, "tim_cu_dan", String.valueOf(tuKhoa), () -> {
            List<JsonNode> all = items(tatCa(turn(ctx).user(), CU_DAN));
            String k = khongDau(tuKhoa);
            List<JsonNode> kq = blank(tuKhoa) == null ? all : all.stream().filter(r ->
                    khongDau(r.path("fullName").asText()).contains(k) || r.path("apartmentCode").asText().equalsIgnoreCase(tuKhoa.trim())
                            || (laSo(tuKhoa) && so(r.path("phone").asText()).contains(so(tuKhoa)))).toList();
            return gon(kq, 20, r -> om.createObjectNode().put("id", txt(r, "id")).put("hoTen", txt(r, "fullName"))
                    .put("maCan", txt(r, "apartmentCode")).put("sdt", txt(r, "phone")).put("email", txt(r, "email"))
                    .put("gioiTinh", txt(r, "gender")).put("trangThai", txt(r, "status")).put("ngayVao", txt(r, "joinDate"))
                    .put("xacThucCccd", txt(r, "verificationStatus")).put("coTaiKhoan", txt(r, "userId") != null));
        });
    }

    @Tool(name = "tim_can_ho", description = "Tìm căn hộ theo mã căn, tòa hoặc tên người ở (trống = tất cả): id, tầng, diện tích, trạng thái, phí quản lý, người ở. Tối đa 30 dòng.")
    public String timCanHo(@ToolParam(description = "Mã căn, tòa hoặc tên người ở", required = false) String tuKhoa, ToolContext ctx) {
        return run(ctx, "tim_can_ho", String.valueOf(tuKhoa), () -> {
            List<JsonNode> all = items(tatCa(turn(ctx).user(), CAN_HO));
            String k = khongDau(tuKhoa);
            List<JsonNode> kq = blank(tuKhoa) == null ? all : all.stream().filter(a ->
                    khongDau(a.path("code").asText()).contains(k) || khongDau(a.path("block").asText()).equals(k)
                            || nguoiO(a).stream().anyMatch(t -> khongDau(t).contains(k))).toList();
            return gon(kq, 30, a -> {
                ObjectNode o = om.createObjectNode().put("id", txt(a, "id")).put("maCan", txt(a, "code")).put("toa", txt(a, "block"))
                        .put("tang", a.path("floor").asInt()).put("dienTich", a.path("areaSqm").asText())
                        .put("phongNgu", a.path("bedrooms").asInt()).put("phongTam", a.path("bathrooms").asInt())
                        .put("trangThai", txt(a, "status")).put("phiQuanLy", a.path("monthlyFee").asLong()).put("ghiChu", txt(a, "note"));
                o.set("nguoiO", a.path("residentNames"));
                return o;
            });
        });
    }

    @Tool(name = "tim_ho_gia_dinh", description = "Tìm hộ gia đình theo mã căn hoặc tên thành viên (trống = mới nhất): id, chủ hộ, ngày vào, trạng thái, thành viên. Tối đa 20 dòng.")
    public String timHoGiaDinh(@ToolParam(description = "Mã căn hoặc tên thành viên", required = false) String tuKhoa, ToolContext ctx) {
        return run(ctx, "tim_ho_gia_dinh", String.valueOf(tuKhoa), () -> {
            List<JsonNode> all = items(tatCa(turn(ctx).user(), HO));
            String k = khongDau(tuKhoa);
            List<JsonNode> kq = blank(tuKhoa) == null ? all : all.stream().filter(h ->
                    h.path("apartment").asText().equalsIgnoreCase(tuKhoa.trim())
                            || items(h.path("members")).stream().anyMatch(m -> khongDau(m.path("name").asText()).contains(k))).toList();
            return gon(kq, 20, h -> {
                ObjectNode o = om.createObjectNode().put("id", txt(h, "id")).put("maCan", txt(h, "apartment"))
                        .put("chuHo", txt(h, "headName")).put("ngayVao", txt(h, "moveInDate")).put("trangThai", txt(h, "status"));
                ArrayNode tv = o.putArray("thanhVien");
                for (JsonNode m : items(h.path("members"))) {
                    tv.add(m.path("name").asText() + (m.path("isHead").asBoolean() ? " (chủ hộ)" : " (" + m.path("relation").asText("?") + ")"));
                }
                return o;
            });
        });
    }

    @Tool(name = "tim_hop_dong_thue", description = "Tìm hợp đồng thuê theo tên/SĐT người thuê hoặc mã căn, lọc ACTIVE/ENDED/TERMINATED: id, thời hạn, tiền thuê, cọc, số ngày còn lại. Tối đa 30 dòng.")
    public String timHopDongThue(@ToolParam(description = "Tên, SĐT người thuê hoặc mã căn", required = false) String tuKhoa,
                                 @ToolParam(description = "ACTIVE, ENDED hoặc TERMINATED", required = false) String trangThai,
                                 ToolContext ctx) {
        String st = blank(trangThai) == null ? null : trangThai.trim().toUpperCase(Locale.ROOT);
        URI uri = GatewayClient.uri(HOP_DONG, "q", blank(tuKhoa), "status", st);
        return run(ctx, "tim_hop_dong_thue", uri.toString(), () -> {
            if (st != null && !List.of("ACTIVE", "ENDED", "TERMINATED").contains(st)) return thieu("Trạng thái phải là ACTIVE, ENDED hoặc TERMINATED.");
            return gon(items(gw.get(turn(ctx).user(), uri)), 30, l -> om.createObjectNode().put("id", txt(l, "id"))
                    .put("maCan", txt(l, "apartmentCode")).put("nguoiThue", txt(l, "tenantName")).put("sdt", txt(l, "tenantPhone"))
                    .put("tuNgay", txt(l, "startDate")).put("denNgay", txt(l, "endDate")).put("tienThue", l.path("monthlyRent").asLong())
                    .put("tienCoc", l.path("deposit").asLong()).put("trangThai", txt(l, "status")).put("conLaiNgay", l.path("daysLeft").asLong())
                    .put("ngayChamDut", txt(l, "terminatedAt")));
        });
    }

    @Tool(name = "tim_phuong_tien", description = "Tìm phương tiện cư dân theo biển số, tên chủ xe hoặc mã căn, lọc PENDING/APPROVED/REJECTED: id, loại, hãng, màu, trạng thái. Tối đa 30 dòng.")
    public String timPhuongTien(@ToolParam(description = "Biển số, tên chủ xe hoặc mã căn", required = false) String tuKhoa,
                                @ToolParam(description = "PENDING, APPROVED hoặc REJECTED", required = false) String trangThai,
                                ToolContext ctx) {
        return run(ctx, "tim_phuong_tien", tuKhoa + "|" + trangThai, () -> {
            String st = blank(trangThai) == null ? null : trangThai.trim().toUpperCase(Locale.ROOT);
            String k = khongDau(tuKhoa), bs = bienSo(tuKhoa);
            List<JsonNode> kq = items(gw.get(turn(ctx).user(), XE)).stream()
                    .filter(v -> st == null || st.equals(v.path("status").asText()))
                    .filter(v -> blank(tuKhoa) == null || bienSo(v.path("licensePlate").asText()).contains(bs)
                            || khongDau(v.path("ownerName").asText()).contains(k) || v.path("apartmentCode").asText().equalsIgnoreCase(tuKhoa.trim()))
                    .toList();
            return gon(kq, 30, v -> om.createObjectNode().put("id", txt(v, "id")).put("bienSo", txt(v, "licensePlate"))
                    .put("loai", txt(v, "vehicleType")).put("hang", txt(v, "brand")).put("mau", txt(v, "color"))
                    .put("chuXe", txt(v, "ownerName")).put("maCan", txt(v, "apartmentCode")).put("trangThai", txt(v, "status")));
        });
    }

    @Tool(name = "lich_bao_tri_toa_nha", description = "Lịch bảo trì/cắt điện/cắt nước ban quản lý đã tạo (id, thời gian, phạm vi). Mặc định chỉ lịch chưa hủy và chưa kết thúc. Tối đa 30 dòng.")
    public String lichBaoTriToaNha(@ToolParam(description = "true = gồm cả lịch đã qua/đã hủy", required = false) Boolean gomCaCu, ToolContext ctx) {
        return run(ctx, "lich_bao_tri_toa_nha", String.valueOf(gomCaCu), () -> {
            Instant now = Instant.ofEpochMilli(turn(ctx).startedAt());
            List<JsonNode> kq = items(gw.get(turn(ctx).user(), LICH)).stream()
                    .filter(s -> Boolean.TRUE.equals(gomCaCu) || (s.path("huyLuc").isNull() && conHieuLuc(s, now))).toList();
            return gon(kq, 30, s -> om.createObjectNode().put("id", txt(s, "id")).put("loai", txt(s, "loai")).put("tieuDe", txt(s, "tieuDe"))
                    .put("batDau", txt(s, "batDau")).put("ketThuc", txt(s, "ketThuc")).put("phamVi", txt(s, "phamVi"))
                    .put("toa", txt(s, "toa")).put("maCan", txt(s, "apartmentCode")).put("daHuy", !s.path("huyLuc").isNull() && !s.path("huyLuc").isMissingNode()));
        });
    }

    @Tool(name = "tien_ich_quan_ly", description = "Mọi tiện ích của tòa nhà kể cả đã ngừng: id, tên, vị trí, giờ mở/đóng, cần đặt trước, đang hoạt động.")
    public String tienIchQuanLy(ToolContext ctx) {
        return run(ctx, "tien_ich_quan_ly", "{}", () -> gon(items(gw.get(turn(ctx).user(), TIEN_ICH)), 50,
                f -> om.createObjectNode().put("id", txt(f, "id")).put("ten", txt(f, "name")).put("viTri", txt(f, "location"))
                        .put("moTa", txt(f, "description")).put("gioMo", hhmm(f.path("openTime").asText()))
                        .put("gioDong", hhmm(f.path("closeTime").asText())).put("canDatTruoc", f.path("bookingRequired").asBoolean())
                        .put("dangHoatDong", f.path("active").asBoolean(true))));
    }

    @Tool(name = "lich_su_khan_cap", description = "Lịch sử ca khẩn cấp cư dân báo (mới nhất, tối đa 30): loại, căn, người báo, trạng thái, thời gian phản hồi. Lọc NEW/ACKNOWLEDGED/RESOLVED/CANCELLED.")
    public String lichSuKhanCap(@ToolParam(description = "NEW, ACKNOWLEDGED, RESOLVED hoặc CANCELLED", required = false) String trangThai, ToolContext ctx) {
        String st = blank(trangThai) == null ? null : trangThai.trim().toUpperCase(Locale.ROOT);
        URI uri = GatewayClient.uri(KHAN_CAP, "status", st, "size", "30");
        return run(ctx, "lich_su_khan_cap", uri.toString(), () -> {
            if (st != null && !List.of("NEW", "ACKNOWLEDGED", "RESOLVED", "CANCELLED").contains(st)) return thieu("Trạng thái phải là NEW, ACKNOWLEDGED, RESOLVED hoặc CANCELLED.");
            return gon(items(gw.get(turn(ctx).user(), uri)), 30, e -> om.createObjectNode().put("id", txt(e, "id"))
                    .put("loai", txt(e, "type")).put("maCan", txt(e, "apartmentCode")).put("nguoiBao", txt(e, "reporterName"))
                    .put("ghiChu", txt(e, "note")).put("trangThai", txt(e, "status")).put("luc", txt(e, "createdAt"))
                    .put("xuLyXongLuc", txt(e, "resolvedAt")).put("giayPhanHoi", txt(e, "responseSeconds"))
                    .put("ketQua", txt(e, "resolutionNote")));
        });
    }

    // ---------------------------------------------------------------- cu dan

    @Tool(name = "soan_tao_cu_dan", description = "Soạn thêm hồ sơ cư dân vào căn hộ đã có (họ tên, CCCD, giới tính, SĐT, email, ngày vào ở). Chỉ tạo thẻ chờ xác nhận.")
    public String soanTaoCuDan(@ToolParam(description = "Họ tên") String hoTen,
                               @ToolParam(description = "Mã căn, vd A1-101") String maCan,
                               @ToolParam(description = "Số CCCD 12 số (hoặc CMND 9 số)") String cccd,
                               @ToolParam(description = "Nam hoặc Nữ") String gioiTinh,
                               @ToolParam(description = "SĐT 10 số bắt đầu bằng 0", required = false) String sdt,
                               @ToolParam(description = "Email", required = false) String email,
                               @ToolParam(description = "Ngày vào ở YYYY-MM-DD; trống = hôm nay", required = false) String ngayVao,
                               ToolContext ctx) {
        return run(ctx, "soan_tao_cu_dan", hoTen + "|" + maCan, () -> {
            if (blank(hoTen) == null || blank(maCan) == null) return thieu("Thiếu họ tên hoặc mã căn của cư dân.");
            String cc = cccd == null ? "" : cccd.replaceAll("\\s", "");
            if (!cc.matches("\\d{9}|\\d{12}")) return thieu("CCCD phải có 12 chữ số (hoặc CMND 9 chữ số). Hãy hỏi lại.");
            String gt = gioiTinh(gioiTinh);
            if (gt == null) return thieu("Thiếu giới tính (Nam hoặc Nữ).");
            String loi = dauTien(quaDai("Họ tên", hoTen, HO_TEN), kiemSdt(sdt), kiemEmail(email));
            if (loi != null) return thieu(loi);
            LocalDate vao = blank(ngayVao) == null ? homNay(ctx) : ngay(ngayVao);
            if (vao == null) return thieu("Ngày vào ở phải dạng YYYY-MM-DD.");
            JsonNode can = canHo(turn(ctx).user(), maCan);
            if (can == null) return thieu("Căn " + maCan.trim() + " chưa có trong danh mục — tạo căn hộ trước (soan_tao_can_ho) hoặc gọi tim_can_ho.");
            ObjectNode body = om.createObjectNode().put("fullName", hoTen.trim()).put("block", can.path("block").asText())
                    .put("apartmentCode", can.path("code").asText()).put("idCard", cc).put("gender", gt)
                    .put("status", "ACTIVE").put("joinDate", vao.toString());
            List<String> dong = new ArrayList<>(List.of("Họ tên: " + hoTen.trim(),
                    "Căn: " + can.path("code").asText() + " (tòa " + can.path("block").asText() + ")", "CCCD: " + cc,
                    "Giới tính: " + nhanGioiTinh(gt), "Ngày vào ở: " + NGAY.format(vao)));
            if (blank(sdt) != null) { body.put("phone", so(sdt)); dong.add("SĐT: " + so(sdt)); }
            if (blank(email) != null) { body.put("email", email.trim()); dong.add("Email: " + email.trim()); }
            return taoThe(store, ctx, "soan_tao_cu_dan", "POST", CU_DAN, body, "Thêm cư dân", dong, null);
        });
    }

    @Tool(name = "soan_sua_cu_dan", description = "Soạn sửa hồ sơ cư dân (tên, căn, SĐT, email, giới tính) hoặc chuyển đi (MOVED_OUT)/quay lại (ACTIVE). Cư dân nhận id, tên hoặc SĐT. Chỉ tạo thẻ.")
    public String soanSuaCuDan(@ToolParam(description = "id, tên hoặc SĐT cư dân") String cuDan,
                               @ToolParam(description = "Họ tên mới", required = false) String hoTen,
                               @ToolParam(description = "Mã căn mới", required = false) String maCan,
                               @ToolParam(description = "SĐT mới", required = false) String sdt,
                               @ToolParam(description = "Email mới", required = false) String email,
                               @ToolParam(description = "Nam hoặc Nữ", required = false) String gioiTinh,
                               @ToolParam(description = "ACTIVE (đang ở) hoặc MOVED_OUT (chuyển đi)", required = false) String trangThai,
                               ToolContext ctx) {
        return run(ctx, "soan_sua_cu_dan", cuDan + "|" + maCan + "|" + trangThai, () -> {
            RequestUser u = turn(ctx).user();
            String loi = dauTien(quaDai("Họ tên", hoTen, HO_TEN), kiemSdt(sdt), kiemEmail(email));
            if (loi != null) return thieu(loi);
            String gt = blank(gioiTinh) == null ? null : gioiTinh(gioiTinh);
            if (blank(gioiTinh) != null && gt == null) return thieu("Giới tính phải là Nam hoặc Nữ.");
            String tt = blank(trangThai) == null ? null : trangThaiCuDan(trangThai);
            if (blank(trangThai) != null && tt == null) return thieu("Trạng thái phải là ACTIVE (đang ở) hoặc MOVED_OUT (chuyển đi).");
            Chon c = chonCuDan(tatCa(u, CU_DAN), cuDan);
            if (c.loi() != null) return thieu(c.loi());
            JsonNode r = c.node();
            ObjectNode body = om.createObjectNode();
            List<String> dong = new ArrayList<>(List.of("Cư dân: " + r.path("fullName").asText() + " (căn " + r.path("apartmentCode").asText() + ")"));
            if (blank(hoTen) != null) { body.put("fullName", hoTen.trim()); dong.add("Họ tên: " + r.path("fullName").asText() + " → " + hoTen.trim()); }
            if (blank(maCan) != null) {
                JsonNode can = canHo(u, maCan);
                if (can == null) return thieu("Căn " + maCan.trim() + " chưa có trong danh mục — gọi tim_can_ho.");
                body.put("apartmentCode", can.path("code").asText()).put("block", can.path("block").asText());
                dong.add("Căn: " + r.path("apartmentCode").asText() + " → " + can.path("code").asText());
            }
            if (blank(sdt) != null) { body.put("phone", so(sdt)); dong.add("SĐT: " + r.path("phone").asText("—") + " → " + so(sdt)); }
            if (blank(email) != null) { body.put("email", email.trim()); dong.add("Email: " + r.path("email").asText("—") + " → " + email.trim()); }
            if (gt != null) { body.put("gender", gt); dong.add("Giới tính: " + nhanGioiTinh(gt)); }
            if (tt != null) {
                if (tt.equals(r.path("status").asText())) return thieu("Cư dân này đã ở trạng thái " + tt + ".");
                body.put("status", tt);
                dong.add(tt.equals("MOVED_OUT") ? "Chuyển đi: thu hồi quyền ra vào của cư dân" : "Quay lại đang ở (ACTIVE)");
            }
            if (body.isEmpty()) return thieu("Chưa có thông tin nào cần sửa. Hãy hỏi người dùng muốn đổi gì.");
            return taoThe(store, ctx, "soan_sua_cu_dan", "PATCH", CU_DAN + "/" + r.path("id").asText(), body,
                    body.size() == 1 && "MOVED_OUT".equals(tt) ? "Chuyển cư dân đi" : "Sửa hồ sơ cư dân", dong, null);
        });
    }

    @Tool(name = "soan_dang_ky_tam_tru", description = "Soạn ghi nhận cư dân vào sổ tạm trú của căn (hồ sơ phải đủ và CCCD đã xác thực). Cư dân nhận id, tên hoặc SĐT. Chỉ tạo thẻ.")
    public String soanDangKyTamTru(@ToolParam(description = "id, tên hoặc SĐT cư dân") String cuDan,
                                   @ToolParam(description = "Ngày bắt đầu cư trú YYYY-MM-DD; trống = hôm nay", required = false) String ngayVao,
                                   ToolContext ctx) {
        return run(ctx, "soan_dang_ky_tam_tru", cuDan + "|" + ngayVao, () -> {
            LocalDate vao = blank(ngayVao) == null ? homNay(ctx) : ngay(ngayVao);
            if (vao == null) return thieu("Ngày bắt đầu cư trú phải dạng YYYY-MM-DD.");
            Chon c = chonCuDan(tatCa(turn(ctx).user(), CU_DAN), cuDan);
            if (c.loi() != null) return thieu(c.loi());
            JsonNode r = c.node();
            if ("MOVED_OUT".equals(r.path("status").asText())) return thieu("Cư dân đã chuyển đi, không đăng ký tạm trú được.");
            return taoThe(store, ctx, "soan_dang_ky_tam_tru", "POST", CU_DAN + "/" + r.path("id").asText() + "/temporary-residence",
                    om.createObjectNode().put("moveInDate", vao.toString()), "Đăng ký tạm trú",
                    List.of("Cư dân: " + r.path("fullName").asText() + " (căn " + r.path("apartmentCode").asText() + ")",
                            "Ngày bắt đầu cư trú: " + NGAY.format(vao)), null);
        });
    }

    // ---------------------------------------------------------------- can ho

    @Tool(name = "soan_tao_can_ho", description = "Soạn thêm căn hộ vào danh mục (mã dạng A1-101, tầng, diện tích, số phòng, phí quản lý VND/tháng). Chỉ tạo thẻ chờ xác nhận.")
    public String soanTaoCanHo(@ToolParam(description = "Mã căn, vd A1-101") String maCan,
                               @ToolParam(description = "Tầng") Integer tang,
                               @ToolParam(description = "Diện tích m2") Double dienTich,
                               @ToolParam(description = "Số phòng ngủ") Integer phongNgu,
                               @ToolParam(description = "Số phòng tắm, ít nhất 1") Integer phongTam,
                               @ToolParam(description = "Phí quản lý VND/tháng") Long phiQuanLy,
                               @ToolParam(description = "Tòa; trống = phần trước dấu '-' của mã", required = false) String toa,
                               @ToolParam(description = "Ghi chú", required = false) String ghiChu,
                               @ToolParam(description = "true = đang bảo trì", required = false) Boolean baoTri,
                               ToolContext ctx) {
        return run(ctx, "soan_tao_can_ho", maCan + "|" + tang, () -> {
            String code = maCan == null ? "" : maCan.trim().toUpperCase(Locale.ROOT);
            if (!code.matches("^[A-Z]\\d?-\\d{3,4}$")) return thieu("Mã căn phải dạng A1-101 hoặc A-101.");
            if (tang == null || dienTich == null || phongNgu == null || phongTam == null || phiQuanLy == null)
                return thieu("Thiếu tầng, diện tích, số phòng ngủ, số phòng tắm hoặc phí quản lý.");
            String loi = kiemSoCanHo(tang, dienTich, phongNgu, phongTam, phiQuanLy);
            if (loi != null) return thieu(loi);
            String block = blank(toa) == null ? code.substring(0, code.indexOf('-')) : toa.trim().toUpperCase(Locale.ROOT);
            loi = dauTien(quaDai("Tòa", block, TOA), quaDai("Ghi chú", ghiChu, GHI_CHU_CAN_HO));
            if (loi != null) return thieu(loi);
            if (canHo(turn(ctx).user(), code) != null) return thieu("Căn " + code + " đã có trong danh mục — dùng soan_sua_can_ho để sửa.");
            String st = Boolean.TRUE.equals(baoTri) ? "MAINTENANCE" : "VACANT";
            ObjectNode body = om.createObjectNode().put("code", code).put("block", block).put("floor", tang)
                    .put("areaSqm", BigDecimal.valueOf(dienTich)).put("bedrooms", phongNgu).put("bathrooms", phongTam)
                    .put("status", st).put("monthlyFee", phiQuanLy);
            List<String> dong = new ArrayList<>(List.of("Mã căn: " + code + " (tòa " + block + ", tầng " + tang + ")",
                    "Diện tích: " + BigDecimal.valueOf(dienTich).stripTrailingZeros().toPlainString() + " m², " + phongNgu + " phòng ngủ, " + phongTam + " phòng tắm",
                    "Phí quản lý: " + vnd(phiQuanLy) + "/tháng"));
            if (st.equals("MAINTENANCE")) dong.add("Trạng thái: đang bảo trì");
            if (blank(ghiChu) != null) { body.put("note", ghiChu.trim()); dong.add("Ghi chú: " + ghiChu.trim()); }
            return taoThe(store, ctx, "soan_tao_can_ho", "POST", CAN_HO, body, "Thêm căn hộ", dong, null);
        });
    }

    @Tool(name = "soan_sua_can_ho", description = "Soạn sửa căn hộ theo mã căn: tầng, diện tích, số phòng, phí quản lý, ghi chú, bật/tắt bảo trì (không đổi được mã). Chỉ tạo thẻ chờ xác nhận.")
    public String soanSuaCanHo(@ToolParam(description = "Mã căn hoặc id") String maCan,
                               @ToolParam(description = "Tầng mới", required = false) Integer tang,
                               @ToolParam(description = "Diện tích m2 mới", required = false) Double dienTich,
                               @ToolParam(description = "Số phòng ngủ mới", required = false) Integer phongNgu,
                               @ToolParam(description = "Số phòng tắm mới", required = false) Integer phongTam,
                               @ToolParam(description = "Phí quản lý VND/tháng mới", required = false) Long phiQuanLy,
                               @ToolParam(description = "Ghi chú mới", required = false) String ghiChu,
                               @ToolParam(description = "true = bật bảo trì, false = tắt bảo trì", required = false) Boolean baoTri,
                               ToolContext ctx) {
        return run(ctx, "soan_sua_can_ho", maCan + "|" + baoTri, () -> {
            String loi = dauTien(kiemSoCanHo(tang, dienTich, phongNgu, phongTam, phiQuanLy), quaDai("Ghi chú", ghiChu, GHI_CHU_CAN_HO));
            if (loi != null) return thieu(loi);
            if (blank(maCan) == null) return thieu("Thiếu mã căn hộ.");
            JsonNode a = canHo(turn(ctx).user(), maCan);
            if (a == null) return thieu("Không tìm thấy căn " + maCan.trim() + " — gọi tim_can_ho.");
            ObjectNode body = om.createObjectNode();
            List<String> dong = new ArrayList<>(List.of("Căn: " + a.path("code").asText()));
            if (tang != null) { body.put("floor", tang); dong.add("Tầng: " + a.path("floor").asText() + " → " + tang); }
            if (dienTich != null) { body.put("areaSqm", BigDecimal.valueOf(dienTich)); dong.add("Diện tích: " + a.path("areaSqm").asText() + " → " + BigDecimal.valueOf(dienTich).stripTrailingZeros().toPlainString() + " m²"); }
            if (phongNgu != null) { body.put("bedrooms", phongNgu); dong.add("Phòng ngủ: " + a.path("bedrooms").asText() + " → " + phongNgu); }
            if (phongTam != null) { body.put("bathrooms", phongTam); dong.add("Phòng tắm: " + a.path("bathrooms").asText() + " → " + phongTam); }
            if (phiQuanLy != null) { body.put("monthlyFee", phiQuanLy); dong.add("Phí quản lý: " + vnd(a.path("monthlyFee").asLong()) + " → " + vnd(phiQuanLy)); }
            if (blank(ghiChu) != null) { body.put("note", ghiChu.trim()); dong.add("Ghi chú: " + ghiChu.trim()); }
            if (baoTri != null) {
                // Service tu tinh OCCUPIED/VACANT theo nguoi o; gui MAINTENANCE = bat, gia tri khac = tat bao tri.
                body.put("status", baoTri ? "MAINTENANCE" : "VACANT");
                dong.add(baoTri ? "Bật bảo trì" : "Tắt bảo trì");
            }
            if (body.isEmpty()) return thieu("Chưa có thông tin nào cần sửa. Hãy hỏi người dùng muốn đổi gì.");
            return taoThe(store, ctx, "soan_sua_can_ho", "PATCH", CAN_HO + "/" + a.path("id").asText(), body, "Sửa căn hộ", dong, null);
        });
    }

    // ---------------------------------------------------------------- ho gia dinh

    @Tool(name = "soan_tao_ho_gia_dinh", description = "Soạn lập hộ gia đình cho một căn (chưa có hộ đang ở) với chủ hộ; chủ hộ là cư dân của căn thì tự lấy ngày sinh, SĐT. Chỉ tạo thẻ.")
    public String soanTaoHoGiaDinh(@ToolParam(description = "Mã căn") String maCan,
                                   @ToolParam(description = "Tên hoặc id cư dân làm chủ hộ") String chuHo,
                                   @ToolParam(description = "Ngày sinh chủ hộ YYYY-MM-DD (cần nếu hồ sơ chưa có)", required = false) String ngaySinhChuHo,
                                   @ToolParam(description = "SĐT chủ hộ", required = false) String sdtChuHo,
                                   @ToolParam(description = "Ngày vào ở YYYY-MM-DD; trống = hôm nay", required = false) String ngayVao,
                                   @ToolParam(description = "APPROVED (mặc định) hoặc PENDING", required = false) String trangThai,
                                   ToolContext ctx) {
        return run(ctx, "soan_tao_ho_gia_dinh", maCan + "|" + chuHo, () -> {
            RequestUser u = turn(ctx).user();
            if (blank(maCan) == null || blank(chuHo) == null) return thieu("Thiếu mã căn hoặc chủ hộ.");
            String tt = blank(trangThai) == null ? "APPROVED" : trangThai.trim().toUpperCase(Locale.ROOT);
            if (!List.of("APPROVED", "PENDING").contains(tt)) return thieu("Trạng thái hộ mới phải là APPROVED hoặc PENDING.");
            LocalDate vao = blank(ngayVao) == null ? homNay(ctx) : ngay(ngayVao);
            if (vao == null) return thieu("Ngày vào ở phải dạng YYYY-MM-DD.");
            String loi = dauTien(kiemSdt(sdtChuHo), blank(ngaySinhChuHo) != null && ngay(ngaySinhChuHo) == null ? "Ngày sinh chủ hộ phải dạng YYYY-MM-DD." : null);
            if (loi != null) return thieu(loi);
            JsonNode can = canHo(u, maCan);
            if (can == null) return thieu("Căn " + maCan.trim() + " chưa có trong danh mục — gọi tim_can_ho.");
            String code = can.path("code").asText();
            for (JsonNode h : items(tatCa(u, HO))) {
                if (code.equalsIgnoreCase(h.path("apartment").asText()) && !"MOVED_OUT".equals(h.path("status").asText()))
                    return thieu("Căn " + code + " đang có hộ của " + h.path("headName").asText() + " — chuyển hộ cũ đi (soan_sua_ho_gia_dinh, MOVED_OUT) trước.");
            }
            // Chu ho la cu dan cua can thi lien ket ho so; khong thi chi ghi ten.
            ArrayNode cuDanCan = om.createArrayNode();
            for (JsonNode r : items(tatCa(u, CU_DAN))) if (code.equalsIgnoreCase(r.path("apartmentCode").asText())) cuDanCan.add(r);
            Chon c = chonCuDan(cuDanCan, chuHo);
            JsonNode r = c.node();
            if (r == null && (uuid(chuHo) != null || c.loi().startsWith("Có nhiều"))) return thieu(c.loi());
            String ten = r == null ? chuHo.trim() : r.path("fullName").asText();
            loi = quaDai("Tên chủ hộ", ten, HO_TEN);
            if (loi != null) return thieu(loi);
            LocalDate dob = blank(ngaySinhChuHo) != null ? ngay(ngaySinhChuHo) : r == null ? null : ngay(txt(r, "dateOfBirth"));
            if (dob == null) return thieu("Thiếu ngày sinh chủ hộ (YYYY-MM-DD). Hãy hỏi lại người dùng.");
            String phone = blank(sdtChuHo) != null ? so(sdtChuHo) : r == null ? null : txt(r, "phone");
            ObjectNode m = om.createObjectNode().put("name", ten).put("isHead", true).putNull("relation").put("dob", dob.toString());
            if (phone != null) m.put("phone", phone);
            if (r != null) m.put("residentId", r.path("id").asText());
            ObjectNode body = om.createObjectNode().put("apartment", code).put("moveInDate", vao.toString()).put("status", tt);
            body.putArray("members").add(m);
            List<String> dong = new ArrayList<>(List.of("Căn: " + code, "Chủ hộ: " + ten + (r == null ? " (chưa liên kết hồ sơ cư dân)" : ""),
                    "Ngày sinh chủ hộ: " + NGAY.format(dob), "Ngày vào ở: " + NGAY.format(vao), "Trạng thái: " + tt));
            if (phone != null) dong.add("SĐT chủ hộ: " + phone);
            return taoThe(store, ctx, "soan_tao_ho_gia_dinh", "POST", HO, body, "Lập hộ gia đình", dong, null);
        });
    }

    @Tool(name = "soan_sua_ho_gia_dinh", description = "Soạn đổi trạng thái hộ (APPROVED, PENDING, MOVED_OUT = chuyển đi) hoặc ngày vào ở. Hộ nhận id hoặc mã căn. Chỉ tạo thẻ chờ xác nhận.")
    public String soanSuaHoGiaDinh(@ToolParam(description = "id hộ hoặc mã căn") String ho,
                                   @ToolParam(description = "APPROVED, PENDING hoặc MOVED_OUT", required = false) String trangThai,
                                   @ToolParam(description = "Ngày vào ở mới YYYY-MM-DD", required = false) String ngayVao,
                                   ToolContext ctx) {
        return run(ctx, "soan_sua_ho_gia_dinh", ho + "|" + trangThai + "|" + ngayVao, () -> {
            String tt = blank(trangThai) == null ? null : trangThai.trim().toUpperCase(Locale.ROOT);
            if (tt != null && !List.of("APPROVED", "PENDING", "MOVED_OUT").contains(tt)) return thieu("Trạng thái hộ phải là APPROVED, PENDING hoặc MOVED_OUT.");
            LocalDate vao = blank(ngayVao) == null ? null : ngay(ngayVao);
            if (blank(ngayVao) != null && vao == null) return thieu("Ngày vào ở phải dạng YYYY-MM-DD.");
            if (tt == null && vao == null) return thieu("Chưa có thông tin nào cần sửa (trạng thái hoặc ngày vào ở).");
            if (blank(ho) == null) return thieu("Thiếu hộ gia đình (id hoặc mã căn).");
            List<JsonNode> all = items(tatCa(turn(ctx).user(), HO));
            UUID id = uuid(ho);
            List<JsonNode> kq = id != null ? all.stream().filter(h -> id.toString().equalsIgnoreCase(h.path("id").asText())).toList()
                    : all.stream().filter(h -> h.path("apartment").asText().equalsIgnoreCase(ho.trim()) && !"MOVED_OUT".equals(h.path("status").asText())).toList();
            if (kq.isEmpty()) return thieu("Không tìm thấy hộ đang ở của " + ho.trim() + " — gọi tim_ho_gia_dinh để lấy id.");
            if (kq.size() > 1) return thieu("Căn " + ho.trim() + " có nhiều hộ — gọi tim_ho_gia_dinh rồi dùng id.");
            JsonNode h = kq.get(0);
            if (tt != null && tt.equals(h.path("status").asText()) && vao == null) return thieu("Hộ này đã ở trạng thái " + tt + ".");
            ObjectNode body = om.createObjectNode();
            List<String> dong = new ArrayList<>(List.of("Hộ: " + h.path("headName").asText() + " (căn " + h.path("apartment").asText() + ")"));
            if (tt != null) {
                body.put("status", tt);
                dong.add("Trạng thái: " + h.path("status").asText() + " → " + tt + (tt.equals("MOVED_OUT") ? " (thành viên không có tài khoản bị thu hồi khỏi sổ hộ)" : ""));
            }
            if (vao != null) { body.put("moveInDate", vao.toString()); dong.add("Ngày vào ở: " + NGAY.format(vao)); }
            return taoThe(store, ctx, "soan_sua_ho_gia_dinh", "PATCH", HO + "/" + h.path("id").asText(), body,
                    "MOVED_OUT".equals(tt) ? "Chuyển hộ đi" : "Sửa hộ gia đình", dong, null);
        });
    }

    // ---------------------------------------------------------------- hop dong thue

    @Tool(name = "soan_tao_hop_dong_thue", description = "Soạn hợp đồng thuê căn hộ (người thuê, SĐT, từ ngày, đến ngày, tiền thuê và cọc VND). Chỉ tạo thẻ chờ xác nhận.")
    public String soanTaoHopDongThue(@ToolParam(description = "Mã căn") String maCan,
                                     @ToolParam(description = "Tên người thuê, hoặc id cư dân để liên kết") String nguoiThue,
                                     @ToolParam(description = "Từ ngày YYYY-MM-DD") String tuNgay,
                                     @ToolParam(description = "Đến ngày YYYY-MM-DD") String denNgay,
                                     @ToolParam(description = "Tiền thuê VND/tháng") Long tienThue,
                                     @ToolParam(description = "Tiền cọc VND", required = false) Long tienCoc,
                                     @ToolParam(description = "SĐT người thuê", required = false) String sdt,
                                     @ToolParam(description = "Ghi chú", required = false) String ghiChu,
                                     ToolContext ctx) {
        return run(ctx, "soan_tao_hop_dong_thue", maCan + "|" + tuNgay + "|" + denNgay, () -> {
            RequestUser u = turn(ctx).user();
            if (blank(maCan) == null || blank(nguoiThue) == null) return thieu("Thiếu mã căn hoặc người thuê.");
            LocalDate tu = ngay(tuNgay), den = ngay(denNgay);
            if (tu == null || den == null || den.isBefore(tu)) return thieu("Thiếu hoặc sai ngày (YYYY-MM-DD), đến ngày phải từ ngày bắt đầu trở đi.");
            if (tienThue == null || tienThue < 0 || (tienCoc != null && tienCoc < 0)) return thieu("Thiếu tiền thuê hoặc số tiền bị âm.");
            String loi = dauTien(quaDai("SĐT", sdt, SDT), quaDai("Ghi chú", ghiChu, GHI_CHU_HOP_DONG));
            if (loi != null) return thieu(loi);
            JsonNode can = canHo(u, maCan);
            if (can == null) return thieu("Căn " + maCan.trim() + " chưa có trong danh mục — gọi tim_can_ho.");
            JsonNode r = null;
            if (uuid(nguoiThue) != null) {
                r = findById(tatCa(u, CU_DAN), uuid(nguoiThue));
                if (r == null) return thieu("Không tìm thấy cư dân có id này — gọi tim_cu_dan.");
            }
            String ten = r == null ? nguoiThue.trim() : r.path("fullName").asText();
            loi = quaDai("Tên người thuê", ten, NGUOI_THUE);
            if (loi != null) return thieu(loi);
            String phone = blank(sdt) != null ? sdt.trim() : r == null ? null : txt(r, "phone");
            ObjectNode body = om.createObjectNode().put("apartmentCode", can.path("code").asText()).put("tenantName", ten)
                    .put("startDate", tu.toString()).put("endDate", den.toString()).put("monthlyRent", tienThue)
                    .put("deposit", tienCoc == null ? 0 : tienCoc);
            if (r != null) body.put("tenantResidentId", r.path("id").asText());
            if (phone != null) body.put("tenantPhone", phone);
            if (blank(ghiChu) != null) body.put("note", ghiChu.trim());
            List<String> dong = new ArrayList<>(List.of("Căn: " + can.path("code").asText(), "Người thuê: " + ten + (phone == null ? "" : " – " + phone),
                    "Thời hạn: " + NGAY.format(tu) + " → " + NGAY.format(den),
                    "Tiền thuê: " + vnd(tienThue) + "/tháng, cọc " + vnd(tienCoc == null ? 0 : tienCoc)));
            if (blank(ghiChu) != null) dong.add("Ghi chú: " + ghiChu.trim());
            return taoThe(store, ctx, "soan_tao_hop_dong_thue", "POST", HOP_DONG, body, "Tạo hợp đồng thuê", dong, null);
        });
    }

    @Tool(name = "soan_sua_hop_dong_thue", description = "Soạn gia hạn/sửa hợp đồng thuê đang hiệu lực: ngày kết thúc, tiền thuê, cọc, SĐT, ghi chú. Hợp đồng nhận id hoặc mã căn. Chỉ tạo thẻ.")
    public String soanSuaHopDongThue(@ToolParam(description = "id hợp đồng hoặc mã căn") String hopDong,
                                     @ToolParam(description = "Đến ngày mới YYYY-MM-DD (gia hạn)", required = false) String denNgay,
                                     @ToolParam(description = "Tiền thuê VND/tháng mới", required = false) Long tienThue,
                                     @ToolParam(description = "Tiền cọc VND mới", required = false) Long tienCoc,
                                     @ToolParam(description = "SĐT người thuê mới", required = false) String sdt,
                                     @ToolParam(description = "Ghi chú mới", required = false) String ghiChu,
                                     ToolContext ctx) {
        return run(ctx, "soan_sua_hop_dong_thue", hopDong + "|" + denNgay, () -> {
            LocalDate den = blank(denNgay) == null ? null : ngay(denNgay);
            if (blank(denNgay) != null && den == null) return thieu("Đến ngày phải dạng YYYY-MM-DD.");
            if ((tienThue != null && tienThue < 0) || (tienCoc != null && tienCoc < 0)) return thieu("Số tiền không được âm.");
            String loi = dauTien(quaDai("SĐT", sdt, SDT), quaDai("Ghi chú", ghiChu, GHI_CHU_HOP_DONG));
            if (loi != null) return thieu(loi);
            if (den == null && tienThue == null && tienCoc == null && blank(sdt) == null && blank(ghiChu) == null)
                return thieu("Chưa có thông tin nào cần sửa. Hãy hỏi người dùng muốn đổi gì.");
            Chon c = chonHopDong(turn(ctx).user(), hopDong);
            if (c.loi() != null) return thieu(c.loi());
            JsonNode l = c.node();
            LocalDate tu = ngay(txt(l, "startDate"));
            if (den != null && tu != null && den.isBefore(tu)) return thieu("Đến ngày phải từ ngày bắt đầu " + NGAY.format(tu) + " trở đi.");
            // PUT thay ca ban ghi: gop gia tri cu voi phan sua.
            ObjectNode body = om.createObjectNode().put("apartmentCode", txt(l, "apartmentCode")).put("tenantName", txt(l, "tenantName"))
                    .put("startDate", txt(l, "startDate")).put("endDate", den == null ? txt(l, "endDate") : den.toString())
                    .put("monthlyRent", tienThue == null ? l.path("monthlyRent").asLong() : tienThue)
                    .put("deposit", tienCoc == null ? l.path("deposit").asLong() : tienCoc)
                    .put("tenantPhone", blank(sdt) == null ? txt(l, "tenantPhone") : sdt.trim())
                    .put("note", blank(ghiChu) == null ? txt(l, "note") : ghiChu.trim());
            if (txt(l, "tenantResidentId") != null) body.put("tenantResidentId", txt(l, "tenantResidentId"));
            List<String> dong = new ArrayList<>(List.of("Hợp đồng: căn " + txt(l, "apartmentCode") + " – " + txt(l, "tenantName")));
            if (den != null) dong.add("Đến ngày: " + ngayVn(txt(l, "endDate")) + " → " + NGAY.format(den));
            if (tienThue != null) dong.add("Tiền thuê: " + vnd(l.path("monthlyRent").asLong()) + " → " + vnd(tienThue));
            if (tienCoc != null) dong.add("Tiền cọc: " + vnd(l.path("deposit").asLong()) + " → " + vnd(tienCoc));
            if (blank(sdt) != null) dong.add("SĐT: " + sdt.trim());
            if (blank(ghiChu) != null) dong.add("Ghi chú: " + ghiChu.trim());
            return taoThe(store, ctx, "soan_sua_hop_dong_thue", "PUT", HOP_DONG + "/" + txt(l, "id"), body,
                    den != null ? "Gia hạn hợp đồng thuê" : "Sửa hợp đồng thuê", dong, null);
        });
    }

    @Tool(name = "soan_cham_dut_hop_dong", description = "Soạn chấm dứt sớm hợp đồng thuê đang hiệu lực (ngày chấm dứt, ghi chú). Hợp đồng nhận id hoặc mã căn. Chỉ tạo thẻ chờ xác nhận.")
    public String soanChamDutHopDong(@ToolParam(description = "id hợp đồng hoặc mã căn") String hopDong,
                                     @ToolParam(description = "Ngày chấm dứt YYYY-MM-DD; trống = hôm nay", required = false) String ngayChamDut,
                                     @ToolParam(description = "Ghi chú/lý do", required = false) String ghiChu,
                                     ToolContext ctx) {
        return run(ctx, "soan_cham_dut_hop_dong", hopDong + "|" + ngayChamDut, () -> {
            LocalDate d = blank(ngayChamDut) == null ? homNay(ctx) : ngay(ngayChamDut);
            if (d == null) return thieu("Ngày chấm dứt phải dạng YYYY-MM-DD.");
            String loi = quaDai("Ghi chú", ghiChu, GHI_CHU_CHAM_DUT);
            if (loi != null) return thieu(loi);
            Chon c = chonHopDong(turn(ctx).user(), hopDong);
            if (c.loi() != null) return thieu(c.loi());
            JsonNode l = c.node();
            LocalDate tu = ngay(txt(l, "startDate"));
            if (tu != null && d.isBefore(tu)) return thieu("Ngày chấm dứt không được trước ngày bắt đầu " + NGAY.format(tu) + ".");
            ObjectNode body = om.createObjectNode().put("terminatedAt", d.toString());
            List<String> dong = new ArrayList<>(List.of("Hợp đồng: căn " + txt(l, "apartmentCode") + " – " + txt(l, "tenantName"),
                    "Thời hạn: " + ngayVn(txt(l, "startDate")) + " → " + ngayVn(txt(l, "endDate")), "Chấm dứt ngày: " + NGAY.format(d)));
            if (blank(ghiChu) != null) { body.put("note", ghiChu.trim()); dong.add("Ghi chú: " + ghiChu.trim()); }
            return taoThe(store, ctx, "soan_cham_dut_hop_dong", "POST", HOP_DONG + "/" + txt(l, "id") + "/terminate", body,
                    "Chấm dứt hợp đồng thuê", dong, null);
        });
    }

    // ---------------------------------------------------------------- phuong tien

    @Tool(name = "soan_them_phuong_tien", description = "Soạn thêm phương tiện cho cư dân đang ở và có tài khoản (loại CAR/MOTORBIKE/BICYCLE, biển số, hãng, màu). Xe mới ở trạng thái chờ duyệt. Chỉ tạo thẻ.")
    public String soanThemPhuongTien(@ToolParam(description = "id, tên hoặc SĐT cư dân chủ xe") String cuDan,
                                     @ToolParam(description = "CAR, MOTORBIKE hoặc BICYCLE") String loaiXe,
                                     @ToolParam(description = "Biển số (xe đạp được trống)", required = false) String bienSo,
                                     @ToolParam(description = "Hãng xe", required = false) String hangXe,
                                     @ToolParam(description = "Màu xe", required = false) String mauXe,
                                     @ToolParam(description = "Màu biển: WHITE, YELLOW, BLUE, RED", required = false) String mauBien,
                                     ToolContext ctx) {
        return run(ctx, "soan_them_phuong_tien", cuDan + "|" + loaiXe + "|" + bienSo, () -> {
            RequestUser u = turn(ctx).user();
            String loai = loaiXe(loaiXe);
            if (loai == null) return thieu("Loại xe phải là CAR (ô tô), MOTORBIKE (xe máy) hoặc BICYCLE (xe đạp).");
            String loi = kiemXe(loai, bienSo, hangXe, mauXe, mauBien);
            if (loi != null) return thieu(loi);
            Chon c = chonCuDan(tatCa(u, CU_DAN), cuDan);
            if (c.loi() != null) return thieu(c.loi());
            JsonNode r = c.node();
            if (txt(r, "userId") == null) return thieu("Cư dân " + r.path("fullName").asText() + " chưa có tài khoản nên chưa gắn được phương tiện.");
            if (!"ACTIVE".equals(r.path("status").asText())) return thieu("Chỉ gắn phương tiện cho cư dân đang ở.");
            String bs = blank(bienSo) == null ? null : bienSo.trim().toUpperCase(Locale.ROOT);
            if (bs != null && trungBienSo(u, bs, null) != null) return thieu("Biển số " + bs + " đã đăng ký trong hệ thống — gọi tim_phuong_tien.");
            ObjectNode body = om.createObjectNode().put("userId", txt(r, "userId")).put("vehicleType", loai).put("status", "PENDING");
            datXe(body, bs, hangXe, mauXe, mauBien(mauBien));
            List<String> dong = new ArrayList<>(List.of("Chủ xe: " + r.path("fullName").asText() + " (căn " + r.path("apartmentCode").asText() + ")"));
            dong.addAll(moTaXe(body));
            dong.add("Trạng thái: chờ duyệt");
            return taoThe(store, ctx, "soan_them_phuong_tien", "POST", XE, body, "Thêm phương tiện", dong, null);
        });
    }

    @Tool(name = "soan_sua_phuong_tien", description = "Soạn sửa phương tiện (loại, biển số, hãng, màu). Xe nhận id hoặc biển số; đổi thông tin thì xe về chờ duyệt. Chỉ tạo thẻ chờ xác nhận.")
    public String soanSuaPhuongTien(@ToolParam(description = "id hoặc biển số xe") String phuongTien,
                                    @ToolParam(description = "CAR, MOTORBIKE hoặc BICYCLE", required = false) String loaiXe,
                                    @ToolParam(description = "Biển số mới", required = false) String bienSo,
                                    @ToolParam(description = "Hãng xe mới", required = false) String hangXe,
                                    @ToolParam(description = "Màu xe mới", required = false) String mauXe,
                                    @ToolParam(description = "Màu biển: WHITE, YELLOW, BLUE, RED", required = false) String mauBien,
                                    ToolContext ctx) {
        return run(ctx, "soan_sua_phuong_tien", phuongTien + "|" + bienSo, () -> {
            RequestUser u = turn(ctx).user();
            if (blank(loaiXe) == null && blank(bienSo) == null && blank(hangXe) == null && blank(mauXe) == null && blank(mauBien) == null)
                return thieu("Chưa có thông tin nào cần sửa. Hãy hỏi người dùng muốn đổi gì.");
            if (blank(loaiXe) != null && loaiXe(loaiXe) == null) return thieu("Loại xe phải là CAR, MOTORBIKE hoặc BICYCLE.");
            Chon c = chonXe(u, phuongTien);
            if (c.loi() != null) return thieu(c.loi());
            JsonNode v = c.node();
            String loai = blank(loaiXe) == null ? v.path("vehicleType").asText() : loaiXe(loaiXe);
            String bs = blank(bienSo) != null ? bienSo.trim().toUpperCase(Locale.ROOT) : txt(v, "licensePlate");
            String hang = blank(hangXe) == null ? txt(v, "brand") : hangXe.trim(), mau = blank(mauXe) == null ? txt(v, "color") : mauXe.trim();
            String mb = blank(mauBien) == null ? txt(v, "licensePlateColor") : mauBien;
            String loi = kiemXe(loai, bs, hang, mau, mb);
            if (loi != null) return thieu(loi);
            if (bs != null && trungBienSo(u, bs, txt(v, "id")) != null) return thieu("Biển số " + bs + " đã đăng ký cho xe khác.");
            // PATCH nay doi du truong (userId, vehicleType, status @NotBlank): gop gia tri cu.
            ObjectNode body = om.createObjectNode().put("userId", txt(v, "userId")).put("vehicleType", loai).put("status", txt(v, "status"));
            datXe(body, bs, hang, mau, mauBien(mb));
            List<String> dong = new ArrayList<>(List.of("Xe: " + v.path("licensePlate").asText("không biển số") + " của " + v.path("ownerName").asText()
                    + " (căn " + v.path("apartmentCode").asText() + ")"));
            dong.addAll(moTaXe(body));
            dong.add("Thông tin xe đổi thì xe về trạng thái chờ duyệt");
            return taoThe(store, ctx, "soan_sua_phuong_tien", "PATCH", XE + "/" + txt(v, "id"), body, "Sửa phương tiện", dong, null);
        });
    }

    @Tool(name = "soan_duyet_phuong_tien", description = "Soạn duyệt hoặc từ chối phương tiện đang chờ duyệt (id hoặc biển số). Từ chối phải có lý do. Chỉ tạo thẻ chờ xác nhận.")
    public String soanDuyetPhuongTien(@ToolParam(description = "id hoặc biển số xe") String phuongTien,
                                      @ToolParam(description = "true = duyệt, false = từ chối") Boolean dongY,
                                      @ToolParam(description = "Lý do (bắt buộc khi từ chối)", required = false) String lyDo,
                                      ToolContext ctx) {
        return run(ctx, "soan_duyet_phuong_tien", phuongTien + "|" + dongY, () -> {
            if (dongY == null) return thieu("Thiếu quyết định duyệt hay từ chối.");
            if (!dongY && blank(lyDo) == null) return thieu("Từ chối phương tiện phải có lý do. Hãy hỏi lại người dùng.");
            String loi = quaDai("Lý do", lyDo, LY_DO_XE);
            if (loi != null) return thieu(loi);
            Chon c = chonXe(turn(ctx).user(), phuongTien);
            if (c.loi() != null) return thieu(c.loi());
            JsonNode v = c.node();
            if (!"PENDING".equals(v.path("status").asText())) return thieu("Xe này không còn chờ duyệt (trạng thái " + v.path("status").asText() + ").");
            ObjectNode body = om.createObjectNode().put("status", dongY ? "APPROVED" : "REJECTED");
            List<String> dong = new ArrayList<>(List.of("Xe: " + v.path("licensePlate").asText("không biển số") + " – " + nhanLoaiXe(v.path("vehicleType").asText()),
                    "Chủ xe: " + v.path("ownerName").asText() + " (căn " + v.path("apartmentCode").asText() + ")", "Quyết định: " + (dongY ? "Duyệt" : "Từ chối")));
            if (blank(lyDo) != null) { body.put("reason", lyDo.trim()); dong.add("Lý do: " + lyDo.trim()); }
            return taoThe(store, ctx, "soan_duyet_phuong_tien", "PATCH", XE + "/" + txt(v, "id") + "/status", body,
                    dongY ? "Duyệt phương tiện" : "Từ chối phương tiện", dong, null);
        });
    }

    // ---------------------------------------------------------------- yeu cau, lich bao tri, tien ich

    @Tool(name = "soan_trang_thai_yeu_cau", description = "Soạn đổi trạng thái yêu cầu dịch vụ (id từ yeu_cau_dang_mo): NEW→PROCESSING/CANCELLED, PROCESSING→DONE/CANCELLED, kèm ghi chú. Chỉ tạo thẻ.")
    public String soanTrangThaiYeuCau(@ToolParam(description = "id yêu cầu") String yeuCau,
                                      @ToolParam(description = "PROCESSING, DONE hoặc CANCELLED") String trangThai,
                                      @ToolParam(description = "Ghi chú gửi kèm", required = false) String ghiChu,
                                      ToolContext ctx) {
        return run(ctx, "soan_trang_thai_yeu_cau", yeuCau + "|" + trangThai, () -> {
            UUID id = uuid(yeuCau);
            if (id == null) return thieu("Thiếu id yêu cầu hợp lệ — gọi yeu_cau_dang_mo để lấy id.");
            String tt = trangThai == null ? "" : trangThai.trim().toUpperCase(Locale.ROOT);
            if (!List.of("NEW", "PROCESSING", "DONE", "CANCELLED").contains(tt)) return thieu("Trạng thái phải là PROCESSING, DONE hoặc CANCELLED.");
            String loi = quaDai("Ghi chú", ghiChu, GHI_CHU_YEU_CAU);
            if (loi != null) return thieu(loi);
            JsonNode y = findById(gw.get(turn(ctx).user(), YEU_CAU), id);
            if (y == null) return thieu("Không tìm thấy yêu cầu này — gọi yeu_cau_dang_mo để lấy id đúng.");
            String cu = y.path("status").asText();
            if (cu.equals(tt) && blank(ghiChu) == null) return thieu("Yêu cầu đã ở trạng thái " + tt + ".");
            if (!cu.equals(tt) && !chuyenHopLe(cu, tt))
                return thieu("Không chuyển được yêu cầu từ " + cu + " sang " + tt + " (chỉ NEW→PROCESSING/CANCELLED, PROCESSING→DONE/CANCELLED).");
            ObjectNode body = om.createObjectNode().put("status", tt);
            List<String> dong = new ArrayList<>(List.of("Yêu cầu: " + y.path("title").asText() + " (căn " + y.path("apartmentCode").asText("?") + ")",
                    "Trạng thái: " + cu + " → " + tt));
            if (blank(ghiChu) != null) { body.put("note", ghiChu.trim()); dong.add("Ghi chú: " + ghiChu.trim()); }
            return taoThe(store, ctx, "soan_trang_thai_yeu_cau", "PATCH", YEU_CAU + "/" + id, body, "Cập nhật yêu cầu dịch vụ", dong, null);
        });
    }

    @Tool(name = "soan_huy_lich_bao_tri", description = "Soạn hủy một lịch bảo trì/cắt điện/cắt nước chưa kết thúc (id từ lich_bao_tri_toa_nha); cư dân được báo hủy. Chỉ tạo thẻ chờ xác nhận.")
    public String soanHuyLichBaoTri(@ToolParam(description = "id lịch") String lich, ToolContext ctx) {
        return run(ctx, "soan_huy_lich_bao_tri", String.valueOf(lich), () -> {
            UUID id = uuid(lich);
            if (id == null) return thieu("Thiếu id lịch hợp lệ — gọi lich_bao_tri_toa_nha để lấy id.");
            JsonNode s = findById(gw.get(turn(ctx).user(), LICH), id);
            if (s == null) return thieu("Không tìm thấy lịch này — gọi lich_bao_tri_toa_nha để lấy id đúng.");
            if (!s.path("huyLuc").isNull() && !s.path("huyLuc").isMissingNode()) return thieu("Lịch này đã được hủy.");
            if (!conHieuLuc(s, Instant.ofEpochMilli(turn(ctx).startedAt()))) return thieu("Lịch này đã kết thúc, không hủy được.");
            String pv = s.path("phamVi").asText();
            return taoThe(store, ctx, "soan_huy_lich_bao_tri", "POST", LICH + "/" + id + "/cancel", null, "Hủy lịch bảo trì",
                    List.of("Lịch: " + s.path("tieuDe").asText() + " (" + s.path("loai").asText() + ")",
                            "Từ " + gio(s.path("batDau").asText()) + " đến " + gio(s.path("ketThuc").asText()),
                            "Phạm vi: " + (pv.equals("TOA") ? "tòa " + s.path("toa").asText() : pv.equals("CAN_HO") ? "căn " + s.path("apartmentCode").asText() : "toàn khu")), null);
        });
    }

    @Tool(name = "soan_sua_tien_ich", description = "Soạn sửa tiện ích (tên, mô tả, vị trí, giờ mở/đóng, cần đặt trước) và/hoặc ngừng/mở lại hoạt động. Tiện ích nhận id hoặc tên. Chỉ tạo thẻ.")
    public String soanSuaTienIch(@ToolParam(description = "id hoặc tên tiện ích") String tienIch,
                                 @ToolParam(description = "Tên mới", required = false) String ten,
                                 @ToolParam(description = "Mô tả mới", required = false) String moTa,
                                 @ToolParam(description = "Vị trí mới", required = false) String viTri,
                                 @ToolParam(description = "Giờ mở cửa HH:mm", required = false) String gioMo,
                                 @ToolParam(description = "Giờ đóng cửa HH:mm", required = false) String gioDong,
                                 @ToolParam(description = "Cần đặt trước không", required = false) Boolean canDatTruoc,
                                 @ToolParam(description = "false = ngừng hoạt động, true = mở lại", required = false) Boolean dangHoatDong,
                                 ToolContext ctx) {
        return run(ctx, "soan_sua_tien_ich", tienIch + "|" + dangHoatDong, () -> {
            boolean sua = blank(ten) != null || blank(moTa) != null || blank(viTri) != null || blank(gioMo) != null
                    || blank(gioDong) != null || canDatTruoc != null;
            if (!sua && dangHoatDong == null) return thieu("Chưa có thông tin nào cần sửa. Hãy hỏi người dùng muốn đổi gì.");
            String loi = dauTien(quaDai("Tên", ten, TEN_TIEN_ICH), quaDai("Mô tả", moTa, MO_TA_TIEN_ICH), quaDai("Vị trí", viTri, VI_TRI_TIEN_ICH));
            if (loi != null) return thieu(loi);
            if ((blank(gioMo) != null && gio(gioMo, true) == null) || (blank(gioDong) != null && gio(gioDong, true) == null))
                return thieu("Giờ mở/đóng cửa phải dạng HH:mm.");
            Chon c = chon(gw.get(turn(ctx).user(), TIEN_ICH), tienIch, "name", "tiện ích", "tien_ich_quan_ly");
            if (c.loi() != null) return thieu(c.loi());
            JsonNode f = c.node();
            String fid = txt(f, "id"), tenCu = f.path("name").asText();
            List<PendingAction.Goi> loat = new ArrayList<>();
            List<String> dong = new ArrayList<>(List.of("Tiện ích: " + tenCu));
            if (sua) {
                if (blank(txt(f, "imageUrl")) == null) return thieu("Tiện ích này chưa có ảnh nên hệ thống không cho sửa — cập nhật ảnh trên trang quản lý trước.");
                LocalTime mo = blank(gioMo) == null ? gio(f.path("openTime").asText(), false) : gio(gioMo, true);
                LocalTime dong2 = blank(gioDong) == null ? gio(f.path("closeTime").asText(), false) : gio(gioDong, true);
                if (mo == null || dong2 == null || !mo.isBefore(dong2)) return thieu("Giờ mở cửa phải trước giờ đóng cửa.");
                // PUT thay ca ban ghi: gop gia tri cu.
                ObjectNode body = om.createObjectNode().put("name", blank(ten) == null ? tenCu : ten.trim())
                        .put("description", blank(moTa) == null ? txt(f, "description") : moTa.trim())
                        .put("location", blank(viTri) == null ? txt(f, "location") : viTri.trim())
                        .put("openTime", mo.toString()).put("closeTime", dong2.toString())
                        .put("bookingRequired", canDatTruoc == null ? f.path("bookingRequired").asBoolean() : canDatTruoc)
                        .put("imageUrl", txt(f, "imageUrl"));
                loat.add(new PendingAction.Goi("PUT", TIEN_ICH + "/" + fid, body, "Sửa thông tin"));
                if (blank(ten) != null) dong.add("Tên: " + tenCu + " → " + ten.trim());
                if (blank(moTa) != null) dong.add("Mô tả: " + moTa.trim());
                if (blank(viTri) != null) dong.add("Vị trí: " + f.path("location").asText("—") + " → " + viTri.trim());
                if (blank(gioMo) != null || blank(gioDong) != null)
                    dong.add("Giờ mở cửa: " + hhmm(f.path("openTime").asText()) + "–" + hhmm(f.path("closeTime").asText()) + " → " + mo + "–" + dong2);
                if (canDatTruoc != null) dong.add("Cần đặt trước: " + (canDatTruoc ? "có" : "không"));
            }
            boolean dangMo = f.path("active").asBoolean(true);
            if (dangHoatDong != null && dangHoatDong != dangMo) {
                // DELETE o day la ngung hoat dong (deactivate), khong xoa ban ghi.
                loat.add(dangHoatDong ? new PendingAction.Goi("POST", TIEN_ICH + "/" + fid + "/activate", null, "Mở lại hoạt động")
                        : new PendingAction.Goi("DELETE", TIEN_ICH + "/" + fid, null, "Ngừng hoạt động"));
                dong.add(dangHoatDong ? "Mở lại hoạt động" : "Ngừng hoạt động (cư dân không đặt được nữa)");
            } else if (!sua) {
                return thieu("Tiện ích " + tenCu + " đã " + (dangMo ? "đang hoạt động" : "ngừng hoạt động") + " sẵn.");
            }
            if (loat.size() == 1) {
                PendingAction.Goi g = loat.get(0);
                return taoThe(store, ctx, "soan_sua_tien_ich", g.method(), g.path(), g.body(), "Sửa tiện ích", dong, null);
            }
            return taoThe(store, ctx, "soan_sua_tien_ich", null, null, null, "Sửa tiện ích", dong, loat);
        });
    }

    // ---------------------------------------------------------------- tien ich noi bo

    /** Gop moi trang (size 200) cua mot danh sach PageResponse, toi da TRANG_TOI_DA trang. */
    private JsonNode tatCa(RequestUser u, String path) {
        ArrayNode out = om.createArrayNode();
        for (int p = 0; p < TRANG_TOI_DA; p++) {
            JsonNode trang = gw.get(u, path + "?page=" + p + "&size=200");
            items(trang).forEach(out::add);
            if (trang == null || !trang.isObject() || p + 1 >= trang.path("pages").asInt(1)) break;
        }
        return out;
    }

    /** {tong, ketQua[max dong dau]} kem ghi chu khi bi cat. */
    private ObjectNode gon(List<JsonNode> rows, int max, Function<JsonNode, ObjectNode> f) {
        ObjectNode o = om.createObjectNode().put("tong", rows.size());
        ArrayNode a = o.putArray("ketQua");
        rows.stream().limit(max).map(f).forEach(a::add);
        if (rows.size() > max) o.put("ghiChu", "Chỉ hiện " + max + " dòng đầu, hãy thu hẹp từ khóa.");
        return o;
    }

    private JsonNode canHo(RequestUser u, String q) {
        UUID id = uuid(q);
        for (JsonNode a : items(tatCa(u, CAN_HO))) {
            if (id != null ? id.toString().equalsIgnoreCase(a.path("id").asText()) : a.path("code").asText().equalsIgnoreCase(q.trim())) return a;
        }
        return null;
    }

    /** Cu dan theo id, SĐT (khop du so) hoac ten khong dau (trung khop roi chua chuoi); nhieu ket qua thi bao kem id. */
    static Chon chonCuDan(JsonNode list, String q) {
        if (blank(q) == null) return new Chon(null, "Thiếu cư dân (id, tên hoặc SĐT).");
        List<JsonNode> all = items(list);
        UUID id = uuid(q);
        if (id != null) {
            for (JsonNode r : all) if (id.toString().equalsIgnoreCase(r.path("id").asText())) return new Chon(r, null);
            return new Chon(null, "Không tìm thấy cư dân có id này — gọi tim_cu_dan.");
        }
        List<JsonNode> gan;
        if (laSo(q)) {
            gan = all.stream().filter(r -> so(r.path("phone").asText()).equals(so(q))).toList();
        } else {
            String k = khongDau(q);
            gan = all.stream().filter(r -> khongDau(r.path("fullName").asText()).equals(k)).toList();
            if (gan.isEmpty()) gan = all.stream().filter(r -> khongDau(r.path("fullName").asText()).contains(k)).toList();
        }
        if (gan.size() == 1) return new Chon(gan.get(0), null);
        if (gan.isEmpty()) return new Chon(null, "Không tìm thấy cư dân \"" + q.trim() + "\" — gọi tim_cu_dan.");
        return new Chon(null, "Có nhiều cư dân khớp \"" + q.trim() + "\": " + String.join(", ", gan.stream().limit(5)
                .map(r -> r.path("fullName").asText() + " (căn " + r.path("apartmentCode").asText() + ", id " + r.path("id").asText() + ")").toList())
                + ". Hỏi lại người dùng chọn một rồi dùng id.");
    }

    /** Hop dong ACTIVE theo id, hoac theo ma can (dung mot hop dong dang hieu luc). */
    private Chon chonHopDong(RequestUser u, String q) {
        if (blank(q) == null) return new Chon(null, "Thiếu hợp đồng (id hoặc mã căn).");
        UUID id = uuid(q);
        JsonNode l;
        if (id != null) {
            l = gw.get(u, HOP_DONG + "/" + id);
        } else {
            List<JsonNode> ds = items(gw.get(u, GatewayClient.uri(HOP_DONG, "apartmentCode", q.trim(), "status", "ACTIVE")));
            if (ds.isEmpty()) return new Chon(null, "Căn " + q.trim() + " không có hợp đồng thuê đang hiệu lực — gọi tim_hop_dong_thue.");
            if (ds.size() > 1) return new Chon(null, "Căn " + q.trim() + " có nhiều hợp đồng đang hiệu lực — gọi tim_hop_dong_thue rồi dùng id.");
            l = ds.get(0);
        }
        if (l == null || txt(l, "id") == null) return new Chon(null, "Không tìm thấy hợp đồng — gọi tim_hop_dong_thue.");
        if (!"ACTIVE".equals(l.path("status").asText())) return new Chon(null, "Hợp đồng này đã " + l.path("status").asText() + ", không sửa/chấm dứt được.");
        return new Chon(l, null);
    }

    /** Xe theo id hoac bien so (bo dau cach/cham/gach). */
    private Chon chonXe(RequestUser u, String q) {
        if (blank(q) == null) return new Chon(null, "Thiếu phương tiện (id hoặc biển số).");
        UUID id = uuid(q);
        String bs = bienSo(q);
        for (JsonNode v : items(gw.get(u, XE))) {
            if (id != null ? id.toString().equalsIgnoreCase(v.path("id").asText()) : !bs.isEmpty() && bs.equals(bienSo(v.path("licensePlate").asText()))) return new Chon(v, null);
        }
        return new Chon(null, "Không tìm thấy phương tiện \"" + q.trim() + "\" — gọi tim_phuong_tien.");
    }

    private JsonNode trungBienSo(RequestUser u, String bs, String boQuaId) {
        for (JsonNode v : items(gw.get(u, XE))) {
            if (bienSo(bs).equals(bienSo(v.path("licensePlate").asText())) && !v.path("id").asText().equalsIgnoreCase(String.valueOf(boQuaId))) return v;
        }
        return null;
    }

    private static String kiemXe(String loai, String bs, String hang, String mau, String mauBien) {
        if (blank(bs) == null && !"BICYCLE".equals(loai)) return "Thiếu biển số (chỉ xe đạp được để trống).";
        if (blank(mauBien) != null && mauBien(mauBien) == null) return "Màu biển phải là WHITE, YELLOW, BLUE hoặc RED.";
        return dauTien(quaDai("Biển số", bs, BIEN_SO), quaDai("Hãng xe", hang, HANG_XE), quaDai("Màu xe", mau, MAU_XE));
    }

    private static void datXe(ObjectNode body, String bs, String hang, String mau, String mauBien) {
        if (bs != null) body.put("licensePlate", bs);
        if (blank(hang) != null) body.put("brand", hang.trim());
        if (blank(mau) != null) body.put("color", mau.trim());
        if (bs != null && mauBien != null && !"BICYCLE".equals(body.path("vehicleType").asText())) body.put("licensePlateColor", mauBien);
    }

    private static List<String> moTaXe(ObjectNode b) {
        List<String> d = new ArrayList<>(List.of("Loại: " + nhanLoaiXe(b.path("vehicleType").asText()),
                "Biển số: " + b.path("licensePlate").asText("không có") + (b.has("licensePlateColor") ? " (biển " + b.path("licensePlateColor").asText() + ")" : "")));
        if (b.has("brand")) d.add("Hãng: " + b.path("brand").asText());
        if (b.has("color")) d.add("Màu: " + b.path("color").asText());
        return d;
    }

    private static String kiemSoCanHo(Integer tang, Double dienTich, Integer phongNgu, Integer phongTam, Long phi) {
        if (tang != null && (tang <= 0 || tang > Short.MAX_VALUE)) return "Tầng phải là số dương.";
        if (dienTich != null && dienTich <= 0) return "Diện tích phải lớn hơn 0.";
        if (phongNgu != null && (phongNgu < 0 || phongNgu > Short.MAX_VALUE)) return "Số phòng ngủ không hợp lệ.";
        if (phongTam != null && (phongTam < 1 || phongTam > Short.MAX_VALUE)) return "Số phòng tắm phải ít nhất 1.";
        if (phi != null && phi < 0) return "Phí quản lý không được âm.";
        return null;
    }

    private static String kiemSdt(String sdt) {
        if (blank(sdt) == null) return null;
        return so(sdt).matches("0\\d{9}") && sdt.replaceAll("[\\s.\\-]", "").matches("\\d+") ? null
                : "Số điện thoại phải gồm 10 chữ số và bắt đầu bằng 0.";
    }

    private static String kiemEmail(String email) {
        if (blank(email) == null) return null;
        if (!email.trim().matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) return "Email không hợp lệ.";
        return quaDai("Email", email, EMAIL);
    }

    private static boolean chuyenHopLe(String cu, String moi) {
        return switch (cu) {
            case "NEW" -> moi.equals("PROCESSING") || moi.equals("CANCELLED");
            case "PROCESSING" -> moi.equals("DONE") || moi.equals("CANCELLED");
            default -> false;
        };
    }

    private static boolean conHieuLuc(JsonNode s, Instant now) {
        try { return Instant.parse(s.path("ketThuc").asText()).isAfter(now); } catch (Exception e) { return true; }
    }

    private static List<String> nguoiO(JsonNode a) {
        List<String> out = new ArrayList<>();
        a.path("residentNames").forEach(n -> out.add(n.asText()));
        return out;
    }

    static String gioiTinh(String s) {
        String k = khongDau(s);
        return switch (k) {
            case "nam", "male", "m" -> "MALE";
            case "nu", "female", "f" -> "FEMALE";
            default -> null;
        };
    }

    private static String nhanGioiTinh(String g) {
        return "MALE".equals(g) ? "Nam" : "Nữ";
    }

    private static String trangThaiCuDan(String s) {
        String k = khongDau(s).replace(" ", "_");
        return switch (k) {
            case "active", "dang_o" -> "ACTIVE";
            case "moved_out", "chuyen_di", "da_chuyen_di" -> "MOVED_OUT";
            default -> null;
        };
    }

    static String loaiXe(String s) {
        String k = khongDau(s).replace(" ", "");
        return switch (k) {
            case "car", "oto", "xehoi" -> "CAR";
            case "motorbike", "xemay" -> "MOTORBIKE";
            case "bicycle", "xedap" -> "BICYCLE";
            default -> null;
        };
    }

    private static String nhanLoaiXe(String t) {
        return switch (t) {
            case "CAR" -> "ô tô";
            case "MOTORBIKE" -> "xe máy";
            case "BICYCLE" -> "xe đạp";
            default -> t;
        };
    }

    private static String mauBien(String s) {
        if (blank(s) == null) return null;
        String k = khongDau(s);
        return switch (k) {
            case "white", "trang" -> "WHITE";
            case "yellow", "vang" -> "YELLOW";
            case "blue", "xanh" -> "BLUE";
            case "red", "do" -> "RED";
            default -> null;
        };
    }

    /** "51A-123.45" -> "51A12345". */
    private static String bienSo(String s) {
        return s == null ? "" : s.replaceAll("[\\s.\\-]", "").toUpperCase(Locale.ROOT);
    }

    private static boolean laSo(String s) {
        return s != null && s.replaceAll("[\\s.\\-+]", "").matches("\\d{4,}");
    }

    private static String so(String s) {
        return s == null ? "" : s.replaceAll("\\D", "");
    }

    private static String txt(JsonNode n, String f) {
        JsonNode v = n.path(f);
        return v.isMissingNode() || v.isNull() ? null : v.asText();
    }

    private static String vnd(long v) {
        return NumberFormat.getIntegerInstance(Locale.forLanguageTag("vi-VN")).format(v) + " đ";
    }

    private static LocalDate homNay(ToolContext ctx) {
        return Instant.ofEpochMilli(turn(ctx).startedAt()).atZone(VN).toLocalDate();
    }

    private static UUID uuid(String s) {
        try { return s == null ? null : UUID.fromString(s.trim()); } catch (Exception e) { return null; }
    }

    private static LocalDate ngay(String s) {
        try { return s == null ? null : LocalDate.parse(s.trim()); } catch (Exception e) { return null; }
    }

    private static String ngayVn(String iso) {
        LocalDate d = ngay(iso);
        return d == null ? String.valueOf(iso) : NGAY.format(d);
    }

    /** HH:mm (chap nhan H:mm khi {@code nguoiNhap}) hoac HH:mm:ss tu API. */
    private static LocalTime gio(String s, boolean nguoiNhap) {
        if (s == null) return null;
        String t = s.trim();
        if (nguoiNhap && !t.matches("\\d{1,2}:\\d{2}")) return null;
        try { return LocalTime.parse(t.length() == 4 ? "0" + t : t).withSecond(0); } catch (Exception e) { return null; }
    }

    private static String gio(String isoInstant) {
        try { return GIO.format(Instant.parse(isoInstant)); } catch (Exception e) { return isoInstant; }
    }

    private static String hhmm(String t) {
        return t.length() >= 5 ? t.substring(0, 5) : t;
    }
}
