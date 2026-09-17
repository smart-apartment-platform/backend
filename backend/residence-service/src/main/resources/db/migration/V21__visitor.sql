CREATE TABLE visitor (
    id             UUID         PRIMARY KEY,
    ma             VARCHAR(16)  NOT NULL UNIQUE,   -- chuoi trong QR, xem 4.1
    ho_ten         VARCHAR(100) NOT NULL,
    so_dien_thoai  VARCHAR(20),
    bien_so_xe     VARCHAR(20),
    apartment_code VARCHAR(20)  NOT NULL,
    nguoi_moi_id   UUID,                           -- resident.id; NULL khi bao ve tao
    tao_boi        VARCHAR(20)  NOT NULL,          -- CU_DAN | BAO_VE
    hieu_luc_tu    TIMESTAMPTZ  NOT NULL,
    hieu_luc_den   TIMESTAMPTZ  NOT NULL,
    trang_thai     VARCHAR(20)  NOT NULL,          -- HIEU_LUC | DA_HUY
    ghi_chu        VARCHAR(500),
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT visitor_trang_thai_hop_le CHECK (trang_thai IN ('HIEU_LUC', 'DA_HUY')),
    CONSTRAINT visitor_tao_boi_hop_le    CHECK (tao_boi IN ('CU_DAN', 'BAO_VE')),
    -- Khoang hieu luc phai co huong. Khong co rang buoc nay thi mot luot "het han truoc
    -- khi bat dau" se lot xuong DB va khong bao gio dung duoc, cung khong ai biet vi sao.
    CONSTRAINT visitor_khoang_hieu_luc    CHECK (hieu_luc_den > hieu_luc_tu)
);

CREATE INDEX idx_visitor_apartment ON visitor (apartment_code);
CREATE INDEX idx_visitor_nguoi_moi ON visitor (nguoi_moi_id) WHERE nguoi_moi_id IS NOT NULL;
