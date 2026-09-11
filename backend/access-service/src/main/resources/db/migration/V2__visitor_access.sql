-- Ban sao cuc bo tu visitor.events (muc 5.2). Cong doi chieu o day, KHONG goi sang residence.
CREATE TABLE visitor_read (
    ma             VARCHAR(16)  PRIMARY KEY,
    ho_ten         VARCHAR(100) NOT NULL,
    apartment_code VARCHAR(20)  NOT NULL,
    bien_so_xe     VARCHAR(20),
    hieu_luc_tu    TIMESTAMPTZ  NOT NULL,
    hieu_luc_den   TIMESTAMPTZ  NOT NULL,
    da_huy         BOOLEAN      NOT NULL DEFAULT false
);

CREATE TABLE access_event (
    id           UUID         PRIMARY KEY,
    visitor_ma   VARCHAR(16),                 -- NULL danh cho su kien cua cu dan (giai doan 2)
    huong        VARCHAR(10)  NOT NULL,       -- VAO | RA
    ket_qua      VARCHAR(20)  NOT NULL,       -- CHO_PHEP | TU_CHOI
    ly_do        VARCHAR(200),                -- bat buoc khi TU_CHOI
    cong         VARCHAR(50),
    bao_ve_id    UUID,
    xay_ra_luc   TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT access_huong_hop_le  CHECK (huong  IN ('VAO', 'RA')),
    CONSTRAINT access_ket_qua_hop_le CHECK (ket_qua IN ('CHO_PHEP', 'TU_CHOI')),
    -- Tu choi ma khong ghi ly do thi ban ghi vo dung: nguoi doc lich su khong biet
    -- chuyen gi da xay ra, va bao ve khong giai thich duoc cho khach.
    CONSTRAINT access_tu_choi_phai_co_ly_do
        CHECK (ket_qua = 'CHO_PHEP' OR ly_do IS NOT NULL)
);

CREATE INDEX idx_access_visitor ON access_event (visitor_ma) WHERE visitor_ma IS NOT NULL;
CREATE INDEX idx_access_thoi_gian ON access_event (xay_ra_luc DESC);
