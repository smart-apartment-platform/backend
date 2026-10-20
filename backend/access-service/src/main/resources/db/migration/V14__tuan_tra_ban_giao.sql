-- Tuan tra sprint 3 (spec 2026-10-20 Q4): bien ban ban giao ca.
-- noi_dung la JSON CHUP LAI luc giao (tien do, diem co van de, su co dang mo) — khong doi theo du lieu sau.
-- nhan_ngay/nhan_ca_truc_id = ca ke tiep cung khu vuc tinh luc giao; null = khong co ca sau.
CREATE TABLE ban_giao (
    id                 UUID PRIMARY KEY,
    phan_cong_giao_id  UUID          NOT NULL REFERENCES phan_cong (id),
    khu_vuc_id         UUID          NOT NULL REFERENCES khu_vuc (id),
    nhan_ngay          DATE,
    nhan_ca_truc_id    UUID          REFERENCES ca_truc (id),
    ghi_chu            VARCHAR(1000),
    noi_dung           TEXT          NOT NULL,
    giao_luc           TIMESTAMPTZ   NOT NULL,
    phan_cong_nhan_id  UUID          REFERENCES phan_cong (id),
    nguoi_nhan_ten     VARCHAR(150),
    nhan_luc           TIMESTAMPTZ,
    CONSTRAINT ban_giao_mot_phan_cong UNIQUE (phan_cong_giao_id),
    CONSTRAINT ban_giao_o_nhan_du CHECK ((nhan_ngay IS NULL) = (nhan_ca_truc_id IS NULL)),
    CONSTRAINT ban_giao_nhan_du CHECK ((phan_cong_nhan_id IS NULL) = (nhan_luc IS NULL))
);

CREATE INDEX idx_ban_giao_cho_nhan ON ban_giao (khu_vuc_id, nhan_ngay) WHERE phan_cong_nhan_id IS NULL;
