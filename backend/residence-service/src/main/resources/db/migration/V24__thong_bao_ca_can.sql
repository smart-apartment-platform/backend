-- Thong bao PERSONAL duoc phep nham ca mot can (user_id NULL, co apartment_code):
-- findVisible da khop PERSONAL theo apartment_code, va xac nhan khach vang lai can
-- dung MOT dong cho moi can, khong phai mot dong cho moi tai khoan (cu dan se thay lap).
ALTER TABLE resident_notification DROP CONSTRAINT resident_notification_target_check;
ALTER TABLE resident_notification ADD CONSTRAINT resident_notification_target_check CHECK (
    (audience = 'GENERAL' AND user_id IS NULL) OR
    (audience = 'PERSONAL' AND (user_id IS NOT NULL OR apartment_code IS NOT NULL))
);
