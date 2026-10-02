# Kiểm soát ra vào chia tab + tab Khách thăm (lát 2)

**Ngày:** 2026-10-02
**Repo:** `frontend/` (repo git riêng)
**Kế thừa:** `2026-10-02-khach-tham-hop-nhat-design.md` — đây là lát 2 của spec đó, cộng việc chia trang
bảo vệ thành tab. Backend lát 1 (nhánh `feat/khach-tham-hop-nhat`) là điều kiện chạy.

---

## 1. Vấn đề

`/security` (`SecurityOperationsPage.tsx`, 314 dòng) dồn sáu khối vào một trang dọc: thẻ số liệu, Giao
hàng tại chốt, Tra cứu nhanh, Ghi nhận kiểm tra, Ghi nhận sự cố, Lịch sử ra/vào. Màn hình dài, mỗi lần
làm mới gọi bốn API dù bảo vệ chỉ nhìn một khối. Backend lát 1 đã có luồng khách mới nhưng chưa có giao
diện nào gọi tới.

## 2. Quyết định đã chốt

1. Chia thành 6 tab, **mỗi tab một route con** (F5 / gửi link mở đúng tab).
2. Làm luôn tab **Khách thăm** (lát 2) trong đợt này.
3. Sidebar: mục "Kiểm soát ra vào" bấm vào thì **xổ nhóm + mở tab Tổng quan**; bấm lại thì thu; đang ở
   `/security/*` thì nhóm tự mở, tab hiện tại sáng; mũi tên ▸/▾. Các mục khác giữ phẳng.
4. Giữ nguyên lựa chọn "Khách thăm" (hệ cũ) trong tab Tra cứu đến lát 4 — màn cư dân vẫn đăng ký qua hệ
   cũ cho tới lát 3.

## 3. Cấu trúc

```
/security            SecurityLayout   tiêu đề, "Tự cập nhật 30 giây", nút Làm mới, dải thông báo
  index              TongQuanTab      5 thẻ số liệu + sự cố đang mở + shipper đang chờ
  khach              KhachTab         mục 4
  giao-hang          GiaoHangTab      khối "Giao hàng tại chốt" chuyển nguyên trạng
  tra-cuu            TraCuuTab        "Tra cứu nhanh" + "Ghi nhận kiểm tra" (giữ liên kết tra cứu → form)
  su-co              SuCoTab          form + danh sách sự cố
  lich-su            LichSuTab        bảng lịch sử ra/vào
```

- File: `src/pages/security/` — `SecurityLayout.tsx`, sáu file tab, `shared.tsx` (helper dùng chung:
  `Stat`, `timeText`, `statusText`, …). Xóa `SecurityOperationsPage.tsx` sau khi chuyển hết.
- Dữ liệu: **mỗi tab tự lấy dữ liệu của mình**. Layout phát tín hiệu làm mới (nút + mỗi 30 giây khi bật)
  xuống tab qua `useOutletContext<{ refreshKey: number; notify(msg, kind) }>()`.
- Hành vi các khối chuyển sang tab **không đổi** (cùng API, cùng thông điệp).
- Quyền: `canSee` khớp theo **tiền tố dài nhất** trong `ROUTE_ROLES` — `/security/khach` kế thừa
  `/security`; đường dẫn không khớp tiền tố nào vẫn theo luật cũ. Không còn route con nào rơi vào nhánh
  "ai cũng xem được".
- Route `/security` trong `App.tsx` thành route cha có `<Outlet/>` và sáu route con, bọc `RequireRole`.

## 4. Tab Khách thăm

Thứ tự từ trên xuống:

1. **Quét mã** — nút *Mở camera* (đọc QR bằng `jsqr` trên khung hình video; mở camera theo cách
   `QuetMatPage`), **ô gõ mã luôn hiện**, chọn chiều **Vào / Ra**. Gọi `POST /access/security/gate/scan`
   `{code, direction, gate: "CONG_CHINH"}`.
2. **Kết quả** to, có chữ + biểu tượng (không chỉ màu): ✅ **CHO VÀO** — tên, căn; ⛔ **TỪ CHỐI** — lý do.
   Lý do API (không dấu) dịch qua bảng:

   | API | Hiển thị |
   |---|---|
   | `thieu ma` | Chưa nhập mã |
   | `khong tim thay ma` | Không tìm thấy mã |
   | `luot tham da bi huy` | Lượt thăm đã bị hủy |
   | `chua duoc duyet` | Chưa được duyệt |
   | `luot tham da bi tu choi` | Lượt thăm đã bị từ chối |
   | `chua toi gio hen` | Chưa tới giờ hẹn |
   | `ma da het han` | Mã đã hết hạn |
   | `ma da duoc su dung` | Mã đã được dùng để vào |
   | `chua co luot vao` | Khách chưa có lượt vào |
   | `da ghi ra roi` | Khách đã được ghi ra |

   Lý do lạ hiển thị nguyên văn.
3. **Tạo khách vãng lai** — họ tên (bắt buộc), SĐT, căn (bắt buộc), biển số, giờ hết hạn (mặc định 23:59
   hôm nay). `POST /residence/visitors` với `validFrom = now`.
4. **Đang chờ cư dân xác nhận** — `GET /residence/visitors?createdBy=BAO_VE&from=<đầu ngày>&to=<cuối ngày>`,
   lọc phía client các lượt `CHO_DUYET`, `HIEU_LUC` chưa vào, `TU_CHOI` trong hôm nay. Polling 5 giây khi tab
   đang mở.
   - `CHO_DUYET`: **Đã xác nhận qua điện thoại** (bắt buộc ghi chú → `PATCH /decision {decision: DUYET, note}`),
     **Từ chối hộ** (bắt buộc lý do → `{decision: TU_CHOI, reason, note}`), **Hủy** (`PATCH /huy`).
   - `HIEU_LUC`: nhãn "Cư dân đã đồng ý" / "Đã xác nhận qua điện thoại" theo `approvalMethod`, nút **Cho vào**
     (quét IN bằng `code`). Sau khi vào, lượt rời danh sách này (đã nằm trong "Đang trong tòa").
   - `TU_CHOI`: hiện lý do, nút **Ẩn**.
   - 409 → "Lượt đã được xử lý", tải lại.
5. **Khách đăng ký hôm nay** — `GET /residence/visitors?createdBy=CU_DAN&status=HIEU_LUC&from=…&to=…`, chỉ xem.
6. **Đang trong tòa** — `GET /access/security/gate/inside`; mỗi dòng nút **Ghi ra** (quét OUT); lượt
   `overdue` có nhãn ⚠ "Quá giờ, chưa ra".

API frontend: `src/api/visitors.ts` (mới: `create`, `list`, `decide`, `cancel`); `src/api/access.ts` thêm
`gateScan`, `gateInside`. Danh sách phân trang đọc `.items`.

"Lượt HIEU_LUC chưa vào" ở mục 4 suy ra bằng cách đối chiếu `code` với danh sách "Đang trong tòa" và với
kết quả quét gần nhất trong phiên — không thêm endpoint.

## 5. Kiểm chứng

- `npm run build`, `npm run lint` sạch (frontend không có test runner).
- Lái trình duyệt thật (`ui.mjs` của skill run): đăng nhập `test.security`, chụp sidebar xổ và từng tab.
- Luồng giao diện: tạo khách vãng lai → *Đã xác nhận qua điện thoại* → *Cho vào* → khách ở "Đang trong
  tòa" → *Ghi ra*.
- `cudan.a1` không thấy nhóm menu và vào `/security/khach` bị chặn.
- Các tab chuyển nguyên trạng (Giao hàng, Tra cứu, Sự cố, Lịch sử) còn chạy: lập phiếu giao hàng, tra
  cứu cư dân, tạo sự cố.

## 6. Ngoài phạm vi

- Màn cư dân / quản lý dùng hệ mới (lát 3); gỡ hệ cũ (lát 4).
- Menu con cho các nhóm khác.
- Âm thanh / rung khi quét.
