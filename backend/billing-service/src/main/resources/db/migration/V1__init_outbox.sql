-- Bảng outbox của mẫu Transactional Outbox (mục 5.5): sự kiện được ghi cùng transaction
-- với dữ liệu nghiệp vụ, tiến trình nền đọc bảng này rồi đẩy lên Kafka và đánh dấu đã gửi.
-- Nằm trong schema billing (mục 6.2) — Flyway đã đặt default-schema nên không cần tiền tố.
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

-- Index một phần: publisher chỉ quét các sự kiện chưa gửi, theo thứ tự thời gian.
CREATE INDEX idx_outbox_unpublished ON outbox (created_at) WHERE published_at IS NULL;
