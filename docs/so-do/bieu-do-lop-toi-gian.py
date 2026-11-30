"""Biểu đồ lớp tối giản: 23 lớp chính, mỗi lớp chỉ giữ thuộc tính/phương thức tiêu biểu.
Dùng chung dữ liệu với bieu-do-lop.py; enum vẫn có trong XMI nhưng không vẽ trên hình xem trước.

Chạy:  python3 docs/so-do/bieu-do-lop-toi-gian.py  ->  bieu-do-lop-toi-gian.xmi, .svg, .png
"""
import importlib.util, subprocess
from pathlib import Path

HERE = Path(__file__).resolve().parent
spec = importlib.util.spec_from_file_location("bdl", HERE / "bieu-do-lop.py")
m = importlib.util.module_from_spec(spec)
spec.loader.exec_module(m)

# lớp -> (thuộc tính giữ lại, phương thức giữ lại)  — tên khớp với bieu-do-lop.py
KEEP = {
    "AppUser": (["username", "fullName", "email", "roles"], ["register", "login", "logout"]),
    "Apartment": (["code", "block", "floor", "status"], ["create", "update"]),
    "Resident": (["fullName", "phone", "idCard", "status"], ["create", "ocrCccd", "dangKyKhuonMat"]),
    "Household": (["moveInDate", "status"], ["create"]),
    "HouseholdMember": (["fullName", "head", "relation"], []),
    "ResidentVehicle": (["vehicleType", "licensePlate", "status"], ["register", "approve"]),
    "Visitor": (["fullName", "plateNumber", "validFrom", "validTo", "status"], ["register", "decide", "checkIn"]),
    "Parcel": (["quantity", "status", "receivedAt"], ["create", "handOver"]),
    "ResidentServiceRequest": (["title", "category", "status"], ["create", "assign", "rate"]),
    "Facility": (["name", "openTime", "closeTime"], ["create"]),
    "FacilityBooking": (["bookingDate", "startTime", "endTime", "status"], ["book", "cancel"]),
    "Emergency": (["type", "status"], ["raise", "resolve"]),
    "Invoice": (["code", "period", "totalAmount", "status"], ["generate", "renderPdf"]),
    "InvoiceItem": (["name", "amount"], []),
    "Payment": (["amount", "method", "status", "paidAt"], ["startMoMo", "handleIpn"]),
    "Gate": (["ma", "ten"], ["moTuDong"]),
    "AccessEvent": (["subjectType", "accessMethod", "direction", "decision", "occurredAt"],
                    ["scan", "verifyResident", "verifyVehicle"]),
    "SecurityAlert": (["loai", "mucDo", "soLan", "trangThai"], ["gopHoacTao", "xuLy"]),
    "KhuVuc": (["ten", "moTa"], []),
    "CaTruc": (["ten", "gioBatDau", "gioKetThuc"], []),
    "PhanCong": (["ngay"], []),
    "Conversation": (["title", "messageCount"], ["chat"]),
    "Message": (["role", "content"], []),
}


def pick(items, names, key):
    by = {key(x): x for x in items}
    return [by[n] for n in names]


m.G = {g: {c: (pick(a, KEEP[c][0], lambda x: x.split(": ")[0]), pick(o, KEEP[c][1], lambda x: x.split("(")[0]))
           for c, (a, o) in grp.items() if c in KEEP} for g, grp in m.G.items()}
m.G = {g: grp for g, grp in m.G.items() if grp}
m.CLASSES = {c: v for grp in m.G.values() for c, v in grp.items()}
m.GROUP_OF = {c: g for g, grp in m.G.items() for c in grp}
m.R = [r for r in m.R if r[0] in KEEP and r[2] in KEEP]
m.USES = list(dict.fromkeys((c, a.split(": ")[1].split("[")[0]) for c, (attrs, _) in m.CLASSES.items()
                            for a in attrs if a.split(": ")[1].split("[")[0] in m.E))
m.ENUM_OWNER = {}
for c, en in m.USES:
    m.ENUM_OWNER.setdefault(en, m.GROUP_OF[c])
m.E = {en: v for en, v in m.E.items() if en in m.ENUM_OWNER}

assert set(KEEP) == set(m.CLASSES)
lonely = set(KEEP) - {r[0] for r in m.R} - {r[2] for r in m.R}
assert not lonely, lonely

(HERE / "bieu-do-lop-toi-gian.xmi").write_text(m.xmi())
enums = m.ENUM_OWNER
m.ENUM_OWNER = {}  # hình xem trước: không vẽ hộp enum
src = m.dot().replace("Biểu đồ lớp — ", "Biểu đồ lớp (tối giản) — ")
for fmt in ("svg", "png"):
    extra = ["-Gdpi=120"] if fmt == "png" else []
    subprocess.run(["fdp", "-Gsplines=true", "-Gsep=+40", f"-T{fmt}", *extra, "-o",
                    str(HERE / f"bieu-do-lop-toi-gian.{fmt}")], input=src, text=True, check=True)
print(f"ok: {len(m.CLASSES)} lớp, {len(enums)} enum (chỉ trong XMI), {len(m.R)} quan hệ")
