"""Biểu đồ lớp (class diagram) theo chuẩn UML — mức thiết kế, khác sơ đồ CSDL mo-hinh-lop-he-thong.*:
- Lớp có 3 ngăn: tên, thuộc tính (-), phương thức (+) có tham số và kiểu trả về.
- Không có trường id khóa ngoại: tham chiếu giữa đối tượng vẽ bằng liên kết có tên động từ và bội số.
- Trạng thái là «enumeration» (giá trị lấy từ CHECK trong migration / enum Java).
- Bỏ bảng kỹ thuật (outbox, idempotency, DLQ…) và read model đồng bộ giữa dịch vụ.
Tên thuộc tính lấy từ entity trong backend/; tên phương thức lấy từ các hàm nghiệp vụ trong *Service.

Chạy:  python3 docs/so-do/bieu-do-lop.py  ->  bieu-do-lop.xmi (Import vào Visual Paradigm), .svg, .png (cần Graphviz: fdp)
"""
import html, re, subprocess
from pathlib import Path
from xml.sax.saxutils import quoteattr

HERE = Path(__file__).resolve().parent

# ---------------- Lớp: nhóm -> {tên: (thuộc tính, phương thức)} ----------------
G = {
    "identity-service · Danh tính & phân quyền": {
        "AppUser": (["username: String", "passwordHash: String", "fullName: String", "email: String",
                     "enabled: boolean", "failedLoginCount: int", "lockedUntil: Instant", "aiAgentEnabled: boolean",
                     "aiDailyMessageLimit: Integer", "aiDailyTokenLimit: Integer", "roles: Role[1..*]"],
                    ["register(username: String, password: String, inviteCode: String): AppUser",
                     "login(username: String, password: String): String", "refresh(refreshToken: String): String",
                     "logout(): void", "updateMe(fullName: String, email: String): void",
                     "setAiEnabled(enabled: boolean): void", "setAiQuota(messages: int, tokens: int): void"]),
        "UserPermission": (["permissionCode: String", "grantedAt: Instant"],
                           ["replace(codes: List<String>): void"]),
        "PasswordResetToken": (["tokenHash: String", "expiresAt: Instant", "usedAt: Instant"],
                               ["forgot(email: String): void", "reset(token: String, newPassword: String): void"]),
    },
    "residence-service · Cư trú": {
        "Apartment": (["code: String", "block: String", "floor: short", "areaSqm: BigDecimal", "bedrooms: short",
                       "bathrooms: short", "status: ApartmentStatus", "monthlyFee: long", "note: String"],
                      ["create(): Apartment", "update(): void", "delete(): void", "importFile(file: File): int",
                       "export(): File"]),
        "Resident": (["fullName: String", "phone: String", "email: String", "idCard: String", "gender: String",
                      "dateOfBirth: LocalDate", "nationality: String", "hometown: String", "address: String",
                      "status: ResidentStatus", "verificationStatus: String", "joinDate: LocalDate",
                      "faceEnrolledCount: short", "emailNotifications: boolean"],
                     ["create(): Resident", "update(): void", "delete(): void", "ocrCccd(image: File): String",
                      "confirmCccd(): void", "dangKyKhuonMat(images: List<File>): void",
                      "updateNotificationSettings(enabled: boolean): void"]),
        "Household": (["moveInDate: LocalDate", "status: HouseholdStatus"],
                      ["create(): Household", "update(): void", "delete(): void",
                       "xoaThanhVien(member: HouseholdMember): void"]),
        "HouseholdMember": (["fullName: String", "head: boolean", "relation: String", "dob: LocalDate",
                             "phone: String", "job: String"], []),
        "HouseholdInvite": (["code: String", "expiresAt: Instant", "usedAt: Instant"],
                            ["sinhMa(): String", "lienKet(code: String): void"]),
        "Lease": (["tenantName: String", "tenantPhone: String", "startDate: LocalDate", "endDate: LocalDate",
                   "monthlyRent: long", "deposit: long", "status: LeaseStatus", "terminatedAt: LocalDate",
                   "note: String"], ["create(): Lease", "terminate(date: LocalDate): void"]),
        "ResidentChangeRequest": (["changes: Map<String,String>", "oldValues: Map<String,String>", "reason: String",
                                   "status: ApprovalStatus", "reviewNote: String", "reviewedAt: Instant"],
                                  ["submit(): void", "cancel(): void", "approve(note: String): void",
                                   "reject(note: String): void"]),
        "ResidentVehicle": (["vehicleType: String", "brand: String", "color: String", "licensePlate: String",
                             "licensePlateColor: String", "status: ApprovalStatus"],
                            ["register(): void", "approve(): void", "reject(reason: String): void",
                             "deleteVehicle(): void"]),
    },
    "residence-service · Tiện ích cư dân": {
        "Visitor": (["code: String", "fullName: String", "phoneNumber: String", "plateNumber: String",
                     "validFrom: Instant", "validTo: Instant", "status: VisitorStatus", "approvalMethod: String",
                     "rejectReason: String", "overnight: boolean", "guestIdCard: String", "note: String"],
                    ["register(): Visitor", "cancel(): void", "decide(approve: boolean, reason: String): void",
                     "checkIn(gate: String): void", "checkOut(gate: String): void"]),
        "Parcel": (["residentName: String", "quantity: int", "note: String", "status: ParcelStatus",
                    "receivedAt: Instant", "requestedAt: Instant", "closedAt: Instant"],
                   ["create(): Parcel", "requestPickup(): void", "handOver(): void", "cancel(): void"]),
        "ResidentServiceRequest": (["title: String", "category: String", "detail: String", "status: RequestStatus",
                                    "priority: String", "dueAt: Instant", "rating: Short", "ratingComment: String"],
                                   ["create(): ResidentServiceRequest",
                                    "assign(staff: AppUser, priority: String, dueAt: Instant): void",
                                    "updateStatus(status: RequestStatus): void",
                                    "rate(stars: int, comment: String): void", "cancelRequest(): void"]),
        "ServiceRequestAttachment": (["url: String", "kind: String", "sortOrder: short"], []),
        "ServiceRequestHistory": (["status: RequestStatus", "note: String", "actorRole: String",
                                   "createdAt: Instant"], []),
        "Facility": (["name: String", "description: String", "location: String", "openTime: LocalTime",
                      "closeTime: LocalTime", "bookingRequired: boolean", "imageUrl: String", "active: boolean"],
                     ["create(): Facility", "update(): void"]),
        "FacilityBooking": (["bookingDate: LocalDate", "startTime: LocalTime", "endTime: LocalTime",
                             "status: BookingStatus"], ["book(): FacilityBooking", "approve(): void", "cancel(): void"]),
        "ResidentNotification": (["audience: String", "title: String", "content: String", "type: String",
                                  "createdAt: Instant"],
                                 ["send(): void", "markNotificationRead(user: AppUser): void",
                                  "markAllNotificationsRead(user: AppUser): void"]),
        "MaintenanceSchedule": (["loai: String", "tieuDe: String", "noiDung: String", "batDau: Instant",
                                 "ketThuc: Instant", "phamVi: String", "toa: String", "huyLuc: Instant"],
                                ["create(): MaintenanceSchedule", "cancel(): void", "thongBao(): void"]),
        "Emergency": (["type: EmergencyType", "note: String", "block: String", "floor: Short",
                       "reporterName: String", "reporterPhone: String", "status: EmergencyStatus",
                       "acknowledgedAt: Instant", "resolvedAt: Instant", "resolutionNote: String"],
                      ["raise(): Emergency", "acknowledge(): void", "resolve(note: String): void", "cancel(): void"]),
    },
    "billing-service · Phí & thanh toán": {
        "FeeType": (["code: String", "name: String", "unit: String", "unitPrice: long", "active: boolean"],
                    ["update(): void"]),
        "Invoice": (["code: String", "period: String", "status: InvoiceStatus", "issueDate: LocalDate",
                     "dueDate: LocalDate", "totalAmount: long", "note: String"],
                    ["generate(period: String): int", "create(): Invoice", "update(): void",
                     "revenueSummary(period: String): long", "renderPdf(): File"]),
        "InvoiceItem": (["name: String", "amount: long", "unit: String", "chiSoCu: BigDecimal",
                         "chiSoMoi: BigDecimal", "soLuong: BigDecimal", "donGia: Long"], []),
        "Payment": (["amount: long", "method: String", "status: PaymentStatus", "ourOrderId: String",
                     "providerTxnId: String", "payUrl: String", "paidAt: Instant", "expiresAt: Instant"],
                    ["recordManual(amount: long, method: String): Payment", "startMoMo(): String",
                     "handleIpn(body: String): void", "markFailed(): void"]),
    },
    "access-service · Kiểm soát ra vào & an ninh": {
        "Gate": (["ma: String", "ten: String"], ["moTuDong(): void"]),
        "DoorDevice": (["deviceId: String", "ten: String", "trangThai: String", "trucTuyen: boolean",
                        "dangKhoa: Boolean", "cuaDangMo: Boolean", "firmware: String", "ip: String"],
                       ["nhanTrangThai(trangThai: String): void"]),
        "GateCamera": (["ten: String", "loai: String", "rtspUrl: String", "direction: String",
                        "trucTuyen: boolean"], []),
        "SecurityCamera": (["name: String", "location: String", "status: String", "ipAddress: String",
                            "resolution: String", "brand: String", "rtspUrl: String"],
                           ["create(): SecurityCamera", "deleteCamera(): void"]),
        "AccessEvent": (["subjectType: String", "subjectName: String", "identifier: String",
                         "accessMethod: String", "direction: String", "decision: AccessDecision", "note: String",
                         "occurredAt: Instant", "matchScore: Float"],
                        ["scan(code: String): AccessEvent", "verifyResident(idCard: String): AccessEvent",
                         "verifyVehicle(plate: String): AccessEvent", "appendNote(note: String): void"]),
        "SecurityAlert": (["loai: String", "mucDo: String", "dinhDanh: String", "tenDoiTuong: String",
                           "canHo: String", "cong: String", "moTa: String", "soLan: int", "lanDau: Instant",
                           "lanCuoi: Instant", "trangThai: AlertStatus", "ghiChu: String"],
                          ["gopHoacTao(event: AccessEvent): SecurityAlert", "xuLy(ghiChu: String): void",
                           "chuyenSuCo(): SecurityIncident"]),
        "SecurityIncident": (["title: String", "incidentType: String", "severity: String", "location: String",
                              "description: String", "status: String"],
                             ["create(): SecurityIncident", "updateStatus(status: String): void"]),
    },
    "access-service · Tuần tra": {
        "KhuVuc": (["ten: String", "moTa: String", "dangDung: boolean"], ["traKhuVuc(): void", "tatKhuVuc(): void"]),
        "DiemKiemTra": (["ten: String", "huongDan: String", "thuTu: int", "dangDung: boolean"], ["tatDiem(): void"]),
        "CaTruc": (["ten: String", "gioBatDau: LocalTime", "gioKetThuc: LocalTime", "dangDung: boolean"],
                   ["tatCa(): void"]),
        "PhanCong": (["ngay: LocalDate"], ["xoaPhanCong(): void"]),
        "KetQuaKiemTra": (["trangThai: KetQuaTrangThai", "ghiChu: String", "anhUrl: String",
                           "kiemTraLuc: Instant"], []),
        "BanGiao": (["nhanNgay: LocalDate", "noiDung: String", "ghiChu: String", "giaoLuc: Instant",
                     "nhanLuc: Instant"], ["giao(): BanGiao", "nhan(): void"]),
    },
    "agent-service · Trợ lý AI": {
        "Conversation": (["title: String", "roles: List<String>", "messageCount: int", "refusedCount: int",
                          "createdAt: Instant", "updatedAt: Instant"],
                         ["chat(message: String): Message", "stream(message: String): void"]),
        "Message": (["role: String", "content: String", "model: String", "tokensIn: Integer", "tokensOut: Integer",
                     "latencyMs: Long", "refused: String", "kind: String", "feedback: String"],
                    ["confirm(cardId: String): void", "cancel(cardId: String): void",
                     "giveFeedback(value: String, comment: String): void"]),
        "KnowledgeVersion": (["fileName: String", "uploadedBy: String", "uploadedAt: Instant", "chunkCount: int",
                              "active: boolean"],
                             ["replace(file: File): KnowledgeVersion",
                              "search(query: String, k: int): List<KnowledgeChunk>"]),
        "KnowledgeChunk": (["headingPath: String", "content: String", "embedding: float[768]"], []),
        "QuotaDefault": (["roleGroup: String", "per5Min: int", "dailyMessages: int", "dailyTokens: int"],
                         ["save(): void"]),
    },
}

E = {  # enumeration -> giá trị
    "Role": ["ADMIN", "MANAGER", "RESIDENT", "SECURITY"],
    "ApartmentStatus": ["OCCUPIED", "VACANT", "MAINTENANCE"],
    "ResidentStatus": ["ACTIVE", "MOVED_OUT"],
    "HouseholdStatus": ["PENDING", "APPROVED", "MOVED_OUT"],
    "LeaseStatus": ["ACTIVE", "ENDED", "TERMINATED"],
    "ApprovalStatus": ["PENDING", "APPROVED", "REJECTED"],
    "VisitorStatus": ["CHO_DUYET", "HIEU_LUC", "TU_CHOI", "DA_HUY"],
    "ParcelStatus": ["WAITING", "REQUESTED", "PICKED_UP", "CANCELLED"],
    "RequestStatus": ["NEW", "PROCESSING", "DONE", "CANCELLED"],
    "BookingStatus": ["PENDING", "CONFIRMED", "CANCELLED"],
    "EmergencyType": ["FIRE", "MEDICAL", "SECURITY", "GAS_LEAK", "OTHER"],
    "EmergencyStatus": ["NEW", "ACKNOWLEDGED", "RESOLVED", "CANCELLED"],
    "InvoiceStatus": ["UNPAID", "PROCESSING", "PAID", "OVERDUE", "CANCELLED"],
    "PaymentStatus": ["PENDING", "SUCCEEDED", "FAILED"],
    "AccessDecision": ["ALLOWED", "DENIED"],
    "AlertStatus": ["MOI", "DA_XU_LY", "DA_CHUYEN_SU_CO"],
    "KetQuaTrangThai": ["OK", "VAN_DE"],
}

# ---------------- Quan hệ: (A, bội số A, B, bội số B, tên, kiểu) ----------------
# assoc | comp (A là toàn thể, thoi đặc ở A) | dep (A phụ thuộc B, nét đứt mũi tên)
R = [
    ("AppUser", "1", "UserPermission", "0..*", "được cấp", "comp"),
    ("AppUser", "1", "PasswordResetToken", "0..*", "yêu cầu", "assoc"),
    ("AppUser", "1", "Resident", "0..1", "là tài khoản của", "assoc"),
    ("Apartment", "1", "Resident", "0..*", "có cư dân", "assoc"),
    ("Apartment", "1", "Household", "0..*", "có", "assoc"),
    ("Household", "1", "HouseholdMember", "1..*", "gồm", "comp"),
    ("Resident", "0..1", "HouseholdMember", "0..*", "ứng với", "assoc"),
    ("Resident", "1", "HouseholdInvite", "0..*", "tạo", "assoc"),
    ("Apartment", "1", "Lease", "0..*", "cho thuê theo", "assoc"),
    ("Resident", "0..1", "Lease", "0..*", "thuê", "assoc"),
    ("Resident", "1", "ResidentChangeRequest", "0..*", "gửi", "assoc"),
    ("AppUser", "1", "ResidentVehicle", "0..*", "đăng ký", "assoc"),
    ("Resident", "0..1", "Visitor", "0..*", "mời", "assoc"),
    ("Apartment", "1", "Visitor", "0..*", "được thăm bởi", "assoc"),
    ("Resident", "1", "Parcel", "0..*", "nhận", "assoc"),
    ("AppUser", "1", "ResidentServiceRequest", "0..*", "gửi", "assoc"),
    ("AppUser", "0..1", "ResidentServiceRequest", "0..*", "xử lý", "assoc"),
    ("ResidentServiceRequest", "1", "ServiceRequestAttachment", "0..*", "đính kèm", "comp"),
    ("ResidentServiceRequest", "1", "ServiceRequestHistory", "1..*", "ghi lịch sử", "comp"),
    ("Facility", "1", "FacilityBooking", "0..*", "được đặt", "assoc"),
    ("AppUser", "1", "FacilityBooking", "0..*", "đặt", "assoc"),
    ("AppUser", "0..1", "ResidentNotification", "0..*", "nhận", "assoc"),
    ("AppUser", "0..*", "ResidentNotification", "0..*", "đã đọc", "assoc"),
    ("AppUser", "1", "MaintenanceSchedule", "0..*", "lên lịch", "assoc"),
    ("AppUser", "1", "Emergency", "0..*", "báo khẩn cấp", "assoc"),
    ("Apartment", "1", "Invoice", "0..*", "được lập", "assoc"),
    ("Invoice", "1", "InvoiceItem", "1..*", "gồm", "comp"),
    ("FeeType", "1", "InvoiceItem", "0..*", "tính theo", "assoc"),
    ("Invoice", "1", "Payment", "0..*", "được thanh toán", "assoc"),
    ("Gate", "0..1", "DoorDevice", "0..1", "điều khiển", "assoc"),
    ("Gate", "1", "GateCamera", "0..*", "gắn", "comp"),
    ("Gate", "1", "AccessEvent", "0..*", "ghi nhận", "assoc"),
    ("AppUser", "0..1", "AccessEvent", "0..*", "vận hành", "assoc"),
    ("AccessEvent", "0..1", "SecurityAlert", "0..*", "sinh ra", "assoc"),
    ("SecurityIncident", "0..1", "SecurityAlert", "0..*", "được chuyển từ", "assoc"),
    ("AppUser", "0..1", "SecurityAlert", "0..*", "xử lý", "assoc"),
    ("AppUser", "1", "SecurityIncident", "0..*", "lập", "assoc"),
    ("KhuVuc", "1", "DiemKiemTra", "1..*", "gồm", "comp"),
    ("KhuVuc", "1", "PhanCong", "0..*", "được tuần tra", "assoc"),
    ("CaTruc", "1", "PhanCong", "0..*", "thuộc ca", "assoc"),
    ("AppUser", "1", "PhanCong", "0..*", "được phân công", "assoc"),
    ("PhanCong", "1", "KetQuaKiemTra", "0..*", "ghi nhận", "assoc"),
    ("DiemKiemTra", "1", "KetQuaKiemTra", "0..*", "được kiểm tra", "assoc"),
    ("PhanCong", "1", "BanGiao", "0..*", "giao", "assoc"),
    ("PhanCong", "0..1", "BanGiao", "0..*", "nhận", "assoc"),
    ("AppUser", "1", "Conversation", "0..*", "trò chuyện", "assoc"),
    ("Conversation", "1", "Message", "1..*", "gồm", "comp"),
    ("KnowledgeVersion", "1", "KnowledgeChunk", "0..*", "chia thành", "comp"),
    ("Conversation", "", "KnowledgeVersion", "", "tra cứu", "dep"),
    ("Conversation", "", "QuotaDefault", "", "bị giới hạn bởi", "dep"),
]

CLASSES = {c: v for grp in G.values() for c, v in grp.items()}
GROUP_OF = {c: g for g, grp in G.items() for c in grp}
ENUM_OWNER = {}  # enum -> nhóm của lớp đầu tiên dùng nó (để đặt cạnh nhau)
USES = []        # (lớp, enum)
for c, (attrs, _) in CLASSES.items():
    for a in attrs:
        t = a.split(": ", 1)[1].split("[")[0]
        if t in E:
            ENUM_OWNER.setdefault(t, GROUP_OF[c])
            USES.append((c, t))
USES = list(dict.fromkeys(USES))

for a, _, b, _, _, _ in R:
    assert a in CLASSES and b in CLASSES, (a, b)


# =============== XMI 2.1 cho Visual Paradigm ===============
ORM_TYPE = {  # orm=True: đổi kiểu sang kiểu Java mà Visual Paradigm ORM ánh xạ được thành cột
    "Instant": "java.sql.Timestamp", "LocalDate": "java.util.Date", "LocalTime": "java.sql.Time",
    "BigDecimal": "java.math.BigDecimal", "Integer": "int", "Long": "long", "Short": "short",
    "Float": "float", "Boolean": "boolean",
}


def xmi(orm=False):
    """orm=True: đổi kiểu thuộc tính cho ERD: enum / tập hợp -> String, kiểu thời gian -> java.sql.*, bỏ bội số [1..*];
    hai đầu liên kết thành thuộc tính có tên vai trò, đi được hai chiều (ORM của VP cần thế mới sinh khóa ngoại).
    Không ghi stereotype «ORM Persistable»: Visual Paradigm không đọc được khi import, phải gắn tay."""
    q = quoteattr
    types = {}

    def tid(t):
        if orm:
            base = t.split("[")[0]
            if base in E or "<" in t or "[" in t:
                t = "String"
            else:
                t = ORM_TYPE.get(t, t)
        base = t.split("[")[0]
        if base in CLASSES:
            return "C_" + base
        if base in E:
            return "E_" + base
        if t not in types:
            types[t] = f"T{len(types)}"
        return types[t]

    def mult_xml(eid, m):
        lo, _, hi = m.partition("..")
        return (f'<lowerValue xmi:type="uml:LiteralInteger" xmi:id="{eid}_l" value="{lo}"/>'
                f'<upperValue xmi:type="uml:LiteralUnlimitedNatural" xmi:id="{eid}_u" value="{hi or lo}"/>')

    roles = {c: [] for c in CLASSES}  # orm: lớp -> [(id đầu, tên vai trò, kiểu, bội số, composite, id liên kết)]
    if orm:
        used = {c: {a.split(": ")[0] for a in CLASSES[c][0]} for c in CLASSES}

        def role(owner, target, m):
            n = target[0].lower() + target[1:]
            if m.endswith("*"):
                n = n[:-1] + "ies" if n.endswith("y") else n + "s"
            k, base = 2, n
            while n in used[owner]:
                n, k = f"{base}{k}", k + 1
            used[owner].add(n)
            return n
        for i, (a, ma, b, mb, name, kind) in enumerate(R):
            if kind != "dep":
                roles[a].append((f"A{i}_b", role(a, b, mb), b, mb, kind == "comp", f"A{i}"))
                roles[b].append((f"A{i}_a", role(b, a, ma), a, ma, False, f"A{i}"))

    out = []
    for gi, (g, grp) in enumerate(G.items()):
        out.append(f'<packagedElement xmi:type="uml:Package" xmi:id="P{gi}" name={q(g)}>')
        for c, (attrs, ops) in grp.items():
            cid = "C_" + c
            out.append(f'<packagedElement xmi:type="uml:Class" xmi:id="{cid}" name={q(c)}>')
            for k, a in enumerate(attrs):
                n, t = a.split(": ", 1)
                m = re.search(r"\[(.+)\]$", t)
                mx = mult_xml(f"{cid}_a{k}", m.group(1)) if m and ".." in m.group(1) and not orm else ""
                out.append(f'<ownedAttribute xmi:type="uml:Property" xmi:id="{cid}_a{k}" name={q(n)} '
                           f'visibility="private" type="{tid(t)}">{mx}</ownedAttribute>')
            for eid, rn, tgt, m, comp, aid in roles[c]:
                agg = ' aggregation="composite"' if comp else ""
                out.append(f'<ownedAttribute xmi:type="uml:Property" xmi:id="{eid}" name={q(rn)} visibility="private" '
                           f'type="C_{tgt}" association="{aid}"{agg}>{mult_xml(eid, m)}</ownedAttribute>')
            for k, o in enumerate(ops):
                m = re.match(r"(\w+)\((.*)\): (.+)$", o)
                name, params, ret = m.groups()
                oid = f"{cid}_o{k}"
                ps = [p for p in re.split(r",\s*(?![^<]*>)", params) if p]
                body = "".join(f'<ownedParameter xmi:type="uml:Parameter" xmi:id="{oid}_p{j}" name={q(p.split(": ")[0])} '
                               f'direction="in" type="{tid(p.split(": ")[1])}"/>' for j, p in enumerate(ps))
                if ret != "void":
                    body += f'<ownedParameter xmi:type="uml:Parameter" xmi:id="{oid}_r" direction="return" type="{tid(ret)}"/>'
                out.append(f'<ownedOperation xmi:type="uml:Operation" xmi:id="{oid}" name={q(name)} '
                           f'visibility="public">{body}</ownedOperation>')
            out.append("</packagedElement>")
        for en, owner in ENUM_OWNER.items():
            if owner == g:
                lits = "".join(f'<ownedLiteral xmi:type="uml:EnumerationLiteral" xmi:id="E_{en}_{v}" name={q(v)}/>'
                               for v in E[en])
                out.append(f'<packagedElement xmi:type="uml:Enumeration" xmi:id="E_{en}" name={q(en)}>{lits}</packagedElement>')
        out.append("</packagedElement>")
    for i, (a, ma, b, mb, name, kind) in enumerate(R):
        if kind == "dep":
            out.append(f'<packagedElement xmi:type="uml:Dependency" xmi:id="D{i}" name={q(name)} '
                       f'client="C_{a}" supplier="C_{b}"/>')
            continue
        aid = f"A{i}"
        if orm:  # hai đầu đã nằm trong lớp (ownedAttribute)
            out.append(f'<packagedElement xmi:type="uml:Association" xmi:id="{aid}" name={q(name)} '
                       f'memberEnd="{aid}_a {aid}_b"/>')
            continue
        agg = ' aggregation="composite"' if kind == "comp" else ""
        out.append(f'<packagedElement xmi:type="uml:Association" xmi:id="{aid}" name={q(name)} memberEnd="{aid}_a {aid}_b">'
                   f'<ownedEnd xmi:type="uml:Property" xmi:id="{aid}_a" type="C_{a}" association="{aid}">'
                   f'{mult_xml(aid + "_a", ma)}</ownedEnd>'
                   f'<ownedEnd xmi:type="uml:Property" xmi:id="{aid}_b" type="C_{b}" association="{aid}"'
                   f'{agg}>{mult_xml(aid + "_b", mb)}</ownedEnd>'
                   "</packagedElement>")
    for i, (c, en) in enumerate(USES):
        out.append(f'<packagedElement xmi:type="uml:Usage" xmi:id="U{i}" client="C_{c}" supplier="E_{en}"/>')
    prims = "".join(f'<packagedElement xmi:type="uml:DataType" xmi:id="{v}" name={q(k)}/>' for k, v in types.items())
    return ('<?xml version="1.0" encoding="UTF-8"?>\n'
            '<xmi:XMI xmi:version="2.1" xmlns:xmi="http://schema.omg.org/spec/XMI/2.1" '
            'xmlns:uml="http://schema.omg.org/spec/UML/2.1">\n'
            '<uml:Model xmi:type="uml:Model" xmi:id="M" name="Smart Residence Platform — Biểu đồ lớp">\n'
            + "\n".join(out) + "\n"
            + f'<packagedElement xmi:type="uml:Package" xmi:id="PTYPES" name="Kiểu dữ liệu">{prims}</packagedElement>\n'
            + "</uml:Model>\n</xmi:XMI>\n")


# =============== Hình xem trước (Graphviz) ===============
def e(s):
    return html.escape(s, quote=False)


def node(c):
    attrs, ops = CLASSES[c]
    a = "".join(f"- {e(x)}<BR ALIGN=\"LEFT\"/>" for x in attrs) or " "
    o = "".join(f"+ {e(x)}<BR ALIGN=\"LEFT\"/>" for x in ops) or " "
    return (f'<<TABLE BORDER="0" CELLBORDER="1" CELLSPACING="0" CELLPADDING="4" BGCOLOR="#FFFFFF">'
            f'<TR><TD BGCOLOR="#FCE9C8"><B>{e(c)}</B></TD></TR>'
            f'<TR><TD ALIGN="LEFT" BALIGN="LEFT">{a}</TD></TR>'
            f'<TR><TD ALIGN="LEFT" BALIGN="LEFT">{o}</TD></TR></TABLE>>')


def enode(en):
    v = "".join(f"{e(x)}<BR ALIGN=\"LEFT\"/>" for x in E[en])
    return (f'<<TABLE BORDER="0" CELLBORDER="1" CELLSPACING="0" CELLPADDING="4" BGCOLOR="#FFFFFF">'
            f'<TR><TD BGCOLOR="#E4EEF9"><FONT POINT-SIZE="9">«enumeration»</FONT><BR/><B>{e(en)}</B></TD></TR>'
            f'<TR><TD ALIGN="LEFT" BALIGN="LEFT">{v}</TD></TR></TABLE>>')


def dot():
    o = ["digraph G {",
         'graph [fontname="Helvetica", label="Biểu đồ lớp — Smart Residence Platform\\n ", labelloc=t, fontsize=34, '
         'pad=0.5, nodesep=0.35, ranksep=0.8, newrank=true, splines=true];',
         'node [shape=plain, fontname="Helvetica", fontsize=11];',
         'edge [fontname="Helvetica", fontsize=10, arrowhead=none, labeldistance=1.8, labelangle=25];']
    for gi, (g, grp) in enumerate(G.items()):
        o.append(f'subgraph cluster_{gi} {{ label="{g}"; fontsize=18; style="rounded,dashed"; color="#999999"; margin=14;')
        for c in grp:
            o.append(f'  "{c}" [label={node(c)}];')
        for en, owner in ENUM_OWNER.items():
            if owner == g:
                o.append(f'  "{en}" [label={enode(en)}];')
        o.append("}")
    for a, ma, b, mb, name, kind in R:
        if kind == "dep":
            o.append(f'"{a}" -> "{b}" [label=" «use» {e(name)}", style=dashed, arrowhead=vee, constraint=false];')
            continue
        st = ", dir=back, arrowtail=diamond, arrowsize=1.2" if kind == "comp" else ""
        cross = ", constraint=false" if GROUP_OF[a] != GROUP_OF[b] else ""
        o.append(f'"{a}" -> "{b}" [label=" {e(name)}", taillabel="{ma}", headlabel="{mb}"{st}{cross}];')
    for top, bottom in (("Visitor", "Gate"), ("Parcel", "KhuVuc"), ("Lease", "SecurityCamera")):
        if top not in CLASSES or bottom not in CLASSES:
            continue
        o.append(f'"{top}" -> "{bottom}" [style=invis, minlen=2];')
    o.append("}")
    return "\n".join(o)


if __name__ == "__main__":
    (HERE / "bieu-do-lop.xmi").write_text(xmi())
    src = dot()
    for fmt in ("svg", "png"):
        extra = ["-Gdpi=120"] if fmt == "png" else []
        subprocess.run(["fdp", "-Gsplines=true", "-Gsep=+30", f"-T{fmt}", *extra, "-o", str(HERE / f"bieu-do-lop.{fmt}")], input=src, text=True, check=True)
    print(f"ok: {len(CLASSES)} lớp, {len(E)} enum, {len(R)} quan hệ")
