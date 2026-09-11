-- Sua MOT LAN cot apartment.status cho khop voi thuc te.
--
-- Tu nay chi ApartmentService.dongBoTrangThai duoc ghi cot nay, nhung du lieu co san tu
-- truoc do da lech (cot nhap tay, danh sach nguoi o suy ra, khong gi buoc chung khop).
--
-- GIOI HAN: migration nay chi sua duoc cot o schema residence. No KHONG voi toi duoc
-- billing.apartment_read (khac service, chi Kafka cap nhat) — ban doc ben billing van
-- giu gia tri cu cho toi khi tung can co thay doi tiep theo di qua ApartmentEvent.
UPDATE apartment a SET status = CASE
        WHEN a.status = 'MAINTENANCE' THEN 'MAINTENANCE'
        WHEN EXISTS (SELECT 1 FROM resident r WHERE r.apartment_code = a.code AND r.status = 'ACTIVE')
            THEN 'OCCUPIED'
        ELSE 'VACANT'
    END;
