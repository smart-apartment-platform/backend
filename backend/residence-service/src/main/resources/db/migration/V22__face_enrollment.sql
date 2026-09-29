-- Hai co hien thi cho giao dien ("Da dang ky 4 anh"). KHONG co vector o day:
-- vector dac trung khuon mat nam o schema `ai`, do ai-service so huu (spec muc 2).
-- residence chi so huu QUYEN dang ky, khong so huu du lieu sinh trac.
ALTER TABLE resident
    ADD COLUMN face_enrolled_count SMALLINT   NOT NULL DEFAULT 0,
    ADD COLUMN face_enrolled_at    TIMESTAMPTZ;
