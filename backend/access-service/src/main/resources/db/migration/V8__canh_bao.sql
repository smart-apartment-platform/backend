-- Canh bao tu dong (spec 2026-10-06): may sinh tu access_event DENIED do he thong quyet dinh.
-- KHONG co FK toi access_event: nhat ky ra vao bi xoa sau 30 ngay, canh bao giu 90 ngay.
CREATE TABLE security_alert (
    id               UUID PRIMARY KEY,
    loai             VARCHAR(30)  NOT NULL,
    muc_do           VARCHAR(20)  NOT NULL,
    dinh_danh        VARCHAR(120) NOT NULL,
    ten_doi_tuong    VARCHAR(150),
    can_ho           VARCHAR(50),
    cong             VARCHAR(50),
    mo_ta            TEXT         NOT NULL,
    access_event_id  UUID         NOT NULL,
    so_lan           INT          NOT NULL DEFAULT 1,
    lan_dau          TIMESTAMPTZ  NOT NULL,
    lan_cuoi         TIMESTAMPTZ  NOT NULL,
    trang_thai       VARCHAR(20)  NOT NULL,
    incident_id      UUID,
    nguoi_xu_ly      UUID,
    xu_ly_luc        TIMESTAMPTZ,
    ghi_chu          VARCHAR(500),
    CONSTRAINT security_alert_loai CHECK (loai IN ('NGUOI_LA', 'XE_CHUA_DANG_KY', 'KHONG_DU_QUYEN')),
    CONSTRAINT security_alert_muc_do CHECK (muc_do IN ('CAO', 'TRUNG_BINH')),
    CONSTRAINT security_alert_trang_thai CHECK (trang_thai IN ('MOI', 'DA_XU_LY', 'DA_CHUYEN_SU_CO')),
    CONSTRAINT security_alert_so_lan CHECK (so_lan >= 1)
);

CREATE INDEX idx_security_alert_trang_thai ON security_alert (trang_thai, lan_cuoi DESC);
CREATE INDEX idx_security_alert_gop ON security_alert (loai, dinh_danh, cong, lan_cuoi DESC);
