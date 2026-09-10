-- LOP 3 — chan double-click va retry mang. KHONG thay the lop 1/2: F5 hay mo tab moi
-- sinh khoa moi, chi partial unique index tren payment moi chan duoc.
CREATE TABLE billing.idempotency_key (
    key           VARCHAR(64) PRIMARY KEY,
    endpoint      VARCHAR(100) NOT NULL,
    request_hash  VARCHAR(64)  NOT NULL,
    status_code   SMALLINT,
    response_body JSONB,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX idx_idempotency_created ON billing.idempotency_key (created_at);
