-- Buoc duyet cho luot khach (spec 2026-10-02 muc 3). HET_HAN va "da vao/dang trong toa/da ve"
-- van SUY RA, khong luu (spec 2026-09-11 muc 2.2).

ALTER TABLE visitor DROP CONSTRAINT visitor_trang_thai_hop_le;

ALTER TABLE visitor
    ADD COLUMN cach_duyet     VARCHAR(20),
    ADD COLUMN nguoi_duyet_id UUID,          -- user id; khong khoa ngoai, cung ly do nguoi_moi_id
    ADD COLUMN duyet_luc      TIMESTAMPTZ,
    ADD COLUMN ly_do_tu_choi  VARCHAR(500);

-- Ghi chu luc tao (<= 500) + " · " + ghi chu bao ve ghi de (<= 400) phai vua.
ALTER TABLE visitor ALTER COLUMN ghi_chu TYPE VARCHAR(1000);

-- Luot HIEU_LUC tao truoc khi co buoc duyet: coi nhu quan ly da duyet, de khong vi pham
-- visitor_hieu_luc_phai_co_nguoi_duyet ben duoi.
UPDATE visitor SET cach_duyet = 'QUAN_LY', duyet_luc = created_at WHERE trang_thai = 'HIEU_LUC';

ALTER TABLE visitor ALTER COLUMN trang_thai SET DEFAULT 'CHO_DUYET';

ALTER TABLE visitor
    ADD CONSTRAINT visitor_trang_thai_hop_le
        CHECK (trang_thai IN ('CHO_DUYET', 'HIEU_LUC', 'TU_CHOI', 'DA_HUY')),
    ADD CONSTRAINT visitor_cach_duyet_hop_le
        CHECK (cach_duyet IS NULL OR cach_duyet IN ('QUAN_LY', 'CU_DAN', 'BAO_VE_GOI_DIEN')),
    -- Khong ton tai luot "co hieu luc ma khong biet ai cho".
    ADD CONSTRAINT visitor_hieu_luc_phai_co_nguoi_duyet
        CHECK (trang_thai <> 'HIEU_LUC' OR (cach_duyet IS NOT NULL AND duyet_luc IS NOT NULL)),
    -- Bao ve ghi de phai de lai dau vet ai da dong y qua dien thoai.
    ADD CONSTRAINT visitor_ghi_de_phai_co_ghi_chu
        CHECK (cach_duyet IS DISTINCT FROM 'BAO_VE_GOI_DIEN' OR ghi_chu IS NOT NULL);
