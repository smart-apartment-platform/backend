-- Ban doc cuc bo cua danh ba cu dan, dong bo qua resident.events (CQRS-lite, giong
-- apartment_read). Khoa chinh la user_id vi cau hoi duy nhat can tra loi la
-- "tai khoan dang dang nhap thuoc can ho nao".
CREATE TABLE billing.resident_read (
    user_id        UUID PRIMARY KEY,
    resident_id    UUID         NOT NULL,
    apartment_code VARCHAR(20)  NOT NULL,
    full_name      VARCHAR(100),
    status         VARCHAR(20)  NOT NULL,
    updated_at     TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX idx_resident_read_apartment ON billing.resident_read (apartment_code);
