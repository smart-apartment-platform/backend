"""Sơ đồ phân cấp chức năng (theo mẫu): Trang chủ -> Đăng nhập -> vai trò -> trang -> nhóm -> chức năng.
Chức năng lấy từ route frontend (App.tsx) và use case tổng quát.

Chạy:  python3 docs/so-do/phan-cap-chuc-nang.py  ->  phan-cap-chuc-nang.svg, .png (rsvg-convert), .drawio
"""
import subprocess
from pathlib import Path
from xml.sax.saxutils import escape, quoteattr

HERE = Path(__file__).resolve().parent

TREE = [  # (vai trò, trang, [(nhóm, [chức năng])])
    ("Cư dân\n(RESIDENT)", "Trang cư dân", [
        ("Hồ sơ\nvà căn hộ", ["Cập nhật hồ sơ, đổi mật khẩu", "Xác thực CCCD, đăng ký khuôn mặt",
                              "Xem thông tin căn hộ đang ở"]),
        ("Hộ gia đình\nvà phương tiện", ["Quản lý thành viên hộ gia đình", "Mời thành viên bằng mã mời",
                                         "Đăng ký phương tiện"]),
        ("Khách\nvà bưu kiện", ["Đăng ký, hủy đăng ký khách thăm", "Theo dõi và yêu cầu nhận bưu kiện"]),
        ("Tiện ích\nvà phản ánh", ["Đặt lịch sử dụng tiện ích", "Gửi phản ánh, đánh giá kết quả",
                                   "Xem thông báo, lịch bảo trì"]),
        ("Phí\nvà thanh toán", ["Xem hóa đơn phí hằng tháng", "Thanh toán hóa đơn qua MoMo",
                                "Tải hóa đơn PDF"]),
        ("An toàn\nvà trợ lý", ["Gửi báo động khẩn cấp SOS", "Trò chuyện với trợ lý AI"]),
    ]),
    ("Bảo vệ\n(SECURITY)", "Trang an ninh", [
        ("Kiểm soát\nra vào", ["Quét khuôn mặt cư dân tại cổng", "Quét QR, tiếp nhận khách vãng lai",
                               "Tra cứu biển số và cư dân", "Mở cửa thủ công, xem lịch sử ra vào"]),
        ("Cảnh báo\nvà sự cố", ["Xử lý cảnh báo an ninh", "Chuyển cảnh báo thành sự cố",
                                "Tiếp nhận, xử lý khẩn cấp SOS"]),
        ("Bưu kiện", ["Nhận bưu kiện và bàn giao cư dân"]),
        ("Tuần tra", ["Kiểm tra điểm tuần tra theo ca", "Bàn giao ca trực"]),
    ]),
    ("Ban quản lý\n(MANAGER)", "Trang quản lý", [
        ("Tổng quan", ["Xem dashboard thống kê vận hành"]),
        ("Cư trú", ["Quản lý căn hộ, nhập/xuất Excel", "Quản lý cư dân và hộ gia đình",
                    "Quản lý hợp đồng thuê"]),
        ("Phê duyệt", ["Duyệt phương tiện, khách thăm", "Duyệt đặt tiện ích",
                       "Duyệt yêu cầu đổi thông tin cư dân"]),
        ("Vận hành", ["Phân công xử lý phản ánh", "Quản lý tiện ích chung cư",
                      "Gửi thông báo, lên lịch bảo trì"]),
        ("Phí\nvà hóa đơn", ["Cấu hình loại phí, đơn giá", "Sinh hóa đơn theo kỳ",
                             "Ghi nhận thanh toán thủ công", "Xem báo cáo doanh thu"]),
        ("An ninh\nvà tuần tra", ["Quản lý camera an ninh", "Thiết lập khu vực, ca trực, phân công",
                                  "Xem báo cáo tuần tra"]),
    ]),
    ("Quản trị viên\n(ADMIN)", "Trang quản trị", [
        ("Tài khoản\nvà phân quyền", ["Tạo, cập nhật và khóa tài khoản", "Phân quyền chi tiết theo chức năng",
                                      "Cấu hình hạn mức dùng trợ lý AI"]),
        ("Trợ lý AI", ["Quản lý kho tri thức AI", "Xem lịch sử hội thoại", "Thống kê sử dụng trợ lý AI"]),
        ("Giám sát\nhệ thống", ["Xem dashboard quản trị", "Xem nhật ký hệ thống"]),
    ]),
]

# ---------------- bố cục ----------------
FONT = "Arial, Helvetica, sans-serif"
LEAF_W, LEAF_H, LEAF_GAP, GROUP_GAP, ROLE_GAP = 300, 30, 8, 22, 46
COL = {"home": 30, "login": 200, "role": 390, "page": 560, "group": 760, "leaf": 990}
W_ = {"home": 120, "login": 130, "role": 140, "page": 150, "group": 150}
H_ = {"home": 44, "login": 44, "role": 54, "page": 40, "group": 50}

boxes, edges = [], []  # box: (id, x, y, w, h, text, size)  edge: (src, [dst...], bus_x)


def box(bid, kind, cy, text, w=None, h=None, size=16, x=None):
    w, h = w or W_[kind], h or H_[kind]
    boxes.append((bid, x if x is not None else COL[kind], cy - h / 2, w, h, text, size))
    return bid


y, role_ids = 70, []
for ri, (role, page, groups) in enumerate(TREE):
    g_ids, g_ys = [], []
    for gi, (grp, leaves) in enumerate(groups):
        l_ids, l_ys = [], []
        for li, leaf in enumerate(leaves):
            cy = y + LEAF_H / 2
            l_ids.append(box(f"l{ri}_{gi}_{li}", "leaf", cy, leaf, LEAF_W, LEAF_H, 14, COL["leaf"]))
            l_ys.append(cy)
            y += LEAF_H + LEAF_GAP
        y += GROUP_GAP - LEAF_GAP
        gy = (l_ys[0] + l_ys[-1]) / 2
        g_ids.append(box(f"g{ri}_{gi}", "group", gy, grp))
        g_ys.append(gy)
        edges.append((g_ids[-1], l_ids))
    y += ROLE_GAP - GROUP_GAP
    ry = (g_ys[0] + g_ys[-1]) / 2
    pid = box(f"p{ri}", "page", ry, page)
    edges.append((pid, g_ids))
    role_ids.append(box(f"r{ri}", "role", ry, role, size=17))
    edges.append((role_ids[-1], [pid]))
H = y + 30
ys = {b[0]: b[2] + b[4] / 2 for b in boxes}
mid = (ys[role_ids[0]] + ys[role_ids[-1]]) / 2
box("login", "login", mid, "Đăng nhập", size=17)
box("home", "home", mid, "Trang chủ", size=17)
box("reg", "login", mid - 95, "Đăng ký", size=16)
box("forgot", "login", mid + 95, "Quên mật khẩu", size=15)
edges.append(("home", ["login"]))
edges.append(("login", role_ids))
W = COL["leaf"] + LEAF_W + 30
B = {b[0]: b for b in boxes}
ys = {b[0]: b[2] + b[4] / 2 for b in boxes}


def right(b):
    return b[1] + b[3], b[2] + b[4] / 2


def left(b):
    return b[1], b[2] + b[4] / 2


# ---------------- SVG ----------------
def svg():
    o = [f'<svg xmlns="http://www.w3.org/2000/svg" width="{W}" height="{H:.0f}" viewBox="0 0 {W} {H:.0f}" font-family="{FONT}">',
         f'<rect width="{W}" height="{H:.0f}" fill="#fff"/>',
         '<defs><marker id="a" markerWidth="10" markerHeight="10" refX="9" refY="5" orient="auto">'
         '<path d="M0,1 L9,5 L0,9 z" fill="#000"/></marker></defs>']
    line = 'stroke="#000" stroke-width="1.6" fill="none"'
    for src, dsts in edges:
        sx, sy = right(B[src])
        if len(dsts) == 1 and abs(ys[dsts[0]] - sy) < 1:
            dx, dy = left(B[dsts[0]])
            o.append(f'<line x1="{sx}" y1="{sy}" x2="{dx - 1}" y2="{dy}" {line} marker-end="url(#a)"/>')
            continue
        bus = sx + (left(B[dsts[0]])[0] - sx) / 2
        top, bot = min(ys[d] for d in dsts + [src]), max(ys[d] for d in dsts + [src])
        o.append(f'<line x1="{sx}" y1="{sy}" x2="{bus}" y2="{sy}" {line}/>')
        o.append(f'<line x1="{bus}" y1="{top}" x2="{bus}" y2="{bot}" {line}/>')
        for d in dsts:
            dx, dy = left(B[d])
            o.append(f'<line x1="{bus}" y1="{dy}" x2="{dx - 1}" y2="{dy}" {line} marker-end="url(#a)"/>')
    lx, ly = B["login"][1] + B["login"][3] / 2, B["login"][2]
    o.append(f'<line x1="{lx}" y1="{ly}" x2="{lx}" y2="{B["reg"][2] + B["reg"][4] + 1}" {line} marker-end="url(#a)"/>')
    o.append(f'<line x1="{lx}" y1="{ly + B["login"][4]}" x2="{lx}" y2="{B["forgot"][2] - 1}" {line} marker-end="url(#a)"/>')
    for bid, x, y_, w, h, text, size in boxes:
        o.append(f'<rect x="{x}" y="{y_:.1f}" width="{w}" height="{h}" rx="8" fill="#fff" stroke="#000" stroke-width="1.6"/>')
        lines = text.split("\n")
        for k, t in enumerate(lines):
            ty = y_ + h / 2 + (k - (len(lines) - 1) / 2) * (size + 3) + size * 0.35
            o.append(f'<text x="{x + w / 2}" y="{ty:.1f}" font-size="{size}" text-anchor="middle">{escape(t)}</text>')
    o.append("</svg>")
    return "\n".join(o)


# ---------------- draw.io ----------------
def drawio():
    c = ['<mxfile><diagram name="Phân cấp chức năng"><mxGraphModel dx="1600" dy="1200" grid="0" page="0"><root>',
         '<mxCell id="0"/><mxCell id="1" parent="0"/>']
    for bid, x, y_, w, h, text, size in boxes:
        c.append(f'<mxCell id="{bid}" value={quoteattr(text.replace(chr(10), "<br>"))} vertex="1" parent="1" '
                 f'style="rounded=1;arcSize=18;whiteSpace=wrap;html=1;fontSize={size};strokeWidth=1.6;">'
                 f'<mxGeometry x="{x}" y="{y_:.1f}" width="{w}" height="{h}" as="geometry"/></mxCell>')
    k = 0
    style = "edgeStyle=orthogonalEdgeStyle;rounded=0;html=1;endArrow=block;endFill=1;strokeWidth=1.6;"
    for src, dsts in edges:
        for d in dsts:
            k += 1
            c.append(f'<mxCell id="e{k}" edge="1" parent="1" source="{src}" target="{d}" '
                     f'style="{style}exitX=1;exitY=0.5;entryX=0;entryY=0.5;"><mxGeometry relative="1" as="geometry"/></mxCell>')
    for d, ex, en in (("reg", "exitY=0", "entryY=1"), ("forgot", "exitY=1", "entryY=0")):
        k += 1
        c.append(f'<mxCell id="e{k}" edge="1" parent="1" source="login" target="{d}" '
                 f'style="{style}exitX=0.5;{ex};entryX=0.5;{en};"><mxGeometry relative="1" as="geometry"/></mxCell>')
    c.append("</root></mxGraphModel></diagram></mxfile>")
    return "\n".join(c)


if __name__ == "__main__":
    (HERE / "phan-cap-chuc-nang.svg").write_text(svg())
    (HERE / "phan-cap-chuc-nang.drawio").write_text(drawio())
    subprocess.run(["rsvg-convert", "-z", "2", "-o", str(HERE / "phan-cap-chuc-nang.png"),
                    str(HERE / "phan-cap-chuc-nang.svg")], check=True)
    n = sum(len(l) for _, _, g in TREE for _, l in g)
    print(f"ok: {len(TREE)} vai trò, {sum(len(g) for *_, g in TREE)} nhóm, {n} chức năng, cao {H:.0f}px")
