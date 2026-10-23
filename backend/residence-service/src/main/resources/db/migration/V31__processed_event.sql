-- Chong trung cho consumer Kafka (billing.events): Kafka giao it nhat mot lan, event lap
-- se khong tao them thong bao. event_id = "<eventType>:<invoiceId>" (payload outbox khong mang id rieng).
CREATE TABLE residence.processed_event (
    event_id     VARCHAR(100) PRIMARY KEY,
    processed_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);
