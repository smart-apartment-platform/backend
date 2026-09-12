CREATE TABLE access_event (
    id              UUID PRIMARY KEY,
    subject_type    VARCHAR(30) NOT NULL,
    subject_name    VARCHAR(150) NOT NULL,
    identifier      VARCHAR(120) NOT NULL,
    apartment_code  VARCHAR(50),
    access_method   VARCHAR(30) NOT NULL,
    direction       VARCHAR(10) NOT NULL,
    decision        VARCHAR(10) NOT NULL,
    note            TEXT,
    operator_id     UUID,
    occurred_at     TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_access_event_occurred_at ON access_event (occurred_at DESC);
CREATE INDEX idx_access_event_identifier ON access_event (identifier);
CREATE INDEX idx_access_event_decision ON access_event (decision);

CREATE TABLE security_incident (
    id              UUID PRIMARY KEY,
    title           VARCHAR(180) NOT NULL,
    incident_type   VARCHAR(40) NOT NULL,
    severity        VARCHAR(20) NOT NULL,
    location        VARCHAR(180) NOT NULL,
    description     TEXT NOT NULL,
    status          VARCHAR(20) NOT NULL,
    reporter_id     UUID,
    created_at      TIMESTAMPTZ NOT NULL,
    updated_at      TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_security_incident_created_at ON security_incident (created_at DESC);
CREATE INDEX idx_security_incident_status ON security_incident (status);
