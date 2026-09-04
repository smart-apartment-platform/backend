-- =============================================================================
-- Hoa don dich vu (muc 6.2). Tien luu DU so VND (BIGINT), giao dien tu chia 1000.
-- Khong FK xuyen schema toi residence — kiem apartment_code o tang dich vu.
-- =============================================================================

CREATE TABLE invoice (
    id             UUID         PRIMARY KEY,
    code           VARCHAR(30)  NOT NULL UNIQUE,           -- INV-2026-0001
    apartment_code VARCHAR(20)  NOT NULL,
    period         VARCHAR(7)   NOT NULL,                  -- YYYY-MM
    status         VARCHAR(20)  NOT NULL,
    issue_date     DATE         NOT NULL,
    due_date       DATE         NOT NULL,
    total_amount   BIGINT       NOT NULL,
    note           VARCHAR(500),
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT invoice_status_hop_le CHECK (status IN ('UNPAID','PAID','OVERDUE','CANCELLED')),
    CONSTRAINT invoice_total_khong_am CHECK (total_amount >= 0),
    CONSTRAINT invoice_mot_ky_mot_can UNIQUE (apartment_code, period)
);
CREATE INDEX idx_invoice_apartment ON invoice (apartment_code);
CREATE INDEX idx_invoice_status ON invoice (status);

CREATE TABLE invoice_item (
    id          UUID         PRIMARY KEY,
    invoice_id  UUID         NOT NULL REFERENCES invoice(id) ON DELETE CASCADE,
    name        VARCHAR(100) NOT NULL,
    amount      BIGINT       NOT NULL,
    sort_order  SMALLINT     NOT NULL DEFAULT 0,

    CONSTRAINT invoice_item_amount_khong_am CHECK (amount >= 0)
);
CREATE INDEX idx_invoice_item_invoice ON invoice_item (invoice_id);

CREATE TABLE payment (
    id              UUID         PRIMARY KEY,
    invoice_id      UUID         NOT NULL REFERENCES invoice(id),
    amount          BIGINT       NOT NULL,
    method          VARCHAR(10)  NOT NULL,
    status          VARCHAR(10)  NOT NULL,
    our_order_id    VARCHAR(50)  UNIQUE,                   -- orderId gui MoMo; NULL voi MANUAL
    provider_txn_id VARCHAR(50),
    paid_at         TIMESTAMPTZ,
    raw_response    JSONB,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT payment_method_hop_le CHECK (method IN ('MANUAL','MOMO')),
    CONSTRAINT payment_status_hop_le CHECK (status IN ('PENDING','SUCCEEDED','FAILED')),
    CONSTRAINT payment_amount_duong  CHECK (amount > 0)
);
CREATE INDEX idx_payment_invoice ON payment (invoice_id);

-- Ban doc cuc bo (CQRS-lite, muc 5.2): billing giu ban sao danh muc can ho de tu lap
-- hoa don ma khong goi mang. Dung tu apartment.events. KHONG phai nguon chan ly.
CREATE TABLE apartment_read (
    code         VARCHAR(20)  PRIMARY KEY,
    block        VARCHAR(10),
    monthly_fee  BIGINT       NOT NULL DEFAULT 0,
    status       VARCHAR(20)  NOT NULL,
    updated_at   TIMESTAMPTZ  NOT NULL DEFAULT now()
);
