-- P0-4: hop dong thue can ho. apartment_code khong dat khoa ngoai (cung ly do V3__apartment.sql),
-- service kiem tra ton tai va khoa dong can ho de chan hai hop dong ACTIVE chong thoi gian.
CREATE TABLE lease (
    id UUID PRIMARY KEY,
    apartment_code VARCHAR(20) NOT NULL,
    tenant_resident_id UUID,
    tenant_name VARCHAR(120) NOT NULL,
    tenant_phone VARCHAR(20),
    start_date DATE NOT NULL,
    end_date DATE NOT NULL,
    monthly_rent BIGINT NOT NULL,
    deposit BIGINT NOT NULL DEFAULT 0,
    status VARCHAR(12) NOT NULL DEFAULT 'ACTIVE',
    terminated_at DATE,
    note TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT lease_dates_check CHECK (end_date >= start_date),
    CONSTRAINT lease_monthly_rent_check CHECK (monthly_rent >= 0),
    CONSTRAINT lease_deposit_check CHECK (deposit >= 0),
    CONSTRAINT lease_status_check CHECK (status IN ('ACTIVE', 'ENDED', 'TERMINATED'))
);
CREATE INDEX idx_lease_apartment ON lease (apartment_code);
CREATE INDEX idx_lease_status_end ON lease (status, end_date);
