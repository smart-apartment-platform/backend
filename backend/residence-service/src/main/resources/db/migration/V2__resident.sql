-- =============================================================================
-- Muc 6.2: schema `residence` giu residents, apartments, vehicles, visitors.
-- Migration nay dung bang dau tien: cu dan.
-- =============================================================================

CREATE TABLE resident (
    id             UUID         PRIMARY KEY,
    full_name      VARCHAR(100) NOT NULL,
    block          VARCHAR(10)  NOT NULL,   -- "A1", "B2"
    apartment_code VARCHAR(20)  NOT NULL,   -- "A1-101"
    phone          VARCHAR(20),
    email          VARCHAR(150),

    -- CCCD/CMND la khoa tu nhien: mot nguoi chi co mot so. UNIQUE o day chan
    -- trung lap ngay tu tang database, khong phu thuoc vao viec tang dich vu
    -- co kiem tra hay khong.
    id_card        VARCHAR(20)  NOT NULL UNIQUE,

    gender         VARCHAR(10)  NOT NULL,
    status         VARCHAR(20)  NOT NULL,
    join_date      DATE         NOT NULL,
    avatar_url     VARCHAR(500),
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),

    -- Chot chan cuoi: tang dich vu co kiem tra gia tri hop le, nhung neu co ai
    -- ghi thang vao database thi rang buoc nay van giu du lieu sach.
    CONSTRAINT resident_gender_hop_le CHECK (gender IN ('MALE', 'FEMALE')),
    CONSTRAINT resident_status_hop_le CHECK (status IN ('ACTIVE', 'MOVED_OUT'))
);

-- Hai truy van hay dung nhat cua man hinh danh ba: loc theo toa va theo trang thai.
CREATE INDEX idx_resident_block ON resident (block);
CREATE INDEX idx_resident_status ON resident (status);
