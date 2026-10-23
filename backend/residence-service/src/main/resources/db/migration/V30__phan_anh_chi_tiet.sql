-- Phan anh: danh gia sau xu ly, dinh kem anh/video, dong thoi gian trang thai.
-- category giu nguyen cot (VARCHAR 60, khong CHECK) de du lieu cu con nguyen; ma moi validate o service.
ALTER TABLE resident_service_request
    ADD COLUMN rating SMALLINT,
    ADD COLUMN rating_comment VARCHAR(1000),
    ADD COLUMN rated_at TIMESTAMPTZ,
    ADD CONSTRAINT resident_request_rating_check CHECK (rating IS NULL OR rating BETWEEN 1 AND 5);

CREATE TABLE resident_service_request_attachment (
    id UUID PRIMARY KEY,
    request_id UUID NOT NULL REFERENCES resident_service_request (id) ON DELETE CASCADE,
    url VARCHAR(300) NOT NULL,
    kind VARCHAR(10) NOT NULL,
    sort_order SMALLINT NOT NULL DEFAULT 0,
    CONSTRAINT resident_request_attachment_kind_check CHECK (kind IN ('IMAGE', 'VIDEO'))
);
CREATE INDEX idx_resident_request_attachment_request ON resident_service_request_attachment (request_id, sort_order);

CREATE TABLE resident_service_request_history (
    id UUID PRIMARY KEY,
    request_id UUID NOT NULL REFERENCES resident_service_request (id) ON DELETE CASCADE,
    status VARCHAR(20) NOT NULL,
    note VARCHAR(1000),
    actor_user_id UUID,
    actor_role VARCHAR(20),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_resident_request_history_request ON resident_service_request_history (request_id, created_at);

-- Yeu cau cu: moi yeu cau mot dong ung voi trang thai hien tai.
INSERT INTO resident_service_request_history (id, request_id, status, note, actor_user_id, actor_role, created_at)
SELECT gen_random_uuid(), id, status, NULL,
       CASE WHEN status = 'NEW' THEN user_id END,
       CASE WHEN status = 'NEW' THEN 'RESIDENT' END,
       CASE WHEN status = 'NEW' THEN created_at ELSE updated_at END
FROM resident_service_request;
