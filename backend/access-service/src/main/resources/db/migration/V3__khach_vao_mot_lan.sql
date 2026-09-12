-- Moi ma khach chi VAO duoc MOT lan va RA duoc MOT lan.
--
-- Cung thu thuat da chot payment_mot_don_cho_moi_hoa_don va household_mot_chu_ho: partial
-- unique index la cach DUY NHAT dieu nay dung ke ca khi hai bao ve quet cung mot ma cung
-- luc. Kiem "da dung chua" o tang ung dung roi moi INSERT la mot cua so doc-roi-ghi —
-- dung cua so ma nhanh thanh toan da phai dong bang khoa bi quan.
--
-- Chi rang buoc tren ban ghi CHO_PHEP: mot ma bi tu choi nhieu lan (khach quet lai) van
-- phai ghi duoc du moi lan de con truy vet.
CREATE UNIQUE INDEX access_khach_vao_mot_lan ON access_event (visitor_ma)
    WHERE huong = 'VAO' AND ket_qua = 'CHO_PHEP' AND visitor_ma IS NOT NULL;

CREATE UNIQUE INDEX access_khach_ra_mot_lan ON access_event (visitor_ma)
    WHERE huong = 'RA'  AND ket_qua = 'CHO_PHEP' AND visitor_ma IS NOT NULL;
