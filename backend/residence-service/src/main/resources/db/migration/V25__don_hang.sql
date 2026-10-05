-- Don hang ship bao ve nhan ho (spec 2026-10-04-don-hang-ship-design.md muc 3).
-- Mot dong = mot lan bao ve nhan hang cho MOT cu dan, kem so kien.

CREATE TABLE parcel (
    id                UUID PRIMARY KEY,
    -- Khong dat khoa ngoai toi resident: don la ban ghi lich su, xoa cu dan khong duoc xoa
    -- theo dau vet ai da nhan hang gi (cung ly do visitor.nguoi_moi_id).
    resident_id       UUID         NOT NULL,
    recipient_user_id UUID         NOT NULL,   -- tai khoan nguoi nhan, chup luc tao
    resident_name     VARCHAR(100) NOT NULL,   -- chup luc tao, de liet ke/tim khong phai join
    apartment_code    VARCHAR(20)  NOT NULL,   -- chup luc tao
    quantity          INT          NOT NULL,
    note              VARCHAR(255),
    status            VARCHAR(20)  NOT NULL DEFAULT 'WAITING',
    received_by       UUID         NOT NULL,   -- user id bao ve tao
    received_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    requested_at      TIMESTAMPTZ,             -- luc cu dan bam "Xac nhan lay hang"
    closed_by         UUID,                    -- bao ve giao hoac huy
    closed_at         TIMESTAMPTZ,
    CONSTRAINT parcel_quantity_hop_le CHECK (quantity BETWEEN 1 AND 99),
    CONSTRAINT parcel_status_hop_le
        CHECK (status IN ('WAITING', 'REQUESTED', 'PICKED_UP', 'CANCELLED')),
    CONSTRAINT parcel_requested_phai_co_luc
        CHECK (status <> 'REQUESTED' OR requested_at IS NOT NULL),
    -- Don da dong phai biet ai dong va luc nao.
    CONSTRAINT parcel_dong_phai_co_nguoi
        CHECK (status NOT IN ('PICKED_UP', 'CANCELLED') OR (closed_by IS NOT NULL AND closed_at IS NOT NULL))
);

-- Cu dan xem don cua minh theo trang thai.
CREATE INDEX idx_parcel_recipient_status ON parcel (recipient_user_id, status);
-- Bao ve hoi don REQUESTED moi 5 giay.
CREATE INDEX idx_parcel_status_received ON parcel (status, received_at);
