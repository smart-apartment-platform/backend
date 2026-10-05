-- Liên kết thành viên sổ tạm trú với hồ sơ cư dân để không phải đối chiếu bằng tên.
ALTER TABLE residence.household_member
    ADD COLUMN resident_id UUID;

ALTER TABLE residence.household_member
    ADD CONSTRAINT fk_household_member_resident
        FOREIGN KEY (resident_id) REFERENCES residence.resident(id);

CREATE INDEX idx_household_member_resident_id
    ON residence.household_member (resident_id);
