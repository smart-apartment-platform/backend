-- Diem giong nhau cua lan quet mat. CHI dong access_method = 'FACE_SCAN' moi dien.
--
-- Day la du lieu de ve duong FAR/FRR cho chuong thuc nghiem cua khoa luan, lay
-- thang tu nhat ky that chu khong phai tu mot bo test roi. Vi vay phai ghi diem
-- THAT ke ca khi rat thap — dung ep ve 0 cho nguoi la, neu khong phan bo diem
-- nguoi la tren bieu do se don thanh mot cot tai 0.
ALTER TABLE access_event ADD COLUMN match_score REAL;
