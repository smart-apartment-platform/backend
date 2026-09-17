-- Ban sao cuc bo tu visitor.events (muc 5.2). Cong doi chieu o day, KHONG goi sang residence.
CREATE TABLE visitor_read (
    ma             VARCHAR(16)  PRIMARY KEY,
    ho_ten         VARCHAR(100) NOT NULL,
    apartment_code VARCHAR(20)  NOT NULL,
    bien_so_xe     VARCHAR(20),
    hieu_luc_tu    TIMESTAMPTZ  NOT NULL,
    hieu_luc_den   TIMESTAMPTZ  NOT NULL,
    da_huy         BOOLEAN      NOT NULL DEFAULT false
);

-- access_event tung duoc tao o day voi tu vung rieng (visitor_ma/huong/ket_qua/ly_do/cong/
-- bao_ve_id). V2__security_operations.sql tren main da tao mot bang CUNG TEN cho luong xac
-- minh cua bao ve; hai lenh CREATE TABLE access_event khong the cung chay. Da gop ve mot
-- bang duy nhat theo tu vung cua main, cac rang buoc rieng cua luong quet cong chuyen sang
-- V5__khach_vao_mot_lan.sql (them cot gate, CHECK, va hai partial unique index).
--
-- Hai index idx_access_visitor / idx_access_thoi_gian cung bo theo: V2 cua main da co
-- idx_access_event_identifier va idx_access_event_occurred_at phu dung hai truy van do.
