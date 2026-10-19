-- Cua tu dong (spec 2026-10-18): thiet bi cua tu khai bao qua MQTT, camera ghep voi cua theo
-- loi di (gate, direction), canh bao cua mat ket noi khong gan voi access_event nao.
CREATE TABLE door_device (
    id             UUID PRIMARY KEY,
    device_id      VARCHAR(40)  NOT NULL,
    ten            VARCHAR(120),
    trang_thai     VARCHAR(20)  NOT NULL,
    truc_tuyen     BOOLEAN      NOT NULL DEFAULT FALSE,
    dang_khoa      BOOLEAN,
    cua_dang_mo    BOOLEAN,
    firmware       VARCHAR(40),
    ip             VARCHAR(60),
    lan_cuoi_thay  TIMESTAMPTZ,
    tao_luc        TIMESTAMPTZ  NOT NULL,
    cap_nhat_luc   TIMESTAMPTZ  NOT NULL,
    CONSTRAINT door_device_trang_thai CHECK (trang_thai IN ('CHO_DUYET', 'HOAT_DONG', 'VO_HIEU')),
    CONSTRAINT door_device_hoat_dong_co_ten CHECK (trang_thai <> 'HOAT_DONG' OR ten IS NOT NULL)
);
CREATE UNIQUE INDEX ux_door_device_device_id ON door_device (device_id);

-- Dong cu la du lieu nhap tay chua dung toi: KIOSK + CONG_CHINH/IN, khong ghep cua.
ALTER TABLE security_camera
    ADD COLUMN type           VARCHAR(10) NOT NULL DEFAULT 'KIOSK',
    ADD COLUMN rtsp_url       VARCHAR(300),
    ADD COLUMN gate           VARCHAR(50) NOT NULL DEFAULT 'CONG_CHINH',
    ADD COLUMN direction      VARCHAR(3)  NOT NULL DEFAULT 'IN',
    ADD COLUMN door_id        UUID REFERENCES door_device (id),
    ADD COLUMN truc_tuyen     BOOLEAN     NOT NULL DEFAULT FALSE,
    ADD COLUMN khung_cuoi_luc TIMESTAMPTZ,
    ADD CONSTRAINT security_camera_type CHECK (type IN ('RTSP', 'KIOSK')),
    ADD CONSTRAINT security_camera_rtsp_co_url CHECK (type <> 'RTSP' OR rtsp_url IS NOT NULL),
    ADD CONSTRAINT security_camera_direction CHECK (direction IN ('IN', 'OUT'));
CREATE INDEX idx_security_camera_loi_di ON security_camera (gate, direction) WHERE door_id IS NOT NULL;

ALTER TABLE security_alert ALTER COLUMN access_event_id DROP NOT NULL;
ALTER TABLE security_alert DROP CONSTRAINT security_alert_loai;
ALTER TABLE security_alert ADD CONSTRAINT security_alert_loai
    CHECK (loai IN ('NGUOI_LA', 'XE_CHUA_DANG_KY', 'KHONG_DU_QUYEN', 'CUA_MAT_KET_NOI'));
