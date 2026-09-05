-- =============================================================================
-- Quan ly ho gia dinh (so chung nhan thuong tru/tam tru) doc lap voi danh ba cu dan
-- =============================================================================

CREATE TABLE household (
    id             UUID         PRIMARY KEY,
    apartment_code VARCHAR(20)  NOT NULL,
    head_name      VARCHAR(100) NOT NULL,
    move_in_date   DATE         NOT NULL,
    status         VARCHAR(20)  NOT NULL,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),

    CONSTRAINT household_status_hop_le CHECK (status IN ('APPROVED', 'PENDING', 'MOVED_OUT'))
);

CREATE INDEX idx_household_apartment_code ON household (apartment_code);
CREATE INDEX idx_household_status ON household (status);

CREATE TABLE household_member (
    id             UUID         PRIMARY KEY,
    household_id   UUID         NOT NULL,
    full_name      VARCHAR(100) NOT NULL,
    relation       VARCHAR(50)  NOT NULL,
    dob            DATE         NOT NULL,
    phone          VARCHAR(20),
    job            VARCHAR(100),

    CONSTRAINT fk_household_member_household FOREIGN KEY (household_id) REFERENCES household(id) ON DELETE CASCADE
);

CREATE INDEX idx_household_member_household_id ON household_member (household_id);
