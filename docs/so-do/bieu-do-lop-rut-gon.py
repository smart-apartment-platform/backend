"""Biểu đồ lớp rút gọn: chỉ giữ các lớp nghiệp vụ chính, dùng chung dữ liệu với bieu-do-lop.py.
Bỏ lớp phụ (token, quyền lẻ, lịch sử, đính kèm, thiết bị, tri thức AI…); quan hệ/enum tự lọc theo lớp còn lại.

Chạy:  python3 docs/so-do/bieu-do-lop-rut-gon.py  ->  bieu-do-lop-rut-gon.xmi, .svg, .png
"""
import importlib.util, json, re, subprocess
from pathlib import Path

HERE = Path(__file__).resolve().parent
spec = importlib.util.spec_from_file_location("bdl", HERE / "bieu-do-lop.py")
m = importlib.util.module_from_spec(spec)
spec.loader.exec_module(m)

KEEP = {
    "AppUser",
    "Apartment", "Resident", "Household", "HouseholdMember", "ResidentVehicle",
    "Visitor", "Parcel", "ResidentServiceRequest", "Facility", "FacilityBooking", "Emergency",
    "Invoice", "InvoiceItem", "Payment",
    "Gate", "AccessEvent", "SecurityAlert",
    "KhuVuc", "CaTruc", "PhanCong",
    "Conversation", "Message",
}

m.G = {g: {c: v for c, v in grp.items() if c in KEEP} for g, grp in m.G.items()}
m.G = {g: grp for g, grp in m.G.items() if grp}
m.CLASSES = {c: v for grp in m.G.values() for c, v in grp.items()}
m.GROUP_OF = {c: g for g, grp in m.G.items() for c in grp}
m.R = [r for r in m.R if r[0] in KEEP and r[2] in KEEP]
m.USES = [(c, en) for c, en in m.USES if c in KEEP]
m.ENUM_OWNER = {}
for c, en in m.USES:
    m.ENUM_OWNER.setdefault(en, m.GROUP_OF[c])
m.E = {en: v for en, v in m.E.items() if en in m.ENUM_OWNER}

assert KEEP == set(m.CLASSES), KEEP ^ set(m.CLASSES)
lonely = KEEP - {r[0] for r in m.R} - {r[2] for r in m.R}
assert not lonely, lonely

(HERE / "bieu-do-lop-rut-gon.xmi").write_text(m.xmi().replace("Biểu đồ lớp\"", "Biểu đồ lớp (rút gọn)\""))
# bản cho ERD: kiểu thuộc tính đổi sang kiểu ánh xạ được thành cột
(HERE / "bieu-do-lop-rut-gon-orm.xmi").write_text(m.xmi(orm=True).replace("Biểu đồ lớp\"", "Biểu đồ lớp (rút gọn, ORM)\""))

# ---------- Bố cục cố định cho gọn: nhóm xếp 2 hàng, lớp trong nhóm xếp theo hàng ----------
GROUP_ROWS = [  # mỗi hàng: danh sách nhóm (khóa con của tên nhóm)
    ["Kiểm soát ra vào", "Tiện ích cư dân", "Cư trú"],
    ["Tuần tra", "Trợ lý AI", "Danh tính", "Phí & thanh toán"],
]
NODE_ROWS = {  # nhóm -> các hàng lớp/enum bên trong
    "Kiểm soát ra vào": [["AccessEvent", "Gate"], ["SecurityAlert", "AccessDecision"], ["AlertStatus"]],
    "Tiện ích cư dân": [["Visitor", "Parcel", "ResidentServiceRequest"], ["Emergency", "Facility", "FacilityBooking"],
                        ["VisitorStatus", "ParcelStatus", "RequestStatus", "EmergencyType", "EmergencyStatus", "BookingStatus"]],
    "Cư trú": [["Household", "HouseholdMember"], ["Resident", "Apartment"], ["ResidentVehicle", "HouseholdStatus"],
               ["ResidentStatus", "ApartmentStatus", "ApprovalStatus"]],
    "Tuần tra": [["KhuVuc", "CaTruc"], ["PhanCong"]],
    "Trợ lý AI": [["Conversation"], ["Message"]],
    "Danh tính": [["AppUser", "Role"]],
    "Phí & thanh toán": [["Invoice", "InvoiceItem"], ["Payment", "InvoiceStatus", "PaymentStatus"]],
}
GX, GY, PAD, LABEL, GGAP = 40, 45, 25, 35, 70  # điểm (pt)

src = m.dot()
sizes = {o["name"]: (float(o["width"]) * 72, float(o["height"]) * 72)
         for o in json.loads(subprocess.run(["dot", "-Tjson"], input=src, text=True, capture_output=True).stdout)["objects"]
         if "nodes" not in o}
full = {k: next(g for g in m.G if k in g) for k in NODE_ROWS}
placed = set(n for rows in NODE_ROWS.values() for r in rows for n in r)
assert placed == set(sizes), placed ^ set(sizes)


def group_size(k):
    rows = NODE_ROWS[k]
    w = max(sum(sizes[n][0] for n in r) + GX * (len(r) - 1) for r in rows)
    h = sum(max(sizes[n][1] for n in r) for r in rows) + GY * (len(rows) - 1)
    return w + 2 * PAD, h + 2 * PAD + LABEL


pos, bbs, y = {}, {}, 0
row_w = [sum(group_size(k)[0] for k in r) + GGAP * (len(r) - 1) for r in GROUP_ROWS]
for r in GROUP_ROWS:
    x = (max(row_w) - row_w[GROUP_ROWS.index(r)]) / 2
    rh = max(group_size(k)[1] for k in r)
    for k in r:
        gw, gh = group_size(k)
        bbs[k] = (x, y, x + gw, y + gh)
        ny = y + PAD + LABEL
        for nr in NODE_ROWS[k]:
            nh = max(sizes[n][1] for n in nr)
            used = sum(sizes[n][0] for n in nr) + GX * (len(nr) - 1)
            nx = x + PAD + (gw - 2 * PAD - used) / 2
            for n in nr:
                w, h = sizes[n]
                pos[n] = (nx + w / 2, ny + h / 2)
                nx += w + GX
            ny += nh + GY
        x += gw + GGAP
    y += rh + GGAP
H = y


def fy(v):
    return H - v


out = []
for line in src.splitlines():
    mm = re.match(r'\s*"([^"]+)" \[label=', line)
    if mm:
        n = mm.group(1)
        line = line.replace("[label=", f'[pos="{pos[n][0]:.1f},{fy(pos[n][1]):.1f}!", label=', 1)
    mc = re.match(r'subgraph cluster_(\d+) \{ label="([^"]+)";', line)
    if mc:
        k = next(k for k in NODE_ROWS if k in mc.group(2))
        x0, y0, x1, y1 = bbs[k]
        line = line.replace("; fontsize", f'; bb="{x0:.1f},{fy(y1):.1f},{x1:.1f},{fy(y0):.1f}"; fontsize', 1)
    out.append(line)
src = "\n".join(out).replace("Biểu đồ lớp — ", "Biểu đồ lớp (các lớp chính) — ")
src = re.sub(r'.*style=invis.*\n', "", src)
for fmt in ("svg", "png"):
    extra = ["-Gdpi=120"] if fmt == "png" else []
    subprocess.run(["neato", "-n2", "-Gsplines=true", f"-T{fmt}", *extra, "-o",
                    str(HERE / f"bieu-do-lop-rut-gon.{fmt}")], input=src, text=True, check=True)
print(f"ok: {len(m.CLASSES)} lớp, {len(m.E)} enum, {len(m.R)} quan hệ")
