-- Khan cap (spec 2026-10-05): cu dan bao, bao ve tiep nhan va dong ca.
-- Can ho/tang/ten/SDT chup lai luc bao: ho so cu dan doi ve sau khong lam sai lich su.
CREATE TABLE emergency (
    id               UUID PRIMARY KEY,
    type             VARCHAR(20)  NOT NULL,
    note             VARCHAR(500),
    apartment_code   VARCHAR(20)  NOT NULL,
    block            VARCHAR(10),
    floor            SMALLINT,
    reporter_user_id UUID         NOT NULL,
    reporter_name    VARCHAR(150) NOT NULL,
    reporter_phone   VARCHAR(20),
    status           VARCHAR(20)  NOT NULL DEFAULT 'NEW',
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    acknowledged_at  TIMESTAMPTZ,
    acknowledged_by  UUID,
    resolved_at      TIMESTAMPTZ,
    resolved_by      UUID,
    resolution_note  VARCHAR(1000),
    cancelled_at     TIMESTAMPTZ,
    CONSTRAINT emergency_loai CHECK (type IN ('FIRE', 'MEDICAL', 'SECURITY', 'GAS_LEAK', 'OTHER')),
    CONSTRAINT emergency_trang_thai CHECK (status IN ('NEW', 'ACKNOWLEDGED', 'RESOLVED', 'CANCELLED')),
    -- Da qua buoc tiep nhan thi phai biet ai va luc nao — khong thi khong do duoc thoi gian phan hoi.
    CONSTRAINT emergency_tiep_nhan_co_moc CHECK (
        status NOT IN ('ACKNOWLEDGED', 'RESOLVED')
        OR (acknowledged_at IS NOT NULL AND acknowledged_by IS NOT NULL)),
    CONSTRAINT emergency_dong_ca_co_moc CHECK (
        status <> 'RESOLVED' OR (resolved_at IS NOT NULL AND resolved_by IS NOT NULL)),
    CONSTRAINT emergency_huy_co_moc CHECK (status <> 'CANCELLED' OR cancelled_at IS NOT NULL)
);

-- Poll 3 giay cua bao ve: "moi ca dang mo, ca moi nhat/cu nhat".
CREATE INDEX emergency_trang_thai_tao_luc ON emergency (status, created_at);

-- Chot chan cho "mot nguoi mot ca dang mo": bam dup hai request song song thi kiem tra
-- trong service khong chan duoc, rang buoc nay moi chan.
CREATE UNIQUE INDEX emergency_mot_ca_mo_moi_nguoi ON emergency (reporter_user_id)
    WHERE status IN ('NEW', 'ACKNOWLEDGED');
