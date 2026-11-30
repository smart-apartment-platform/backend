"""Sinh use case tổng quát: xuất .drawio (sửa được) và .svg (để render PNG)."""
import math, sys
from xml.sax.saxutils import escape

W, H = 2420, 1960
BOUND = (300, 90, 2110, 1860)  # x1,y1,x2,y2
TITLE = "Hệ Thống Quản Lý Chung Cư Thông Minh"

MAIN = (220, 62)
EXT = (150, 50)
LOGIN = (210, 92)

nodes = {}   # id -> dict(kind, x, y, label)
edges = []   # (kind, src, dst)


def actor(i, x, y, label):
    nodes[i] = dict(kind="actor", x=x, y=y, label=label)


def uc(i, x, y, label, kind="main"):
    nodes[i] = dict(kind=kind, x=x, y=y, label=label)


def ext(i, x, y, label, base):
    uc(i, x, y, label, "ext")
    edges.append(("extend", i, base))


def assoc(a, u):
    edges.append(("assoc", a, u))


# ---------- Actors ----------
actor("guest", 130, 190, "Khách vãng lai")
actor("res", 130, 650, "Cư dân")
actor("sec", 130, 1440, "Bảo vệ")
actor("mgr", 2290, 600, "Ban quản lý")
nodes["mgr"]["top"] = True
actor("adm", 2290, 1290, "Quản trị viên")

uc("login", 1200, 960, "Đăng nhập", "login")

# ---------- Khách vãng lai ----------
uc("g1", 500, 145, "Đăng ký tài khoản\n(bằng mã mời)")
uc("g2", 500, 225, "Quên mật khẩu")
for u in ("g1", "g2"):
    assoc("guest", u)

# ---------- Cư dân ----------
X = 520
res_uc = [
    ("r1", 330, "Quản lý thông tin\ncá nhân"),
    ("r2", 420, "Quản lý hộ gia đình"),
    ("r3", 500, "Đăng ký phương tiện"),
    ("r4", 580, "Đăng ký khách thăm"),
    ("r5", 660, "Nhận bưu kiện"),
    ("r6", 740, "Gửi phản ánh"),
    ("r7", 820, "Đặt tiện ích"),
    ("r8", 900, "Xem thông báo"),
    ("r9", 990, "Thanh toán hóa đơn"),
    ("r10", 1080, "Gửi khẩn cấp SOS"),
]
for i, y, t in res_uc:
    uc(i, X, y, t)
    assoc("res", i)
ext("r1a", 770, 245, "Đổi mật khẩu", "r1")
ext("r1b", 930, 285, "Đăng ký\nkhuôn mặt", "r1")
ext("r1c", 790, 335, "Xác thực CCCD", "r1")
ext("r2a", 800, 415, "Mời thành viên\n(mã mời)", "r2")
ext("r4a", 790, 560, "Hủy đăng ký\nkhách", "r4")
ext("r6a", 780, 720, "Đánh giá\nkết quả xử lý", "r6")
ext("r9a", 790, 1010, "Thanh toán\nMoMo", "r9")
ext("r9b", 800, 1080, "Tải hóa đơn PDF", "r9")

# ---------- Bảo vệ ----------
sec_uc = [
    ("s6", 1210, "Tuần tra ca trực"),
    ("s5", 1295, "Xử lý khẩn cấp SOS"),
    ("s4", 1380, "Xử lý cảnh báo\n& sự cố an ninh"),
    ("s3", 1465, "Quản lý bưu kiện"),
    ("s2", 1545, "Tiếp nhận khách\nvãng lai"),
    ("s1", 1650, "Kiểm soát ra vào"),
]
for i, y, t in sec_uc:
    uc(i, X, y, t)
    assoc("sec", i)
ext("s6a", 790, 1180, "Bàn giao ca", "s6")
ext("s4a", 800, 1365, "Chuyển thành\nsự cố", "s4")
ext("s1a", 470, 1775, "Quét khuôn mặt", "s1")
ext("s1b", 650, 1790, "Quét QR khách", "s1")
ext("s1c", 820, 1730, "Tra cứu biển số", "s1")
ext("s1d", 820, 1640, "Mở cửa thủ công", "s1")

# ---------- Ban quản lý ----------
X = 1890
mgr_uc = [
    ("m1", 185, "Quản lý cư trú\n(căn hộ, cư dân, hộ)"),
    ("m2", 345, "Phê duyệt yêu cầu"),
    ("m3", 470, "Xử lý phản ánh"),
    ("m4", 550, "Quản lý tiện ích"),
    ("m5", 630, "Quản lý thông báo\n& lịch bảo trì"),
    ("m6", 750, "Quản lý phí\n& hóa đơn"),
    ("m7", 870, "Quản lý camera"),
    ("m8", 960, "Quản lý tuần tra"),
    ("m9", 1050, "Xem dashboard\nthống kê"),
]
for i, y, t in mgr_uc:
    uc(i, X, y, t)
    assoc("mgr", i)
ext("m1a", 1640, 130, "Quản lý hợp đồng\nthuê", "m1")
ext("m1b", 1470, 175, "Nhập dữ liệu\nExcel", "m1")
ext("m1c", 1630, 235, "Đăng ký tạm trú", "m1")
ext("m2a", 1640, 300, "Duyệt phương tiện", "m2")
ext("m2b", 1460, 320, "Duyệt khách thăm", "m2")
ext("m2c", 1460, 385, "Duyệt đặt tiện ích", "m2")
ext("m2d", 1640, 400, "Duyệt đổi thông tin\ncư dân", "m2")
ext("m3a", 1620, 475, "Phân công xử lý", "m3")
ext("m6a", 1640, 700, "Sinh hóa đơn\ntheo kỳ", "m6")
ext("m6b", 1470, 740, "Ghi nhận\nthanh toán", "m6")
ext("m6c", 1630, 805, "Xuất báo cáo\ndoanh thu", "m6")
ext("m8a", 1600, 930, "Phân công ca trực", "m8")
ext("m8b", 1610, 1000, "Báo cáo tuần tra", "m8")

# ---------- Quản trị viên ----------
adm_uc = [
    ("a1", 1210, "Quản lý tài khoản"),
    ("a2", 1310, "Quản lý kho\ntri thức AI"),
    ("a3", 1395, "Xem nhật ký\nhệ thống"),
    ("a4", 1480, "Thống kê\ntrợ lý AI"),
]
for i, y, t in adm_uc:
    uc(i, X, y, t)
    assoc("adm", i)
ext("a1a", 1630, 1170, "Phân quyền\nchi tiết", "a1")
ext("a1b", 1620, 1250, "Khóa tài khoản", "a1")
edges.append(("general", "adm", "mgr"))

# ---------- Dùng chung ----------
uc("ai1", 1200, 1760, "Trò chuyện\ntrợ lý AI")
ext("ai1a", 1460, 1700, "Xác nhận thao tác\ndo AI soạn", "ai1")
for a in ("res", "sec", "mgr"):
    assoc(a, "ai1")

# include: mọi use case chính của người đã đăng nhập
for i, n in list(nodes.items()):
    if n["kind"] == "main" and i not in ("g1", "g2"):
        edges.append(("include", i, "login"))


# =============== hình học ===============
def size(n):
    return {"main": MAIN, "ext": EXT, "login": LOGIN}.get(n["kind"], (40, 60))


def clip(n, dx, dy):
    """Điểm trên biên node theo hướng (dx,dy) tính từ tâm."""
    if n["kind"] == "actor":
        d = math.hypot(dx, dy) or 1
        return n["x"] + dx / d * 28, n["y"] - 12 + dy / d * 28
    a, b = size(n)[0] / 2, size(n)[1] / 2
    t = 1 / math.sqrt((dx / a) ** 2 + (dy / b) ** 2)
    return n["x"] + dx * t, n["y"] + dy * t


def endpoints(s, d):
    S, D = nodes[s], nodes[d]
    sy = S["y"] - 12 if S["kind"] == "actor" else S["y"]
    dy_ = D["y"] - 12 if D["kind"] == "actor" else D["y"]
    dx, dy = D["x"] - S["x"], dy_ - sy
    p1 = clip(S, dx, dy)
    p2 = clip(D, -dx, -dy)
    return p1, p2


ORANGE, ORANGE_S = "#F7962F", "#D9770F"
GREEN, GREEN_S = "#3BE33B", "#1FA81F"
FONT = "Arial, Helvetica, sans-serif"


def svg():
    o = [f'<svg xmlns="http://www.w3.org/2000/svg" width="{W}" height="{H}" viewBox="0 0 {W} {H}" font-family="{FONT}">',
         f'<rect width="{W}" height="{H}" fill="#fff"/>']
    x1, y1, x2, y2 = BOUND
    o.append(f'<rect x="{x1}" y="{y1}" width="{x2-x1}" height="{y2-y1}" fill="none" stroke="#000" stroke-width="1.6"/>')
    o.append(f'<text x="{W/2}" y="{y1-25}" font-size="30" text-anchor="middle">{escape(TITLE)}</text>')
    labels = []

    def arrow(p1, p2, closed=False):
        ang = math.atan2(p2[1] - p1[1], p2[0] - p1[0])
        L, sp = (20, 0.45) if closed else (13, 0.4)
        a = (p2[0] - L * math.cos(ang - sp), p2[1] - L * math.sin(ang - sp))
        b = (p2[0] - L * math.cos(ang + sp), p2[1] - L * math.sin(ang + sp))
        if closed:
            return f'<polygon points="{p2[0]:.1f},{p2[1]:.1f} {a[0]:.1f},{a[1]:.1f} {b[0]:.1f},{b[1]:.1f}" fill="#fff" stroke="#000" stroke-width="1.4"/>'
        return f'<polyline points="{a[0]:.1f},{a[1]:.1f} {p2[0]:.1f},{p2[1]:.1f} {b[0]:.1f},{b[1]:.1f}" fill="none" stroke="#000" stroke-width="1.3"/>'

    for kind, s, d in edges:
        p1, p2 = endpoints(s, d)
        dash = ' stroke-dasharray="6,5"' if kind in ("include", "extend") else ""
        o.append(f'<line x1="{p1[0]:.1f}" y1="{p1[1]:.1f}" x2="{p2[0]:.1f}" y2="{p2[1]:.1f}" stroke="#000" stroke-width="1.3"{dash}/>')
        if kind in ("include", "extend"):
            o.append(arrow(p1, p2))
            t = 0.5 if kind == "extend" else 0.62
            mx, my = p1[0] + (p2[0] - p1[0]) * t, p1[1] + (p2[1] - p1[1]) * t
            labels.append((mx, my, "<<include>>" if kind == "include" else "<<extend>>"))
        elif kind == "general":
            o.append(arrow(p1, p2, closed=True))
    for mx, my, t in labels:
        o.append(f'<rect x="{mx-40}" y="{my-9}" width="80" height="17" fill="#fff" opacity="0.85"/>'
                 f'<text x="{mx}" y="{my+4}" font-size="12" text-anchor="middle">{escape(t)}</text>')

    for i, n in nodes.items():
        x, y = n["x"], n["y"]
        lines = n["label"].split("\n")
        if n["kind"] == "actor":
            o.append(f'<g stroke="#000" stroke-width="1.6" fill="#fff">'
                     f'<circle cx="{x}" cy="{y-42}" r="10"/>'
                     f'<line x1="{x}" y1="{y-32}" x2="{x}" y2="{y+2}"/>'
                     f'<line x1="{x-18}" y1="{y-20}" x2="{x+18}" y2="{y-20}"/>'
                     f'<line x1="{x}" y1="{y+2}" x2="{x-15}" y2="{y+26}"/>'
                     f'<line x1="{x}" y1="{y+2}" x2="{x+15}" y2="{y+26}"/></g>')
            ty = y - 64 - (len(lines) - 1) * 18 if n.get("top") else y + 46
            for k, ln in enumerate(lines):
                o.append(f'<text x="{x}" y="{ty+k*18}" font-size="16" text-anchor="middle">{escape(ln)}</text>')
            continue
        w, h = size(n)
        fill, stroke = {"main": (ORANGE, ORANGE_S), "login": (GREEN, GREEN_S), "ext": ("#fff", "#000")}[n["kind"]]
        o.append(f'<ellipse cx="{x}" cy="{y}" rx="{w/2}" ry="{h/2}" fill="{fill}" stroke="{stroke}" stroke-width="1.4"/>')
        fs = {"main": 15, "login": 19, "ext": 12.5}[n["kind"]]
        col = "#fff" if n["kind"] == "main" else "#000"
        y0 = y - (len(lines) - 1) * fs * 0.6 + fs * 0.35
        for k, ln in enumerate(lines):
            o.append(f'<text x="{x}" y="{y0 + k*fs*1.2:.1f}" font-size="{fs}" text-anchor="middle" fill="{col}">{escape(ln)}</text>')
    o.append("</svg>")
    return "\n".join(o)


def drawio():
    cells = ['<mxCell id="0"/>', '<mxCell id="1" parent="0"/>']
    x1, y1, x2, y2 = BOUND
    cells.append(f'<mxCell id="title" value="{escape(TITLE)}" style="text;html=1;align=center;verticalAlign=middle;fontSize=22;" vertex="1" parent="1">'
                 f'<mxGeometry x="{x1}" y="{y1-55}" width="{x2-x1}" height="40" as="geometry"/></mxCell>')
    cells.append(f'<mxCell id="boundary" value="" style="rounded=0;whiteSpace=wrap;html=1;fillColor=none;" vertex="1" parent="1">'
                 f'<mxGeometry x="{x1}" y="{y1}" width="{x2-x1}" height="{y2-y1}" as="geometry"/></mxCell>')

    def val(t):
        return escape(t).replace("\n", "&lt;br&gt;")

    # cạnh trước để nằm dưới các hình
    for k, (kind, s, d) in enumerate(edges):
        style = {
            "assoc": "endArrow=none;html=1;",
            "include": "endArrow=open;dashed=1;html=1;endSize=10;fontSize=11;",
            "extend": "endArrow=open;dashed=1;html=1;endSize=10;fontSize=11;",
            "general": "endArrow=block;endFill=0;endSize=16;html=1;",
        }[kind]
        v = {"include": "&lt;&lt;include&gt;&gt;", "extend": "&lt;&lt;extend&gt;&gt;"}.get(kind, "")
        cells.append(f'<mxCell id="e{k}" value="{v}" style="{style}" edge="1" parent="1" source="{s}" target="{d}">'
                     f'<mxGeometry relative="1" as="geometry"/></mxCell>')
    for i, n in nodes.items():
        if n["kind"] == "actor":
            style = "shape=umlActor;verticalLabelPosition=bottom;verticalAlign=top;html=1;outlineConnect=0;fontSize=14;"
            if n.get("top"):
                style = style.replace("verticalLabelPosition=bottom;verticalAlign=top", "verticalLabelPosition=top;verticalAlign=bottom")
            w, h = 30, 60
            x, y = n["x"] - 15, n["y"] - 52
        else:
            w, h = size(n)
            style = {
                "main": f"ellipse;whiteSpace=wrap;html=1;fillColor={ORANGE};strokeColor={ORANGE_S};fontColor=#ffffff;fontSize=13;",
                "login": f"ellipse;whiteSpace=wrap;html=1;fillColor={GREEN};strokeColor={GREEN_S};fontSize=16;",
                "ext": "ellipse;whiteSpace=wrap;html=1;fillColor=#ffffff;fontSize=11;",
            }[n["kind"]]
            x, y = n["x"] - w / 2, n["y"] - h / 2
        cells.append(f'<mxCell id="{i}" value="{val(n["label"])}" style="{style}" vertex="1" parent="1">'
                     f'<mxGeometry x="{x:.0f}" y="{y:.0f}" width="{w}" height="{h}" as="geometry"/></mxCell>')
    return ('<mxfile host="app.diagrams.net"><diagram name="Use case tổng quát" id="uc">'
            f'<mxGraphModel dx="{W}" dy="{H}" grid="1" gridSize="10" page="1" pageWidth="{W}" pageHeight="{H}">'
            '<root>' + "".join(cells) + '</root></mxGraphModel></diagram></mxfile>')


out = sys.argv[1]
open(out + ".svg", "w").write(svg())
open(out + ".drawio", "w").write(drawio())
