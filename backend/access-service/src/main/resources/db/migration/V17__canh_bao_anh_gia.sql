-- Canh bao rieng cho anh gia (liveness duoi nguong): truoc day mat cu dan bi tu choi vi anh gia
-- roi vao KHONG_DU_QUYEN muc TRUNG_BINH, bao ve khong biet do la co y gia mao.
ALTER TABLE security_alert DROP CONSTRAINT security_alert_loai;
ALTER TABLE security_alert ADD CONSTRAINT security_alert_loai
    CHECK (loai IN ('NGUOI_LA', 'XE_CHUA_DANG_KY', 'KHONG_DU_QUYEN', 'CUA_MAT_KET_NOI', 'ANH_GIA'));
