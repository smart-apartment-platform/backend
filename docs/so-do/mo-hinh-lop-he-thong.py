"""Mô hình lớp toàn hệ thống, nhóm theo dịch vụ. Thuộc tính đọc thẳng từ entity trong backend/ nên luôn khớp code.

Chạy từ gốc repo hoặc thư mục này:  python3 docs/so-do/mo-hinh-lop-he-thong.py   (cần Graphviz `dot`)
Ra: mo-hinh-lop-he-thong.svg (chèn báo cáo, phóng không vỡ) và .png.
"""
import html, re, subprocess
from pathlib import Path

HERE = Path(__file__).resolve().parent
BE = HERE.parents[1] / "backend"

# ---------------- Nhóm: tiêu đề -> [(lớp, file java hoặc None)] ----------------
SVC = "{s}/src/main/java/vn/edu/srp/{p}/"
ID, RES, BIL, ACC, AG, COM = (SVC.format(s="identity-service", p="identity"), SVC.format(s="residence-service", p="residence"),
                              SVC.format(s="billing-service", p="billing"), SVC.format(s="access-service", p="access"),
                              SVC.format(s="agent-service", p="agent"), SVC.format(s="common-lib", p="common"))
GROUPS = [
    ("identity-service · Danh tính & phân quyền", "#EEF4FB", [
        ("AppUser", ID), ("UserPermission", ID), ("PasswordResetToken", ID)]),
    ("agent-service · Trợ lý AI", "#F3EEFA", [
        ("ConversationDoc", AG + "conversation/"), ("MessageDoc", AG + "conversation/"),
        ("knowledge_version", None), ("knowledge_chunk", None), ("quota_default", None)]),
    ("residence-service · Cư dân · Căn hộ · Hộ gia đình", "#EEF8EE", [
        ("Apartment", RES), ("Resident", RES), ("Household", RES), ("HouseholdMember", RES), ("HouseholdInvite", RES),
        ("Lease", RES), ("ResidentChangeRequest", RES), ("ResidentVehicle", RES)]),
    ("residence-service · Khách thăm · Đơn hàng · Yêu cầu · Tiện ích · Thông báo", "#EEF8EE", [
        ("Visitor", RES), ("Parcel", RES), ("ResidentServiceRequest", RES), ("ServiceRequestAttachment", RES),
        ("ServiceRequestHistory", RES), ("Facility", RES), ("FacilityBooking", RES), ("ResidentNotification", RES),
        ("NotificationRead", RES), ("MaintenanceSchedule", RES), ("Emergency", RES)]),
    ("billing-service · Phí · Hóa đơn · Thanh toán", "#FDF5E8", [
        ("FeeType", BIL), ("Invoice", BIL), ("InvoiceItem", BIL), ("Payment", BIL), ("PaymentIpnLog", BIL),
        ("ApartmentRead", BIL), ("ResidentRead", BIL)]),
    ("access-service · Kiểm soát ra vào · Cảnh báo", "#FBEFEF", [
        ("Gate", ACC), ("DoorDevice", ACC), ("GateCamera", ACC), ("SecurityCamera", ACC), ("AccessEvent", ACC),
        ("SecurityAlert", ACC), ("SecurityIncident", ACC), ("VisitorRead", ACC)]),
    ("access-service · Tuần tra", "#FBEFEF", [
        ("KhuVuc", ACC + "patrol/"), ("DiemKiemTra", ACC + "patrol/"), ("CaTruc", ACC + "patrol/"),
        ("PhanCong", ACC + "patrol/"), ("KetQuaKiemTra", ACC + "patrol/"), ("BanGiao", ACC + "patrol/")]),
    ("Hạ tầng & hỗ trợ (mỗi dịch vụ dùng riêng)", "#F2F2F2", [
        ("OutboxEvent", COM + "outbox/"), ("ProcessedEvent", RES), ("IdentityEventDlq", RES), ("IdempotencyKey", BIL)]),
]
READ_MODEL = {"ApartmentRead", "ResidentRead", "VisitorRead"}

# Bảng agent-service đọc ghi bằng JdbcTemplate, không có lớp entity: lấy từ migration V1, V2.
TABLES = {
    "knowledge_version": ["id : UUID", "file_name : String", "uploaded_by : String", "uploaded_at : Instant",
                          "chunk_count : int", "active : boolean"],
    "knowledge_chunk": ["id : UUID", "version_id : UUID", "heading_path : String", "content : String",
                        "embedding : vector(768)"],
    "quota_default": ["role_group : String", "per5_min : int", "daily_messages : int", "daily_tokens : int",
                      "updated_by : String", "updated_at : Instant"],
}

FIELD = re.compile(r"^\s*(?:@[\w.]+(?:\([^;]*?\))?\s+)*(?:private|protected)\s+(?:final\s+)?"
                   r"([\w.<>, ?\[\]]+?)\s+(\w+)\s*(?:=[^;]*)?;")


def fields(name, folder):
    """Thuộc tính lớp theo thứ tự khai báo; bỏ static, @Transient và lớp con lồng bên trong."""
    if folder is None:
        return TABLES[name]
    src = (BE / folder / f"{name}.java").read_text()
    rec = re.search(r"record\s+" + name + r"\s*\((.*?)\)\s*(?:implements[^{]*)?\{", src, re.S)
    if rec:  # Mongo document viết dạng record
        out = []
        for part in re.split(r",(?![^<]*>)", rec.group(1)):
            part = re.sub(r"@\w+(\([^)]*\))?", "", part).split()
            out.append(f"{part[-1]} : {' '.join(part[:-1])}")
        return out
    body = src[src.index("class " + name):]
    out, depth, prev = [], 0, ""
    for line in body.splitlines():
        if depth == 1 and "static" not in line and "@Transient" not in line + prev:
            m = FIELD.match(line)
            if m:
                out.append(f"{m.group(2)} : {m.group(1).replace(' ', '')}")
        depth += line.count("{") - line.count("}")
        prev = line
    return out


# ---------------- Quan hệ: (A, bội số A, B, bội số B, nhãn khóa, kiểu) ----------------
# kiểu: fk (cùng dịch vụ) | comp (A sở hữu B, thoi đặc ở A) | x (tham chiếu xuyên dịch vụ, nét đứt) | sync (đồng bộ read model)
R = [
    ("AppUser", "1", "UserPermission", "0..*", "userId", "comp"),
    ("AppUser", "1", "PasswordResetToken", "0..*", "userId", "fk"),
    ("AppUser", "1", "ConversationDoc", "0..*", "userId", "x"),
    ("ConversationDoc", "1", "MessageDoc", "0..*", "conversationId", "comp"),
    ("knowledge_version", "1", "knowledge_chunk", "0..*", "version_id", "comp"),
    ("AppUser", "1", "Resident", "0..1", "userId", "x"),
    ("Apartment", "1", "Resident", "0..*", "apartmentCode", "fk"),
    ("Apartment", "1", "Household", "0..*", "apartmentCode", "fk"),
    ("Household", "1", "HouseholdMember", "1..*", "household", "comp"),
    ("Resident", "0..1", "HouseholdMember", "0..*", "residentId", "fk"),
    ("Resident", "1", "HouseholdInvite", "0..*", "residentId", "fk"),
    ("Apartment", "1", "Lease", "0..*", "apartmentCode", "fk"),
    ("Resident", "0..1", "Lease", "0..*", "tenantResidentId", "fk"),
    ("Resident", "1", "ResidentChangeRequest", "0..*", "residentId", "fk"),
    ("AppUser", "1", "ResidentVehicle", "0..*", "userId", "x"),
    ("Resident", "0..1", "Visitor", "0..*", "inviterId", "fk"),
    ("Resident", "1", "Parcel", "0..*", "residentId", "fk"),
    ("AppUser", "1", "Parcel", "0..*", "recipientUserId", "x"),
    ("AppUser", "1", "ResidentServiceRequest", "0..*", "userId", "x"),
    ("ResidentServiceRequest", "1", "ServiceRequestAttachment", "0..*", "requestId", "comp"),
    ("ResidentServiceRequest", "1", "ServiceRequestHistory", "1..*", "requestId", "comp"),
    ("Facility", "1", "FacilityBooking", "0..*", "facility", "fk"),
    ("AppUser", "1", "FacilityBooking", "0..*", "userId", "x"),
    ("AppUser", "0..1", "ResidentNotification", "0..*", "userId", "x"),
    ("ResidentNotification", "1", "NotificationRead", "0..*", "notificationId", "comp"),
    ("AppUser", "1", "MaintenanceSchedule", "0..*", "taoBoi", "x"),
    ("AppUser", "1", "Emergency", "0..*", "reporterUserId", "x"),
    ("FeeType", "1", "InvoiceItem", "0..*", "feeTypeCode", "fk"),
    ("Invoice", "1", "InvoiceItem", "1..*", "items", "comp"),
    ("Invoice", "1", "Payment", "0..*", "invoiceId", "fk"),
    ("Payment", "0..1", "PaymentIpnLog", "0..*", "orderId = ourOrderId", "fk"),
    ("ApartmentRead", "1", "Invoice", "0..*", "apartmentCode", "fk"),
    ("Apartment", "1", "ApartmentRead", "1", "đồng bộ (Kafka)", "sync"),
    ("Resident", "1", "ResidentRead", "1", "đồng bộ (Kafka)", "sync"),
    ("Visitor", "1", "VisitorRead", "1", "đồng bộ (Kafka)", "sync"),
    ("Gate", "0..1", "DoorDevice", "0..1", "doorId", "fk"),
    ("Gate", "1", "GateCamera", "0..*", "gateId", "comp"),
    ("Gate", "1", "AccessEvent", "0..*", "gate = ma", "fk"),
    ("AccessEvent", "0..1", "SecurityAlert", "0..*", "accessEventId", "fk"),
    ("SecurityIncident", "0..1", "SecurityAlert", "0..*", "incidentId", "fk"),
    ("AppUser", "0..1", "AccessEvent", "0..*", "operatorId", "x"),
    ("AppUser", "0..1", "SecurityAlert", "0..*", "nguoiXuLy", "x"),
    ("AppUser", "1", "SecurityIncident", "0..*", "reporterId", "x"),
    ("KhuVuc", "1", "DiemKiemTra", "0..*", "khuVucId", "comp"),
    ("KhuVuc", "1", "PhanCong", "0..*", "khuVucId", "fk"),
    ("CaTruc", "1", "PhanCong", "0..*", "caTrucId", "fk"),
    ("AppUser", "1", "PhanCong", "0..*", "baoVeId", "x"),
    ("PhanCong", "1", "KetQuaKiemTra", "0..*", "phanCongId", "fk"),
    ("DiemKiemTra", "1", "KetQuaKiemTra", "0..*", "diemKiemTraId", "fk"),
    ("PhanCong", "1", "BanGiao", "0..*", "phanCongGiaoId", "fk"),
    ("PhanCong", "0..1", "BanGiao", "0..*", "phanCongNhanId", "fk"),
    ("KhuVuc", "1", "BanGiao", "0..*", "khuVucId", "fk"),
    ("CaTruc", "1", "BanGiao", "0..*", "nhanCaTrucId", "fk"),
]

FONT = "Helvetica"


def e(s):
    return html.escape(s, quote=False)


def label(name, folder):
    stereo = "«table»" if folder is None else ("«document»" if name.endswith("Doc") else
                                               ("«read model»" if name in READ_MODEL else "«entity»"))
    rows = "".join(f"- {e(f)}<BR ALIGN=\"LEFT\"/>" for f in fields(name, folder))
    return (f'<<TABLE BORDER="0" CELLBORDER="1" CELLSPACING="0" CELLPADDING="4" BGCOLOR="#FFFFFF">'
            f'<TR><TD BGCOLOR="#F7F7F7"><FONT POINT-SIZE="9">{stereo}</FONT><BR/><B>{e(name)}</B></TD></TR>'
            f'<TR><TD ALIGN="LEFT" BALIGN="LEFT">{rows}</TD></TR></TABLE>>')


def dot():
    o = ["digraph G {",
         f'graph [fontname="{FONT}", label="Mô hình lớp — Smart Residence Platform\\n ", labelloc=t, fontsize=34, '
         'pad=0.5, nodesep=0.35, ranksep=0.75, newrank=true, splines=true, compound=true];',
         f'node [shape=plain, fontname="{FONT}", fontsize=11];',
         f'edge [fontname="{FONT}", fontsize=10, arrowhead=none, labelfontsize=10, labeldistance=1.8, labelangle=25];']
    for gi, (title, bg, classes) in enumerate(GROUPS):
        o.append(f'subgraph cluster_{gi} {{ label="{title}"; fontsize=18; style="filled,rounded"; '
                 f'fillcolor="{bg}"; color="#888888"; margin=16;')
        for name, folder in classes:
            o.append(f'  "{name}" [label={label(name, folder)}];')
        o.append("}")
    for a, ma, b, mb, key, k in R:
        attr = {"fk": "",
                "comp": ", dir=back, arrowtail=diamond, arrowsize=1.2",
                "x": ', style=dashed, color="#555555", constraint=false',
                "sync": ', style=dotted, dir=forward, arrowhead=vee, color="#2266AA", fontcolor="#2266AA"'}[k]
        o.append(f'"{a}" -> "{b}" [label=" {e(key)}", taillabel="{ma}", headlabel="{mb}"{attr}];')
    # cạnh ẩn: đẩy access, agent, hạ tầng xuống hàng dưới để hình bớt dài ngang
    for top, bottom in (("Visitor", "Gate"), ("Parcel", "KhuVuc"), ("ResidentServiceRequest", "CaTruc"),
                        ("Lease", "SecurityCamera")):
        o.append(f'"{top}" -> "{bottom}" [style=invis, minlen=2];')
    # chú thích
    o.append('legend [label=<<TABLE BORDER="1" CELLBORDER="0" CELLSPACING="2" CELLPADDING="3" BGCOLOR="#FFFFFF">'
             '<TR><TD COLSPAN="2"><B>Chú thích</B></TD></TR>'
             '<TR><TD ALIGN="LEFT">———</TD><TD ALIGN="LEFT">liên kết khóa trong cùng dịch vụ</TD></TR>'
             '<TR><TD ALIGN="LEFT">◆———</TD><TD ALIGN="LEFT">hợp thành (bản ghi con sống theo bản ghi cha)</TD></TR>'
             '<TR><TD ALIGN="LEFT">- - - -</TD><TD ALIGN="LEFT">tham chiếu xuyên dịch vụ (chỉ lưu id, không có khóa ngoại DB)</TD></TR>'
             '<TR><TD ALIGN="LEFT"><FONT COLOR="#2266AA">· · · ›</FONT></TD><TD ALIGN="LEFT">đồng bộ read model qua Kafka</TD></TR>'
             '<TR><TD ALIGN="LEFT">«table»</TD><TD ALIGN="LEFT">bảng dùng JdbcTemplate, không có lớp entity</TD></TR>'
             '</TABLE>>];')
    o.append("}")
    return "\n".join(o)


if __name__ == "__main__":
    src = dot()
    for fmt in ("svg", "png"):
        extra = ["-Gdpi=130"] if fmt == "png" else []
        subprocess.run(["dot", f"-T{fmt}", *extra, "-o", str(HERE / f"mo-hinh-lop-he-thong.{fmt}")],
                       input=src, text=True, check=True)
    print("ok")
