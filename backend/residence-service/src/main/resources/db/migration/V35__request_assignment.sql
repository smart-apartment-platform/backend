-- P0-3: phan cong nguoi phu trach, muc uu tien va han xu ly cho yeu cau dich vu.
-- assignee_name luu kem (nhan vien nam o identity-service) de danh sach khong phai goi cheo.
ALTER TABLE resident_service_request
    ADD COLUMN assignee_id UUID,
    ADD COLUMN assignee_name VARCHAR(120),
    ADD COLUMN priority VARCHAR(10) NOT NULL DEFAULT 'NORMAL',
    ADD COLUMN due_at TIMESTAMPTZ,
    ADD CONSTRAINT resident_request_priority_check CHECK (priority IN ('LOW', 'NORMAL', 'HIGH', 'URGENT'));
CREATE INDEX idx_resident_request_due_at ON resident_service_request (due_at) WHERE due_at IS NOT NULL;
