ALTER TABLE billing.payment
    ADD COLUMN pay_url    VARCHAR(500),
    ADD COLUMN expires_at TIMESTAMPTZ;

-- Don dep du lieu cu vi pham rang buoc SAP tao: day chinh la Loi 1 dang xay ra that trong du
-- lieu hien co (nhieu lan bam F5/retry o cung mot hoa don truoc khi co idempotency). Giu lai
-- don PENDING/MOMO MOI NHAT cho moi hoa don, chuyen cac don cu hon sang FAILED de index ben
-- duoi tao duoc tren moi moi truong dang co du lieu vi pham, khong chi moi truong sach.
--
-- CHI dung toi nhung hang DU CU (>30 phut) de chac chan MoMo cung da dong don cua no (TTL 15
-- phut). Mot don PENDING vua tao vai phut truoc VAN tra duoc o MoMo: danh FAILED no o day la
-- tu tay mo ra dung cai lo ma toan bo migration nay sinh ra de bit — khach tra vao don da bi
-- ta danh FAILED thi IPN roi vao nhanh "payment khong con PENDING", tien ve ma khong chot duoc.
WITH giu_lai AS (
    SELECT DISTINCT ON (invoice_id) id
    FROM billing.payment
    WHERE status = 'PENDING' AND method = 'MOMO'
    ORDER BY invoice_id, created_at DESC
)
UPDATE billing.payment
SET status = 'FAILED'
WHERE status = 'PENDING' AND method = 'MOMO'
  AND created_at < now() - interval '30 minutes'
  AND id NOT IN (SELECT id FROM giu_lai);

-- Neu sau buoc don dep VAN con hoa don co nhieu hon mot don MoMo PENDING, nghia la chung deu
-- moi hon 30 phut: co the con tien that dang di. Migration DUNG LAI voi loi ro rang de nguoi
-- van hanh doi soat tay, thay vi am tham danh FAILED mot don khach dang co the tra.
DO $$
DECLARE
    so_hoa_don INT;
BEGIN
    SELECT count(*) INTO so_hoa_don
    FROM (SELECT invoice_id
          FROM billing.payment
          WHERE status = 'PENDING' AND method = 'MOMO'
          GROUP BY invoice_id
          HAVING count(*) > 1) t;

    IF so_hoa_don > 0 THEN
        RAISE EXCEPTION
            'V6 dung lai: % hoa don van con nhieu hon mot don MoMo PENDING va tat ca deu moi hon '
            '30 phut, nen index payment_mot_don_cho_moi_hoa_don khong tao duoc. Cac don nay co the '
            'VAN DANG TRA DUOC o MoMo — hay doi soat tay tung don (query trang thai o MoMo, chot '
            'SUCCEEDED/FAILED cho dung) roi chay lai migration. Tim chung bang: SELECT invoice_id, '
            'count(*) FROM billing.payment WHERE status = ''PENDING'' AND method = ''MOMO'' '
            'GROUP BY invoice_id HAVING count(*) > 1;', so_hoa_don;
    END IF;
END
$$;

-- LOP 1 — chot cuoi chong tru tien hai lan.
-- Truoc day startMoMo sinh orderId moi moi lan goi, khong kiem tra hoa don da co don
-- dang cho chua: bam hai lan / F5 / hai tab la hai payUrl hop le, tra ca hai thi MoMo
-- tru tien hai lan va CA HAI payment deu SUCCEEDED. Index nay khien DB tu tu choi,
-- ke ca khi hai request vao dung cung luc (check-then-act o tang ung dung khong du).
CREATE UNIQUE INDEX payment_mot_don_cho_moi_hoa_don
    ON billing.payment (invoice_id)
    WHERE status = 'PENDING' AND method = 'MOMO';

-- Moi IPN deu ghi lai, ke ca mo coi: truoc day IPN khong khop bi `return` im lang,
-- tien da tru cua khach ma he thong khong con dau vet nao de doi soat.
CREATE TABLE billing.payment_ipn_log (
    id          UUID PRIMARY KEY,
    order_id    VARCHAR(50),
    raw_body    JSONB       NOT NULL,
    matched     BOOLEAN     NOT NULL,
    received_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_ipn_log_order ON billing.payment_ipn_log (order_id);
