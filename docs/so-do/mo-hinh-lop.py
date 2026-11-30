"""Sinh mô hình lớp từ entity backend: bản đầy đủ (thuộc tính + phương thức + enum) và bản chỉ lớp Entity.

Graphviz tính bố cục và vẽ PNG; cùng tọa độ đó xuất .drawio để sửa tay.
Chạy:  python3 mo-hinh-lop.py   (cần Graphviz: neato)
"""
import json, subprocess, html
from xml.sax.saxutils import escape

# ---------------- Lớp entity: tên -> (thuộc tính, phương thức) ----------------
C = {
    # Định danh
    "User": (["id: UUID", "username: String", "passwordHash: String", "fullName: String", "email: String",
              "roles: Set<Role>", "lockedUntil: Date", "createdAt: Date"],
             ["login(username, password)", "register(inviteCode)", "forgotPassword(email)", "updateProfile()", "lockAccount()"]),
    "UserPermission": (["permissionCode: String", "grantedBy: UUID", "grantedAt: Date"], ["grant()", "revoke()"]),
    "PasswordResetToken": (["tokenHash: String", "expiresAt: Date", "usedAt: Date"], ["isValid()"]),
    # Cư trú
    "Apartment": (["code: String", "block: String", "areaSqm: Number", "status: ApartmentStatus", "note: String"],
                  ["createApartment()", "updateApartment()", "deleteApartment()"]),
    "Resident": (["fullName: String", "apartmentCode: String", "phone: String", "email: String", "idCard: String",
                  "gender: String", "dateOfBirth: Date", "status: String", "verificationStatus: String",
                  "faceEnrolledAt: Date", "joinDate: Date"],
                 ["createResident()", "updateResident()", "verifyIdCard()", "enrollFace()", "importExcel(file)"]),
    "Household": (["apartmentCode: String", "moveInDate: Date", "status: String"], ["createHousehold()", "addMember()"]),
    "HouseholdMember": (["fullName: String", "relation: String", "dob: Date", "phone: String", "job: String"],
                        ["updateMember()"]),
    "HouseholdInvite": (["code: String", "expiresAt: Date", "usedAt: Date"], ["createInvite()", "redeem()"]),
    "Lease": (["apartmentCode: String", "tenantName: String", "tenantPhone: String", "startDate: Date",
               "endDate: Date", "status: LeaseStatus"], ["createLease()", "terminate()"]),
    "ResidentChangeRequest": (["changes: Map", "oldValues: Map", "reason: String", "status: String",
                               "reviewNote: String", "reviewedAt: Date"], ["submit()", "approve()", "reject()"]),
    "ResidentVehicle": (["vehicleType: String", "brand: String", "color: String", "licensePlate: String",
                         "status: VehicleStatus", "createdAt: Date"], ["registerVehicle()", "approve()", "reject(reason)"]),
    "Visitor": (["code: String", "fullName: String", "phoneNumber: String", "plateNumber: String",
                 "apartmentCode: String", "validFrom: Date", "validTo: Date", "status: VisitorStatus",
                 "approvalMethod: String", "rejectReason: String"],
                ["registerVisitor()", "approve()", "reject(reason)", "cancel()"]),
    "Parcel": (["residentName: String", "apartmentCode: String", "status: ParcelStatus", "note: String",
                "receivedAt: Date", "requestedAt: Date", "closedAt: Date"],
               ["receiveParcel()", "requestPickup()", "handOver()", "cancel()"]),
    "ResidentServiceRequest": (["title: String", "category: String", "detail: String", "status: RequestStatus",
                                "priority: String", "assigneeName: String", "dueAt: Date", "rating: Number",
                                "ratingComment: String"],
                               ["submitRequest()", "assign(staff)", "updateStatus()", "rate(stars)", "cancel()"]),
    "ServiceRequestAttachment": (["url: String", "kind: String"], []),
    "ServiceRequestHistory": (["status: String", "note: String", "actorRole: String", "createdAt: Date"], []),
    "Facility": (["name: String", "description: String", "location: String", "openTime: Time", "closeTime: Time",
                  "imageUrl: String"], ["createFacility()", "updateFacility()"]),
    "FacilityBooking": (["bookingDate: Date", "startTime: Time", "endTime: Time", "status: BookingStatus"],
                        ["book()", "approve()", "cancel()"]),
    "ResidentNotification": (["audience: String", "title: String", "content: String", "type: String",
                              "createdAt: Date"], ["sendNotification()", "markAsRead()", "markAllAsRead()"]),
    "MaintenanceSchedule": (["loai: String", "tieuDe: String", "noiDung: String", "batDau: Date", "ketThuc: Date",
                             "phamVi: String", "toa: String"], ["createSchedule()", "cancel()"]),
    "Emergency": (["type: EmergencyType", "note: String", "apartmentCode: String", "floor: Number",
                   "status: EmergencyStatus", "acknowledgedAt: Date", "resolvedAt: Date", "resolutionNote: String"],
                  ["raiseSos()", "acknowledge()", "resolve(note)", "cancel()"]),
    # Thu phí
    "FeeType": (["code: String", "name: String", "unit: String", "unitPrice: Number", "active: Boolean"],
                ["updatePrice()"]),
    "Invoice": (["code: String", "apartmentCode: String", "period: String", "status: InvoiceStatus",
                 "issueDate: Date", "dueDate: Date", "note: String"],
                ["generateForPeriod(period)", "recordPayment()", "exportPdf()", "exportRevenueExcel()"]),
    "InvoiceItem": (["name: String", "unit: String", "chiSoCu: Number", "chiSoMoi: Number", "soLuong: Number",
                     "donGia: Number"], ["amount()"]),
    "Payment": (["method: String", "status: PaymentStatus", "ourOrderId: String", "providerTxnId: String",
                 "payUrl: String", "paidAt: Date"], ["createMomoPayment()", "handleIpn()"]),
    # An ninh ra vào
    "Gate": (["ma: String", "ten: String"], ["openDoor()"]),
    "DoorDevice": (["deviceId: String", "ten: String", "trangThai: String", "dangKhoa: Boolean",
                    "cuaDangMo: Boolean", "firmware: String", "ip: String"], ["sendOpenCommand()"]),
    "GateCamera": (["ten: String", "loai: String", "rtspUrl: String", "direction: String"], []),
    "SecurityCamera": (["name: String", "location: String", "status: String", "ipAddress: String",
                        "resolution: String"], ["addCamera()", "viewLive()"]),
    "AccessEvent": (["subjectType: String", "subjectName: String", "identifier: String", "accessMethod: String",
                     "direction: String", "decision: AccessDecision", "matchScore: Number", "occurredAt: Date"],
                    ["scanFace()", "scanVisitorQr()", "verifyPlate()"]),
    "SecurityAlert": (["loai: String", "mucDo: String", "tenDoiTuong: String", "cong: String", "moTa: String",
                       "lanDau: Date", "lanCuoi: Date", "trangThai: AlertStatus"],
                      ["markResolved()", "convertToIncident()"]),
    "SecurityIncident": (["title: String", "incidentType: String", "severity: String", "location: String",
                          "description: String", "status: String"], ["createIncident()", "updateStatus()"]),
    # Tuần tra
    "KhuVuc": (["ten: String", "moTa: String"], ["createKhuVuc()"]),
    "DiemKiemTra": (["ten: String", "huongDan: String"], []),
    "CaTruc": (["ten: String", "gioBatDau: Time", "gioKetThuc: Time"], []),
    "PhanCong": (["ngay: Date", "baoVeTen: String"], ["assignShift()", "exportReport()"]),
    "KetQuaKiemTra": (["trangThai: String", "ghiChu: String", "anhUrl: String", "kiemTraLuc: Date"],
                      ["checkpoint()"]),
    "BanGiao": (["noiDung: String", "ghiChu: String", "giaoLuc: Date", "nhanLuc: Date"], ["handOver()", "accept()"]),
    # Trợ lý AI
    "KnowledgeVersion": (["fileName: String", "uploadedBy: String", "uploadedAt: Date", "chunkCount: Number",
                          "active: Boolean"], ["uploadKnowledge(file)", "activate()"]),
    "KnowledgeChunk": (["headingPath: String", "content: String", "embedding: Vector(768)"], ["search(query)"]),
    "Conversation": (["title: String", "roles: List<String>", "messageCount: Number", "refusedCount: Number",
                      "createdAt: Date"], ["chat(message)"]),
    "Message": (["role: String", "content: String", "model: String", "tokensIn: Number", "tokensOut: Number",
                 "latencyMs: Number", "refused: String", "feedback: String"], ["confirmAction()", "giveFeedback()"]),
}

ENUMS = {
    "Role": ["ADMIN", "MANAGER", "RESIDENT", "SECURITY"],
    "ApartmentStatus": ["OCCUPIED", "VACANT", "MAINTENANCE"],
    "LeaseStatus": ["ACTIVE", "ENDED", "TERMINATED"],
    "VehicleStatus": ["PENDING", "APPROVED", "REJECTED"],
    "VisitorStatus": ["CHO_DUYET", "HIEU_LUC", "TU_CHOI", "DA_HUY"],
    "ParcelStatus": ["WAITING", "REQUESTED", "PICKED_UP", "CANCELLED"],
    "RequestStatus": ["NEW", "PROCESSING", "DONE", "CANCELLED"],
    "BookingStatus": ["PENDING", "CONFIRMED", "CANCELLED"],
    "EmergencyType": ["FIRE", "MEDICAL", "SECURITY", "GAS_LEAK", "OTHER"],
    "EmergencyStatus": ["NEW", "ACKNOWLEDGED", "RESOLVED", "CANCELLED"],
    "InvoiceStatus": ["UNPAID", "PROCESSING", "PAID", "OVERDUE", "CANCELLED"],
    "PaymentStatus": ["PENDING", "SUCCEEDED", "FAILED"],
    "AccessDecision": ["CHO_PHEP", "HOI_BAO_VE", "TU_CHOI"],
    "AlertStatus": ["MOI", "DA_XU_LY", "DA_CHUYEN_SU_CO"],
}
ENUM_OF = {"Role": "User", "ApartmentStatus": "Apartment", "LeaseStatus": "Lease", "VehicleStatus": "ResidentVehicle",
           "VisitorStatus": "Visitor", "ParcelStatus": "Parcel", "RequestStatus": "ResidentServiceRequest",
           "BookingStatus": "FacilityBooking", "EmergencyType": "Emergency", "EmergencyStatus": "Emergency",
           "InvoiceStatus": "Invoice", "PaymentStatus": "Payment", "AccessDecision": "AccessEvent",
           "AlertStatus": "SecurityAlert"}

# ---------------- Quan hệ: (A, đầu A, B, đầu B, kiểu) ----------------
# kiểu: assoc | comp (hình thoi đặc ở A) | aggr (hình thoi rỗng ở A)
R = [
    ("User", "1", "UserPermission", "0..*", "comp"),
    ("User", "1", "PasswordResetToken", "0..*", "assoc"),
    ("User", "1", "Resident", "0..1", "assoc"),
    ("Apartment", "1", "Resident", "0..*", "assoc"),
    ("Apartment", "1", "Household", "0..*", "assoc"),
    ("Household", "1", "HouseholdMember", "1..*", "comp"),
    ("Resident", "1", "HouseholdInvite", "0..*", "assoc"),
    ("Apartment", "1", "Lease", "0..*", "assoc"),
    ("Resident", "1", "ResidentChangeRequest", "0..*", "assoc"),
    ("User", "1", "ResidentVehicle", "0..*", "assoc"),
    ("Resident", "1", "Visitor", "0..*", "assoc"),
    ("Resident", "1", "Parcel", "0..*", "assoc"),
    ("User", "1", "ResidentServiceRequest", "0..*", "assoc"),
    ("ResidentServiceRequest", "1", "ServiceRequestAttachment", "0..*", "comp"),
    ("ResidentServiceRequest", "1", "ServiceRequestHistory", "1..*", "comp"),
    ("Facility", "1", "FacilityBooking", "0..*", "assoc"),
    ("User", "1", "FacilityBooking", "0..*", "assoc"),
    ("User", "1", "ResidentNotification", "0..*", "assoc"),
    ("User", "1", "MaintenanceSchedule", "0..*", "assoc"),
    ("User", "1", "Emergency", "0..*", "assoc"),
    ("Apartment", "1", "Invoice", "0..*", "assoc"),
    ("Invoice", "1", "InvoiceItem", "1..*", "comp"),
    ("FeeType", "1", "InvoiceItem", "0..*", "assoc"),
    ("Invoice", "1", "Payment", "0..*", "assoc"),
    ("Gate", "1", "GateCamera", "0..*", "aggr"),
    ("Gate", "1", "DoorDevice", "0..1", "assoc"),
    ("Gate", "1", "AccessEvent", "0..*", "assoc"),
    ("AccessEvent", "0..1", "SecurityAlert", "0..*", "assoc"),
    ("SecurityIncident", "0..1", "SecurityAlert", "0..*", "assoc"),
    ("User", "1", "SecurityIncident", "0..*", "assoc"),
    ("KhuVuc", "1", "DiemKiemTra", "1..*", "comp"),
    ("KhuVuc", "1", "PhanCong", "0..*", "assoc"),
    ("CaTruc", "1", "PhanCong", "0..*", "assoc"),
    ("User", "1", "PhanCong", "0..*", "assoc"),
    ("PhanCong", "1", "KetQuaKiemTra", "0..*", "comp"),
    ("DiemKiemTra", "1", "KetQuaKiemTra", "0..*", "assoc"),
    ("PhanCong", "1", "BanGiao", "0..*", "assoc"),
    ("KnowledgeVersion", "1", "KnowledgeChunk", "1..*", "comp"),
    ("User", "1", "Conversation", "0..*", "assoc"),
    ("Conversation", "1", "Message", "1..*", "comp"),
]

FONT = "Arial"


def e(s):
    return html.escape(s, quote=False)


def class_label(name, full):
    if not full:
        return (f'<<TABLE BORDER="0" CELLBORDER="1" CELLSPACING="0" CELLPADDING="7">'
                f'<TR><TD BGCOLOR="#FFFFFF"><FONT POINT-SIZE="10">«Entity»</FONT><BR/><B>{e(name)}</B></TD></TR></TABLE>>')
    attrs, methods = C[name]
    a = "".join(f"- {e(x)}<BR ALIGN=\"LEFT\"/>" for x in attrs)
    m = "".join(f"+ {e(x)}<BR ALIGN=\"LEFT\"/>" for x in methods) or " "
    return (f'<<TABLE BORDER="0" CELLBORDER="1" CELLSPACING="0" CELLPADDING="5">'
            f'<TR><TD><B>{e(name)}</B></TD></TR>'
            f'<TR><TD ALIGN="LEFT" BALIGN="LEFT">{a}</TD></TR>'
            f'<TR><TD ALIGN="LEFT" BALIGN="LEFT">{m}</TD></TR></TABLE>>')


def enum_label(name):
    v = "".join(f"{e(x)}<BR ALIGN=\"LEFT\"/>" for x in ENUMS[name])
    return (f'<<TABLE BORDER="0" CELLBORDER="1" CELLSPACING="0" CELLPADDING="5">'
            f'<TR><TD><I>«Enum»</I><BR/><B>{e(name)}</B></TD></TR>'
            f'<TR><TD ALIGN="LEFT" BALIGN="LEFT">{v}</TD></TR></TABLE>>')


def dot_source(full):
    o = ["graph G {",
         f'graph [fontname="{FONT}", label="{"Mô hình lớp đầy đủ" if full else "Mô hình lớp các lớp Entity"}", '
         'labelloc=t, fontsize=30, pad=0.4, splines=polyline, overlap=prism, sep="+25"];',
         f'node [shape=plain, fontname="{FONT}", fontsize=12];',
         f'edge [fontname="{FONT}", fontsize=11, labeldistance=1.6, labelangle=30, len={1.0 if full else 0.7}];']
    for n in C:
        o.append(f'"{n}" [label={class_label(n, full)}];')
    if full:
        for n in ENUMS:
            o.append(f'"{n}" [label={enum_label(n)}];')
    for a, ma, b, mb, k in R:
        style = {"assoc": "", "comp": ', dir=back, arrowtail=diamond, arrowsize=1.3',
                 "aggr": ', dir=back, arrowtail=odiamond, arrowsize=1.3'}[k]
        o.append(f'"{a}" -- "{b}" [taillabel="{ma}", headlabel="{mb}"{style}];')
    if full:
        for en, owner in ENUM_OF.items():
            o.append(f'"{owner}" -- "{en}";')
    o.append("}")
    return "\n".join(o)


# ---------------- draw.io từ tọa độ Graphviz ----------------
def drawio(full, layout, title):
    H = float(layout["bb"].split(",")[3])
    pt = 96 / 72  # điểm Graphviz -> pixel draw.io
    cells = ['<mxCell id="0"/>', '<mxCell id="1" parent="0"/>']
    ids = {}
    LINE = 18

    def add(xml):
        cells.append(xml)

    for obj in layout["objects"]:
        name = obj["name"]
        cx, cy = map(float, obj["pos"].split(","))
        w = float(obj["width"]) * 72 * pt
        x, y = cx * pt - w / 2, (H - cy) * pt - float(obj["height"]) * 72 * pt / 2
        nid = f"n{len(ids)}"
        ids[name] = nid
        if name in ENUMS:
            head = f"&lt;i&gt;«Enum»&lt;/i&gt;&lt;br&gt;&lt;b&gt;{escape(name)}&lt;/b&gt;"
            body = [ENUMS[name]]
            startsize = 40
        elif full:
            head, body, startsize = escape(name), [C[name][0], C[name][1]], 26
        else:
            head, body, startsize = f"«Entity»&lt;br&gt;&lt;b&gt;{escape(name)}&lt;/b&gt;", [], 40
        hgt = startsize + sum(len(b) * LINE + 8 for b in body)
        style = (f"swimlane;fontStyle={0 if (name in ENUMS or not full) else 1};align=center;verticalAlign=top;"
                 f"childLayout=stackLayout;horizontal=1;startSize={startsize};horizontalStack=0;resizeParent=1;"
                 "resizeLast=0;collapsible=0;marginBottom=0;html=1;fillColor=#ffffff;")
        add(f'<mxCell id="{nid}" value="{head}" style="{style}" vertex="1" parent="1">'
            f'<mxGeometry x="{x:.0f}" y="{y:.0f}" width="{w:.0f}" height="{hgt}" as="geometry"/></mxCell>')
        yy = startsize
        for bi, lines in enumerate(body):
            prefix = "" if name in ENUMS else ("- " if bi == 0 else "+ ")
            txt = "&lt;br&gt;".join(escape(prefix + l) for l in lines)
            h = len(lines) * LINE + 8
            add(f'<mxCell id="{nid}_{bi}" value="{txt}" style="text;strokeColor=none;fillColor=none;align=left;'
                f'verticalAlign=top;spacingLeft=4;spacingRight=4;overflow=hidden;html=1;" vertex="1" parent="{nid}">'
                f'<mxGeometry y="{yy}" width="{w:.0f}" height="{h}" as="geometry"/></mxCell>')
            yy += h
            if bi < len(body) - 1:
                add(f'<mxCell id="{nid}_l{bi}" value="" style="line;strokeWidth=1;fillColor=none;align=left;'
                    f'verticalAlign=middle;spacingTop=-1;spacingLeft=3;spacingRight=3;rotatable=0;labelPosition=right;'
                    f'points=[];portConstraint=eastwest;" vertex="1" parent="{nid}">'
                    f'<mxGeometry y="{yy}" width="{w:.0f}" height="8" as="geometry"/></mxCell>')
                yy += 8

    rels = [(a, ma, b, mb, k) for a, ma, b, mb, k in R]
    if full:
        rels += [(o, "", en, "", "assoc") for en, o in ENUM_OF.items()]
    for i, (a, ma, b, mb, k) in enumerate(rels):
        start = {"assoc": "startArrow=none;", "comp": "startArrow=diamondThin;startFill=1;startSize=14;",
                 "aggr": "startArrow=diamondThin;startFill=0;startSize=14;"}[k]
        add(f'<mxCell id="r{i}" value="" style="endArrow=none;html=1;edgeStyle=orthogonalEdgeStyle;rounded=0;{start}" '
            f'edge="1" parent="1" source="{ids[a]}" target="{ids[b]}"><mxGeometry relative="1" as="geometry"/></mxCell>')
        for j, (txt, pos) in enumerate(((ma, -1), (mb, 1))):
            if txt:
                add(f'<mxCell id="r{i}_{j}" value="{txt}" style="edgeLabel;resizable=0;html=1;align=center;'
                    f'verticalAlign=bottom;labelBackgroundColor=#ffffff;" connectable="0" vertex="1" parent="r{i}">'
                    f'<mxGeometry x="{pos * 0.8}" relative="1" as="geometry"><mxPoint as="offset"/></mxGeometry></mxCell>')
    W = float(layout["bb"].split(",")[2]) * pt
    return (f'<mxfile host="app.diagrams.net"><diagram name="{title}" id="d{int(full)}">'
            f'<mxGraphModel grid="1" gridSize="10" page="1" pageWidth="{W:.0f}" pageHeight="{H*pt:.0f}"><root>'
            + "".join(cells) + "</root></mxGraphModel></diagram></mxfile>")


for full, base, title in ((True, "mo-hinh-lop-day-du", "Mô hình lớp đầy đủ"),
                          (False, "mo-hinh-lop-entity", "Mô hình lớp Entity")):
    src = dot_source(full)
    subprocess.run(["neato", "-Tpng", "-Gdpi=110", "-o", base + ".png"], input=src, text=True, check=True)
    layout = json.loads(subprocess.run(["neato", "-Tjson"], input=src, capture_output=True, text=True, check=True).stdout)
    open(base + ".drawio", "w").write(drawio(full, layout, title))
    print("ok", base)
