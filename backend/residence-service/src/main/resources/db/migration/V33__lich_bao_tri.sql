-- Lich bao tri / cat dien / cat nuoc do ban quan ly dang, cu dan xem theo pham vi (toan toa, toa, can ho).
CREATE TABLE maintenance_schedule (
    id UUID PRIMARY KEY,
    loai VARCHAR(20) NOT NULL,
    tieu_de VARCHAR(200) NOT NULL,
    noi_dung VARCHAR(2000),
    bat_dau TIMESTAMPTZ NOT NULL,
    ket_thuc TIMESTAMPTZ NOT NULL,
    pham_vi VARCHAR(10) NOT NULL,
    toa VARCHAR(10),
    apartment_code VARCHAR(20),
    tao_boi UUID NOT NULL,
    tao_luc TIMESTAMPTZ NOT NULL DEFAULT now(),
    huy_luc TIMESTAMPTZ,
    CONSTRAINT maintenance_schedule_loai_check CHECK (loai IN ('BAO_TRI', 'CAT_DIEN', 'CAT_NUOC', 'KHAC')),
    CONSTRAINT maintenance_schedule_pham_vi_check CHECK (pham_vi IN ('TOAN_TOA', 'TOA', 'CAN_HO')),
    CONSTRAINT maintenance_schedule_thoi_gian_check CHECK (ket_thuc > bat_dau),
    CONSTRAINT maintenance_schedule_pham_vi_cot_check CHECK (
        pham_vi = 'TOAN_TOA'
        OR (pham_vi = 'TOA' AND toa IS NOT NULL)
        OR (pham_vi = 'CAN_HO' AND apartment_code IS NOT NULL)
    )
);
CREATE INDEX idx_maintenance_schedule_ket_thuc ON maintenance_schedule (ket_thuc);
