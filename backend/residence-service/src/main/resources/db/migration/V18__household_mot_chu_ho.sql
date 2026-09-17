-- Moi ho nhieu nhat MOT chu ho, chot o tang DB.
--
-- Cung thu thuat da dung cho payment_mot_don_cho_moi_hoa_don: partial unique index la
-- cach duy nhat dieu nay dung ke ca khi co hai request chay song song.
--
-- GIOI HAN: index chi chan duoc NHIEU HON MOT. Luat "phai co IT NHAT mot chu ho" khong
-- dien dat duoc bang constraint don gian nen van nam o HouseholdService.
CREATE UNIQUE INDEX household_mot_chu_ho ON household_member (household_id) WHERE is_head;
