-- #3 Nhac lai hoa don QUA HAN moi 7 ngay (OverdueReminderJob). Dat cung transaction voi ban ghi
-- outbox invoice.overdue_reminder nen mot lan chay khong nhac trung. Dem lan nhac de thong bao
-- ghi duoc "Nhac lan N".
ALTER TABLE billing.invoice
    ADD COLUMN overdue_reminded_at    TIMESTAMPTZ,
    ADD COLUMN overdue_reminder_count INT NOT NULL DEFAULT 0;

-- #4 Tu tao hoa don hang thang. UNIQUE(period) la chot chan chay hai lan cho cung mot ky
-- (nhieu instance cung chay cron, hoac bam "Chay ngay" trung luc cron).
CREATE TABLE billing.auto_generate_run (
    id            UUID        PRIMARY KEY,
    period        VARCHAR(7)  NOT NULL UNIQUE,
    started_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    finished_at   TIMESTAMPTZ,
    created_count INT,
    skipped_count INT,
    error         TEXT,
    trigger       VARCHAR(10) NOT NULL,

    CONSTRAINT auto_generate_run_trigger_hop_le CHECK (trigger IN ('AUTO', 'MANUAL'))
);
