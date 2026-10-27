-- =============================================================================
-- Khoi tao PostgreSQL cho Smart Residence Platform (database `srp`).
--
-- Muc 6.2 — Phan chia schema PostgreSQL:
--   Moi dich vu so huu MOT schema rieng tren cung mot instance (tiet kiem tai
--   nguyen nhung van giu ranh gioi du lieu). Moi dich vu dung MOT user rieng,
--   chi co quyen tren schema cua minh — vi pham ranh gioi du lieu se that bai
--   ngay o tang database thay vi lot qua code review.
--
-- Muc 6.3 — pgvector: extension `vector` phuc vu tim kiem khuon mat (kNN/HNSW)
--   trong schema `ai`.
--
-- File nay duoc entrypoint cua image postgres chay MOT LAN duy nhat khi thu muc
-- du lieu con rong. Muon chay lai: `docker compose -f docker-compose.infra.yml
-- down -v` roi `up -d`.
--
-- !!! MAT KHAU TRONG FILE NAY LA DEV-ONLY !!!
-- Chi dung cho may phat trien va docker-compose local. Moi truong demo/EC2 phai
-- dat mat khau qua bien moi truong / secret, khong bao gio commit vao repo.
-- =============================================================================

-- Muc 6.3: bat pgvector o schema `public` de moi schema deu tham chieu duoc kieu
-- `vector` (rieng ai_user co `public` trong search_path — xem phan duoi).
CREATE EXTENSION IF NOT EXISTS vector;

-- -----------------------------------------------------------------------------
-- 1. Role dang nhap cho tung dich vu (mat khau DEV-ONLY)
-- -----------------------------------------------------------------------------
CREATE ROLE identity_user  LOGIN PASSWORD 'identity_dev';
CREATE ROLE residence_user LOGIN PASSWORD 'residence_dev';
CREATE ROLE access_user    LOGIN PASSWORD 'access_dev';
CREATE ROLE billing_user   LOGIN PASSWORD 'billing_dev';
CREATE ROLE ai_user        LOGIN PASSWORD 'ai_dev';

-- -----------------------------------------------------------------------------
-- 2. Schema theo dich vu — AUTHORIZATION cho user tuong ung la chu so huu
--    (chu so huu co toan quyen tren schema cua minh, khong co quyen tren schema
--     cua dich vu khac)
-- -----------------------------------------------------------------------------
CREATE SCHEMA identity  AUTHORIZATION identity_user;   -- users, roles, permissions, refresh_tokens
CREATE SCHEMA residence AUTHORIZATION residence_user;  -- residents, apartments, vehicles, visitors
CREATE SCHEMA access    AUTHORIZATION access_user;     -- access_events, gates, alerts, + read model
CREATE SCHEMA billing   AUTHORIZATION billing_user;    -- invoices, invoice_items, payments, fee_schedules
CREATE SCHEMA ai        AUTHORIZATION ai_user;         -- face_embedding (pgvector)

-- -----------------------------------------------------------------------------
-- 3. search_path mac dinh cho tung user
--    ai_user can them `public` de phan giai kieu `vector` (extension nam o public)
-- -----------------------------------------------------------------------------
ALTER ROLE identity_user  SET search_path = identity;
ALTER ROLE residence_user SET search_path = residence;
ALTER ROLE access_user    SET search_path = access;
ALTER ROLE billing_user   SET search_path = billing;
ALTER ROLE ai_user        SET search_path = ai, public;

-- -----------------------------------------------------------------------------
-- 4. Khoa schema `public`: khong ai duoc tao doi tuong nghiep vu o day.
--    Moi bang phai nam trong schema cua dich vu so huu no.
-- -----------------------------------------------------------------------------
REVOKE CREATE ON SCHEMA public FROM PUBLIC;

-- agent-service (AI Agent): role + schema rieng. Chay lai nhieu lan khong loi.
DO $$
BEGIN
    IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'agent_user') THEN
        CREATE ROLE agent_user LOGIN PASSWORD 'agent_dev';
    END IF;
END $$;
CREATE SCHEMA IF NOT EXISTS agent AUTHORIZATION agent_user;
GRANT USAGE ON SCHEMA public TO agent_user;   -- kieu vector nam o public
