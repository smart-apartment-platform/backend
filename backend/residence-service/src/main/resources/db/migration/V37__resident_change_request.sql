-- P0-6: cu dan de nghi doi thong tin ho so, ban quan ly duyet/tu choi.
CREATE TABLE resident_change_request (
    id UUID PRIMARY KEY,
    resident_id UUID NOT NULL REFERENCES resident (id) ON DELETE CASCADE,
    user_id UUID NOT NULL,
    apartment_code VARCHAR(20),
    changes JSONB NOT NULL,
    old_values JSONB NOT NULL,
    reason TEXT,
    status VARCHAR(10) NOT NULL DEFAULT 'PENDING',
    reviewer_id UUID,
    review_note TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    reviewed_at TIMESTAMPTZ,
    CONSTRAINT resident_change_request_status_check CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED'))
);
CREATE INDEX idx_resident_change_request_status ON resident_change_request (status, created_at);
-- Moi cu dan toi da MOT de nghi dang cho: chot chan khi hai request gui dong thoi.
CREATE UNIQUE INDEX uq_resident_change_request_pending ON resident_change_request (resident_id) WHERE status = 'PENDING';
