-- =============================================================================
-- P1 #2: cu dan tu tat/bat nhan ban sao thong bao qua email. Mac dinh bat.
-- Thong bao khan cap van luon gui (kiem o NotificationEmailService).
-- =============================================================================

ALTER TABLE resident ADD COLUMN email_notifications BOOLEAN NOT NULL DEFAULT TRUE;
