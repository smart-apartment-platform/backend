CREATE TABLE security_camera (
    id              UUID PRIMARY KEY,
    name            VARCHAR(160) NOT NULL,
    location        VARCHAR(180) NOT NULL,
    status          VARCHAR(20) NOT NULL,
    ip_address      VARCHAR(120) NOT NULL,
    resolution      VARCHAR(20) NOT NULL,
    brand           VARCHAR(80) NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL,
    updated_at      TIMESTAMPTZ NOT NULL
);

CREATE UNIQUE INDEX ux_security_camera_name ON security_camera (LOWER(name));
CREATE UNIQUE INDEX ux_security_camera_ip_address ON security_camera (ip_address);
CREATE INDEX idx_security_camera_status ON security_camera (status);
