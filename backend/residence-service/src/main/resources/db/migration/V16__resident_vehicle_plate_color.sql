ALTER TABLE resident_vehicle
    ADD COLUMN license_plate_color VARCHAR(20);

UPDATE resident_vehicle
SET license_plate_color = 'WHITE'
WHERE license_plate IS NOT NULL;
