-- Mục 5.5 (Transactional Outbox): sự kiện được ghi vào bảng này trong CÙNG
-- transaction với dữ liệu nghiệp vụ; OutboxPublisher (@Scheduled) đọc rồi đẩy
-- lên Kafka và đánh dấu published_at. Cấu trúc khớp entity vn.edu.srp.common.outbox.OutboxEvent.
CREATE TABLE outbox (
    id             UUID PRIMARY KEY,
    topic          VARCHAR(100) NOT NULL,
    aggregate_id   VARCHAR(100) NOT NULL,
    event_type     VARCHAR(100) NOT NULL,
    schema_version INT          NOT NULL,
    payload        JSONB        NOT NULL,
    created_at     TIMESTAMPTZ  NOT NULL,
    published_at   TIMESTAMPTZ
);

-- Index partial: vòng lặp poll chỉ quét các sự kiện chưa gửi, theo thứ tự thời gian.
CREATE INDEX idx_outbox_unpublished ON outbox (created_at) WHERE published_at IS NULL;

-- TODO tuần 3: migration V2 tạo residents/apartments/vehicles/visitors (mục 6.2).
