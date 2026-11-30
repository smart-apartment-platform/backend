package vn.edu.srp.access.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;
import vn.edu.srp.access.service.AccessSecurityService;
import vn.edu.srp.access.service.DoorService;
import vn.edu.srp.access.service.FaceScanService;
import vn.edu.srp.access.service.ScanService;

/**
 * Mot lan ra/vao cong (bang `access.access_event` — xem V2__security_operations.sql).
 *
 * <p>MOT bang duy nhat cho ca hai nguon ghi: luong xac minh cua {@link AccessSecurityService}
 * (bao ve thao tac tay tren man hinh) va luong quet ma khach cua {@link ScanService}. Truoc khi
 * gop, moi ben co mot bang access_event rieng voi tu vung rieng (VAO/RA + CHO_PHEP/TU_CHOI so
 * voi IN/OUT + ALLOWED/DENIED); hai bang cung ten khong the cung ton tai, va hai log ra/vao
 * song song thi moi bao cao tong hop deu phai UNION. Tu vung chung la tu vung cua main.
 */
@Entity
@Table(name = "access_event")
public class AccessEvent {

    public static final String DECISION_ALLOWED = "ALLOWED";
    public static final String DECISION_DENIED = "DENIED";

    /** Danh dau hang do ScanService ghi — xem CHECK access_tu_choi_phai_co_ly_do o V5. */
    public static final String ACCESS_METHOD_GATE_SCAN = "GATE_SCAN";
    static final String SUBJECT_TYPE_VISITOR = "VISITOR";

    /** subject_name la NOT NULL, nhung ma khong tra cuu duoc thi chua biet khach la ai. */
    static final String SUBJECT_NAME_UNKNOWN = "KHONG XAC DINH";

    /** Danh dau hang do luong quet mat ghi — xem FaceScanService. */
    public static final String ACCESS_METHOD_FACE_SCAN = "FACE_SCAN";
    static final String SUBJECT_TYPE_RESIDENT = "RESIDENT";
    static final String SUBJECT_TYPE_UNKNOWN = "UNKNOWN";

    /** identifier la NOT NULL, nhung mat khong nhan ra thi chua biet la ai. */
    public static final String IDENTIFIER_UNKNOWN = "UNKNOWN";

    @Id private UUID id;
    @Column(name = "subject_type", nullable = false) private String subjectType;
    @Column(name = "subject_name", nullable = false) private String subjectName;
    @Column(nullable = false) private String identifier;
    @Column(name = "apartment_code") private String apartmentCode;
    @Column(name = "access_method", nullable = false) private String accessMethod;
    @Column(nullable = false) private String direction;
    @Column(nullable = false) private String decision;
    @Column(columnDefinition = "TEXT") private String note;
    @Column(name = "operator_id") private UUID operatorId;
    @Column(name = "occurred_at", nullable = false) private Instant occurredAt;

    /** Cong quet, chi luong ScanService dat — them boi V5__khach_vao_mot_lan.sql. */
    @Column(name = "gate") private String gate;

    /** Diem giong nhau cua lan quet — chi FACE_SCAN dien (V6). */
    @Column(name = "match_score") private Float matchScore;

    protected AccessEvent() { }

    public AccessEvent(String subjectType, String subjectName, String identifier, String apartmentCode,
                       String accessMethod, String direction, String decision, String note, UUID operatorId) {
        this.id = UUID.randomUUID();
        this.subjectType = subjectType;
        this.subjectName = subjectName;
        this.identifier = identifier;
        this.apartmentCode = apartmentCode;
        this.accessMethod = accessMethod;
        this.direction = direction;
        this.decision = decision;
        this.note = note;
        this.operatorId = operatorId;
        this.occurredAt = Instant.now();
    }

    private AccessEvent(String code, String visitorName, String apartmentCode, String direction,
                        String decision, String note, String gate, UUID guardId) {
        this(SUBJECT_TYPE_VISITOR, visitorName == null ? SUBJECT_NAME_UNKNOWN : visitorName,
                code, apartmentCode, ACCESS_METHOD_GATE_SCAN, direction, decision, note, guardId);
        this.gate = gate;
    }

    /** Ban ghi CHO PHEP — dung sau khi ScanService da kiem het thu tu spec muc 4.3. */
    public static AccessEvent allow(String code, String visitorName, String apartmentCode,
                                    String direction, String gate, UUID guardId) {
        return new AccessEvent(code, visitorName, apartmentCode, direction, DECISION_ALLOWED, null, gate, guardId);
    }

    /** Ban ghi TU CHOI kem ly do — moi lan tu choi deu phai ghi, day la tin hieu an ninh. */
    public static AccessEvent refuse(String code, String visitorName, String apartmentCode,
                                     String direction, String gate, UUID guardId, String reason) {
        return new AccessEvent(code, visitorName, apartmentCode, direction, DECISION_DENIED, reason, gate, guardId);
    }

    /**
     * Ban ghi mot lan quet mat. Nhan ra ai thi identifier la resident_id; khong
     * nhan ra thi dung IDENTIFIER_UNKNOWN va subject_type UNKNOWN.
     *
     * <p>matchScore luon la diem THAT, ke ca khi rat thap — do la du lieu FAR/FRR.
     */
    public static AccessEvent faceScan(String identifier, String subjectName, String apartmentCode,
                                       String direction, String decision, String note,
                                       Float matchScore, String gate, UUID operatorId) {
        boolean nhanRa = identifier != null && !IDENTIFIER_UNKNOWN.equals(identifier);
        AccessEvent su = new AccessEvent(
                nhanRa ? SUBJECT_TYPE_RESIDENT : SUBJECT_TYPE_UNKNOWN,
                subjectName == null ? SUBJECT_NAME_UNKNOWN : subjectName,
                nhanRa ? identifier : IDENTIFIER_UNKNOWN,
                apartmentCode, ACCESS_METHOD_FACE_SCAN, direction, decision, note, operatorId);
        su.gate = gate;
        su.matchScore = matchScore;
        return su;
    }

    /** Danh dau hang do bao ve mo cua tu xa — xem DoorService.moTay. */
    static final String ACCESS_METHOD_MANUAL_OPEN = "MANUAL_OPEN";
    static final String SUBJECT_TYPE_DOOR = "DOOR";

    /**
     * Bao ve mo cua tu xa. identifier = deviceId (biet chinh xac cua nao), chieu luon IN vi
     * mo tay khong biet nguoi di vao hay di ra, note = ly do bao ve nhap.
     */
    public static AccessEvent moTay(String deviceId, String tenCua, String gate, String lyDo, UUID operatorId) {
        AccessEvent e = new AccessEvent(SUBJECT_TYPE_DOOR, tenCua == null ? deviceId : tenCua, deviceId, null,
                ACCESS_METHOD_MANUAL_OPEN, "IN", DECISION_ALLOWED, lyDo, operatorId);
        e.gate = gate;
        return e;
    }

    public UUID getId() { return id; }
    public String getSubjectType() { return subjectType; }
    public String getSubjectName() { return subjectName; }
    public String getIdentifier() { return identifier; }
    public String getApartmentCode() { return apartmentCode; }
    public String getAccessMethod() { return accessMethod; }
    public String getDirection() { return direction; }
    public String getDecision() { return decision; }
    public String getNote() { return note; }
    public UUID getOperatorId() { return operatorId; }
    public String getGate() { return gate; }
    public Float getMatchScore() { return matchScore; }
    public Instant getOccurredAt() { return occurredAt; }
}
