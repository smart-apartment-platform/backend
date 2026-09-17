-- =============================================================================
-- Tach VAI TRO (chu ho) khoi QUAN HE (quan he VOI chu ho).
--
-- Truoc day chu ho duoc nhan dien bang cach so khop dung chuoi 'Chủ hộ' co dau —
-- go thieu dau la vo. Va 'Chủ hộ' von khong phai mot quan he: khong ai co quan he
-- voi chinh minh. Nay chu ho la mot co, con relation chi con nghia "quan he VOI chu ho".
-- =============================================================================

ALTER TABLE household_member ADD COLUMN is_head BOOLEAN NOT NULL DEFAULT false;
UPDATE household_member SET is_head = true WHERE relation = 'Chủ hộ';

ALTER TABLE household_member ALTER COLUMN relation DROP NOT NULL;
UPDATE household_member SET relation = NULL WHERE is_head;
UPDATE household_member SET relation = CASE relation
        WHEN 'Vợ'    THEN 'SPOUSE'
        WHEN 'Chồng' THEN 'SPOUSE'
        WHEN 'Con'   THEN 'CHILD'
        WHEN 'Bố'    THEN 'PARENT'
        WHEN 'Mẹ'    THEN 'PARENT'
        WHEN 'Bố/Mẹ' THEN 'PARENT'
        ELSE 'OTHER'
    END
    WHERE NOT is_head;

ALTER TABLE household_member ADD CONSTRAINT household_member_quan_he_hop_le
    CHECK (relation IS NULL OR relation IN
        ('SPOUSE', 'CHILD', 'PARENT', 'SIBLING', 'GRANDPARENT', 'GRANDCHILD', 'RELATIVE', 'TENANT', 'OTHER'));

-- Chu ho thi khong co quan he; khong phai chu ho thi bat buoc co.
ALTER TABLE household_member ADD CONSTRAINT household_member_vai_tro_quan_he
    CHECK (is_head <> (relation IS NOT NULL));

-- head_name suy ra tu thanh vien is_head. Luu lap thi se co ngay doi ten thanh vien
-- ma quen cot nay — cung ly do danh sach nguoi o cua can ho khong duoc luu lap.
ALTER TABLE household DROP COLUMN head_name;
