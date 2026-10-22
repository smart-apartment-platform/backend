-- Tuan tra & ca truc, sprint 1 (spec 2026-10-20): khu vuc, diem kiem tra, ca truc, phan cong.
-- Khong xoa cung khu vuc/diem/ca: chi dang_dung = false de bao cao cu van dung.
CREATE TABLE khu_vuc (
    id         UUID PRIMARY KEY,
    ten        VARCHAR(100) NOT NULL,
    mo_ta      VARCHAR(500),
    dang_dung  BOOLEAN      NOT NULL DEFAULT TRUE,
    tao_luc    TIMESTAMPTZ  NOT NULL
);
CREATE UNIQUE INDEX ux_khu_vuc_ten ON khu_vuc (LOWER(ten));

CREATE TABLE diem_kiem_tra (
    id          UUID PRIMARY KEY,
    khu_vuc_id  UUID         NOT NULL REFERENCES khu_vuc (id),
    ten         VARCHAR(150) NOT NULL,
    huong_dan   VARCHAR(500),
    thu_tu      INT          NOT NULL DEFAULT 0,
    dang_dung   BOOLEAN      NOT NULL DEFAULT TRUE,
    CONSTRAINT diem_kiem_tra_thu_tu CHECK (thu_tu >= 0)
);
CREATE UNIQUE INDEX ux_diem_kiem_tra_ten ON diem_kiem_tra (khu_vuc_id, LOWER(ten));

-- gio_ket_thuc < gio_bat_dau = ca qua dem (22:00-06:00).
CREATE TABLE ca_truc (
    id            UUID PRIMARY KEY,
    ten           VARCHAR(50) NOT NULL,
    gio_bat_dau   TIME        NOT NULL,
    gio_ket_thuc  TIME        NOT NULL,
    dang_dung     BOOLEAN     NOT NULL DEFAULT TRUE,
    CONSTRAINT ca_truc_khac_gio CHECK (gio_bat_dau <> gio_ket_thuc)
);
CREATE UNIQUE INDEX ux_ca_truc_ten ON ca_truc (LOWER(ten));

-- ngay = ngay BAT DAU ca. bao_ve_ten chup lai luc phan cong: access-service khong doc identity.
CREATE TABLE phan_cong (
    id          UUID PRIMARY KEY,
    ngay        DATE         NOT NULL,
    ca_truc_id  UUID         NOT NULL REFERENCES ca_truc (id),
    khu_vuc_id  UUID         NOT NULL REFERENCES khu_vuc (id),
    bao_ve_id   UUID         NOT NULL,
    bao_ve_ten  VARCHAR(150) NOT NULL,
    tao_luc     TIMESTAMPTZ  NOT NULL,
    CONSTRAINT phan_cong_unique UNIQUE (ngay, ca_truc_id, khu_vuc_id, bao_ve_id)
);

CREATE INDEX idx_phan_cong_ngay ON phan_cong (ngay);
CREATE INDEX idx_phan_cong_bao_ve ON phan_cong (bao_ve_id, ngay);
