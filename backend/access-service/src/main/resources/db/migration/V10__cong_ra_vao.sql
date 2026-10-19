-- Cong ra vao (plan 2026-10-19 cong-ra-vao): tach camera quet mat khoi camera an ninh.
-- Cong (gate) co 0..1 bo cua va 0..n camera quet mat (gate_camera). ma cong la gia tri ghi
-- vao access_event.gate, sinh mot lan tu ten va khong doi.
CREATE TABLE gate (
    id            UUID PRIMARY KEY,
    ten           VARCHAR(120) NOT NULL,
    ma            VARCHAR(50)  NOT NULL,
    door_id       UUID REFERENCES door_device (id),
    tao_luc       TIMESTAMPTZ  NOT NULL,
    cap_nhat_luc  TIMESTAMPTZ  NOT NULL
);
CREATE UNIQUE INDEX ux_gate_ten ON gate (LOWER(ten));
CREATE UNIQUE INDEX ux_gate_ma ON gate (ma);
CREATE UNIQUE INDEX ux_gate_door ON gate (door_id) WHERE door_id IS NOT NULL;

CREATE TABLE gate_camera (
    id              UUID PRIMARY KEY,
    gate_id         UUID         NOT NULL REFERENCES gate (id) ON DELETE CASCADE,
    ten             VARCHAR(120) NOT NULL,
    loai            VARCHAR(10)  NOT NULL,
    rtsp_url        VARCHAR(300),
    direction       VARCHAR(3)   NOT NULL,
    truc_tuyen      BOOLEAN      NOT NULL DEFAULT FALSE,
    khung_cuoi_luc  TIMESTAMPTZ,
    tao_luc         TIMESTAMPTZ  NOT NULL,
    CONSTRAINT gate_camera_loai CHECK (loai IN ('KIOSK', 'RTSP')),
    CONSTRAINT gate_camera_direction CHECK (direction IN ('IN', 'OUT')),
    CONSTRAINT gate_camera_rtsp_co_url CHECK (loai <> 'RTSP' OR rtsp_url IS NOT NULL)
);
CREATE INDEX idx_gate_camera_gate ON gate_camera (gate_id);

-- Chuyen du lieu V9: camera da ghep cua hoac loai RTSP la camera quet mat -> sang gate_camera
-- (GIU NGUYEN id: ai-service va luot cho dang tham chieu id nay). Camera KIOSK chua ghep cua
-- khong phan biet duoc voi camera giam sat nen o lai security_camera.
--
-- Moi cong lay cua dau tien tim thay (camera tao som nhat). V9 cho mot cua ghep nhieu loi di
-- nen mot cua co the roi vao nhieu cong: chi cong co ma nho nhat giu cua (unique door_id).
-- Ten cong = ten cua (hoac ma); trung ten (khong phan biet hoa thuong) thi them "(ma)".
WITH chuyen AS (
    SELECT * FROM security_camera WHERE door_id IS NOT NULL OR type = 'RTSP'
), cua_moi_cong AS (
    SELECT DISTINCT ON (gate) gate AS ma, door_id
    FROM chuyen WHERE door_id IS NOT NULL
    ORDER BY gate, created_at, id
), cua_mot_cong AS (
    SELECT DISTINCT ON (door_id) ma, door_id
    FROM cua_moi_cong
    ORDER BY door_id, ma
), du_kien AS (
    SELECT g.ma, u.door_id, COALESCE(NULLIF(BTRIM(d.ten), ''), g.ma) AS ten
    FROM (SELECT DISTINCT gate AS ma FROM chuyen) g
    LEFT JOIN cua_mot_cong u ON u.ma = g.ma
    LEFT JOIN door_device d ON d.id = u.door_id
)
INSERT INTO gate (id, ten, ma, door_id, tao_luc, cap_nhat_luc)
SELECT gen_random_uuid(),
       CASE WHEN ROW_NUMBER() OVER (PARTITION BY LOWER(ten) ORDER BY ma) = 1 THEN ten
            ELSE LEFT(ten, 117 - LENGTH(ma)) || ' (' || ma || ')' END,
       ma, door_id, now(), now()
FROM du_kien;

INSERT INTO gate_camera (id, gate_id, ten, loai, rtsp_url, direction, truc_tuyen, khung_cuoi_luc, tao_luc)
SELECT c.id, g.id, LEFT(c.name, 120), c.type,
       CASE WHEN c.type = 'RTSP' THEN c.rtsp_url END,
       c.direction, c.truc_tuyen, c.khung_cuoi_luc, c.created_at
FROM security_camera c
JOIN gate g ON g.ma = c.gate
WHERE c.door_id IS NOT NULL OR c.type = 'RTSP';

DELETE FROM security_camera WHERE door_id IS NOT NULL OR type = 'RTSP';

-- Camera an ninh tro lai dung hinh dang V3: chi giam sat, khong lien quan cong/cua.
DROP INDEX IF EXISTS idx_security_camera_loi_di;
ALTER TABLE security_camera
    DROP CONSTRAINT IF EXISTS security_camera_type,
    DROP CONSTRAINT IF EXISTS security_camera_rtsp_co_url,
    DROP CONSTRAINT IF EXISTS security_camera_direction,
    DROP COLUMN type,
    DROP COLUMN rtsp_url,
    DROP COLUMN gate,
    DROP COLUMN direction,
    DROP COLUMN door_id,
    DROP COLUMN truc_tuyen,
    DROP COLUMN khung_cuoi_luc;
