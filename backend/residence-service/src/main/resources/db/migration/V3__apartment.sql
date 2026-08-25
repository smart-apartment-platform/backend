-- =============================================================================
-- Can ho (muc 6.2). Ma can ho theo dinh dang <toa>-<so>, vi du "A1-101" — trung
-- voi cot apartment_code cua bang resident da co du lieu that.
-- =============================================================================

CREATE TABLE apartment (
    id           UUID         PRIMARY KEY,

    -- Khoa tu nhien: moi toa nha chi co mot can mang ma nay.
    code         VARCHAR(20)  NOT NULL UNIQUE,

    block        VARCHAR(10)  NOT NULL,
    floor        SMALLINT     NOT NULL,
    area_sqm     NUMERIC(6,1) NOT NULL,
    bedrooms     SMALLINT     NOT NULL,
    bathrooms    SMALLINT     NOT NULL,
    status       VARCHAR(20)  NOT NULL,

    -- Luu DU so tien VND, khong luu "nghin dong". Don vi ngam la nguon loi kinh dien:
    -- 3500 la 3.500 dong hay 3.500.000 dong? Giao dien tu chia khi hien thi.
    monthly_fee  BIGINT       NOT NULL DEFAULT 0,

    note         VARCHAR(500),
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT apartment_status_hop_le CHECK (status IN ('OCCUPIED', 'VACANT', 'MAINTENANCE')),
    CONSTRAINT apartment_floor_duong   CHECK (floor > 0),
    CONSTRAINT apartment_dien_tich_duong CHECK (area_sqm > 0),
    CONSTRAINT apartment_phi_khong_am  CHECK (monthly_fee >= 0)
);

CREATE INDEX idx_apartment_block ON apartment (block);
CREATE INDEX idx_apartment_status ON apartment (status);

-- CO Y KHONG dat khoa ngoai tu resident.apartment_code toi apartment.code:
-- hai bang cung schema nhung du lieu cu dan da ton tai truoc, va co the co cu dan
-- khai bao can ho chua duoc nhap vao danh muc. Rang buoc cung se lam viec nhap lieu
-- ket cung theo thu tu. Danh sach nguoi o cua mot can duoc SUY RA tu resident, khong
-- luu lap o day.
