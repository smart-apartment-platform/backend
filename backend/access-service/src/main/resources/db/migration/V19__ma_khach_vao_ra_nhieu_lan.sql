-- Ma khach VAO/RA LUAN PHIEN nhieu lan trong thoi han cu dan dang ky (thay luat "vao mot lan,
-- ra mot lan" cua V5). Hai partial unique index cua V5 chan dung luat cu nen phai bo.
--
-- Chong hai bao ve quet cung ma cung luc gio do ScanService dam nhan: khoa hang visitor_read
-- cua ma (SELECT ... FOR UPDATE) truoc khi doc lan quet duoc phep gan nhat roi moi ghi.
DROP INDEX IF EXISTS access_khach_vao_mot_lan;
DROP INDEX IF EXISTS access_khach_ra_mot_lan;
