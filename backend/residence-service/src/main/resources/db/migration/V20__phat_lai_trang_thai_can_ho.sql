-- V8 sua cot apartment.status cho khop thuc te NHUNG khong phat su kien nao. Trong khi do
-- ApartmentService.dongBoTrangThai() chu dong bo qua outbox khi gia tri tinh lai == cot hien
-- tai — ma V8 lam dung viec do: sau V8, cot da bang gia tri suy ra, nen lan thay doi cu dan
-- ke tiep se tinh ra "khong doi" va khong bao gio ghi/gui gi nua. Ket qua: nhung can ho V8
-- vua sua se KHONG BAO GIO duoc bao cho billing — billing.apartment_read (chi duoc
-- ApartmentEventListener ghi) giu mai gia tri cu, InvoiceService.generate() van lap hoa don
-- theo trang thai sai vinh vien, cho toi khi admin sua tay tung can.
--
-- Migration nay KHONG the doan can nao V8 da doi (thong tin do da mat), nen phat lai su kien
-- apartment.updated cho TAT CA can ho voi trang thai hien tai cua cot (dung gia tri V8 vua
-- sua). Phat du cho ca nhung can V8 khong doi la vo hai: ApartmentEventListener upsert theo
-- code nen idempotent, va lam vay dong bo lai toan bo ban doc cua billing mot lan cho chac.
INSERT INTO outbox (id, topic, aggregate_id, event_type, schema_version, payload, created_at)
SELECT
    gen_random_uuid(),
    'apartment.events',
    a.id::text,
    'apartment.updated',
    1,
    jsonb_build_object(
        'aggregateId', a.id::text,
        'eventType', 'apartment.updated',
        'schemaVersion', 1,
        'data', jsonb_build_object(
            'apartmentId', a.id::text,
            'code', a.code,
            'status', a.status,
            'monthlyFee', a.monthly_fee
        )
    ),
    now()
FROM apartment a;
