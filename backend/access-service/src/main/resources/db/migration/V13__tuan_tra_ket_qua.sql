-- Tuan tra sprint 2 (spec 2026-10-20 muc 3): ket qua kiem tra tung diem trong mot phan cong.
-- Ghi lai cung diem trong cung phan cong = cap nhat (unique).
CREATE TABLE ket_qua_kiem_tra (
    id                UUID PRIMARY KEY,
    phan_cong_id      UUID          NOT NULL REFERENCES phan_cong (id),
    diem_kiem_tra_id  UUID          NOT NULL REFERENCES diem_kiem_tra (id),
    trang_thai        VARCHAR(10)   NOT NULL,
    ghi_chu           VARCHAR(1000),
    anh_url           VARCHAR(300),
    kiem_tra_luc      TIMESTAMPTZ   NOT NULL,
    CONSTRAINT ket_qua_kiem_tra_unique UNIQUE (phan_cong_id, diem_kiem_tra_id),
    CONSTRAINT ket_qua_kiem_tra_trang_thai CHECK (trang_thai IN ('OK', 'VAN_DE')),
    -- Co van de thi bat buoc ghi chu va anh (Q2) — chot o DB, khong chi o service.
    CONSTRAINT ket_qua_kiem_tra_van_de_du CHECK (
        trang_thai = 'OK' OR (ghi_chu IS NOT NULL AND btrim(ghi_chu) <> '' AND anh_url IS NOT NULL))
);

CREATE INDEX idx_ket_qua_kiem_tra_phan_cong ON ket_qua_kiem_tra (phan_cong_id);
