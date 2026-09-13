-- Xe đạp không có biển số; ô tô và xe máy vẫn bắt buộc có biển số ở tầng service.
ALTER TABLE resident_vehicle
    ALTER COLUMN license_plate DROP NOT NULL;
