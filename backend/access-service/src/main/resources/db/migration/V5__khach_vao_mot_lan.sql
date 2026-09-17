-- Moi ma khach chi VAO duoc MOT lan va RA duoc MOT lan.
--
-- Cung thu thuat da chot payment_mot_don_cho_moi_hoa_don va household_mot_chu_ho: partial
-- unique index la cach DUY NHAT dieu nay dung ke ca khi hai bao ve quet cung mot ma cung
-- luc. Kiem "da dung chua" o tang ung dung roi moi INSERT la mot cua so doc-roi-ghi --
-- dung cua so ma nhanh thanh toan da phai dong bang khoa bi quan.
--
-- Chi rang buoc tren ban ghi ALLOWED: mot ma bi tu choi nhieu lan (khach quet lai) van
-- phai ghi duoc du moi lan de con truy vet.
--
-- GOC: cac rang buoc nay tung nam tren mot bang access_event RIENG cua nhanh nay, voi tu
-- vung VAO/RA + CHO_PHEP/TU_CHOI. Bang do trung ten voi access_event cua V2__security_-
-- operations.sql nen hai migration khong the cung chay; da gop ve mot bang duy nhat theo
-- tu vung cua main (IN/OUT + ALLOWED/DENIED) va dat lai rang buoc o day.

-- Cong quet: ScanService can ghi lai quet o cong nao, bang cua main khong co cho.
ALTER TABLE access_event ADD COLUMN gate VARCHAR(50);

-- Tu vung dong o tang DB. AccessSecurityService da tu kiem hai tap nay truoc khi ghi
-- (DECISIONS/DIRECTIONS), nen rang buoc o day khong doi hanh vi cua no -- chi chan mot
-- client khac hoac mot dong code sau nay ghi thang vao bang.
ALTER TABLE access_event
    ADD CONSTRAINT access_huong_hop_le   CHECK (direction IN ('IN', 'OUT')),
    ADD CONSTRAINT access_ket_qua_hop_le CHECK (decision  IN ('ALLOWED', 'DENIED'));

-- Tu choi phai co ly do -- CHI ap cho hang do ScanService ghi (access_method = 'GATE_SCAN').
-- Khong ap cho ca bang duoc: luong verify cua AccessSecurityService co nhanh tra ve DENIED
-- voi note NULL (subject_type ngoai bon loai da biet), ap toan bang la pha endpoint do.
ALTER TABLE access_event
    ADD CONSTRAINT access_tu_choi_phai_co_ly_do
        CHECK (access_method <> 'GATE_SCAN' OR decision = 'ALLOWED' OR note IS NOT NULL);

-- Hai index rieng theo TUNG CHIEU: mot ma vao mot lan VA ra mot lan, khong phai "dung mot
-- lan" chung cho ca hai chieu. Gioi han trong 'GATE_SCAN' vi luong verify cua main cung ghi
-- ALLOWED cho khach tren cung bang -- phu toan bang se chan chinh luong do.
CREATE UNIQUE INDEX access_khach_vao_mot_lan ON access_event (identifier)
    WHERE access_method = 'GATE_SCAN' AND direction = 'IN'
      AND decision = 'ALLOWED' AND identifier IS NOT NULL;

CREATE UNIQUE INDEX access_khach_ra_mot_lan ON access_event (identifier)
    WHERE access_method = 'GATE_SCAN' AND direction = 'OUT'
      AND decision = 'ALLOWED' AND identifier IS NOT NULL;
