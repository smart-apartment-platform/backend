-- visitor_read mang trang thai cua luot khach (spec 2026-10-02 muc 3.3) de ScanService tra
-- dung ly do "chua duoc duyet" thay vi "khong tim thay ma".
-- DEFAULT 'HIEU_LUC' cho hang cu: truoc V23 ben residence moi luot deu co hieu luc ngay.
ALTER TABLE visitor_read ADD COLUMN trang_thai VARCHAR(20) NOT NULL DEFAULT 'HIEU_LUC';
UPDATE visitor_read SET trang_thai = 'DA_HUY' WHERE da_huy;
ALTER TABLE visitor_read DROP COLUMN da_huy;
ALTER TABLE visitor_read
    ADD CONSTRAINT visitor_read_trang_thai_hop_le
        CHECK (trang_thai IN ('CHO_DUYET', 'HIEU_LUC', 'TU_CHOI', 'DA_HUY'));
