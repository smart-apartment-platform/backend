-- Danh muc loai phi. Xoa mem bang `active` chu KHONG DELETE: hoa don cu con tham chieu.
CREATE TABLE billing.fee_type (
    code       VARCHAR(30)  PRIMARY KEY,
    name       VARCHAR(100) NOT NULL,
    unit       VARCHAR(20)  NOT NULL,
    unit_price BIGINT       NOT NULL DEFAULT 0 CHECK (unit_price >= 0),
    active     BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);

INSERT INTO billing.fee_type (code, name, unit, unit_price) VALUES
    ('MANAGEMENT', 'Phi quan ly', 'thang', 0),
    ('PARKING',    'Phi gui xe',  'xe',    0),
    ('ELECTRIC',   'Phi dien',    'kWh',   0),
    ('WATER',      'Phi nuoc',    'm3',    0),
    ('SERVICE',    'Phi dich vu', 'thang', 0),
    ('OTHER',      'Phi khac',    'lan',   0);

ALTER TABLE billing.invoice_item
    ADD COLUMN fee_type_code VARCHAR(30) REFERENCES billing.fee_type(code);

-- Du lieu cu chua phan loai: gan OTHER de khong co dong nao khong loai.
UPDATE billing.invoice_item SET fee_type_code = 'OTHER' WHERE fee_type_code IS NULL;
ALTER TABLE billing.invoice_item ALTER COLUMN fee_type_code SET NOT NULL;
