-- Muc 6.2: schema `identity` — bang nguoi dung + vai tro (RBAC muc 9.2).
-- Flyway chay migration nay trong schema `identity` (spring.flyway.default-schema).

-- Ten bang la `app_user` chu khong phai `user`: `user` la tu khoa cua PostgreSQL,
-- moi truy van deu phai dat trong dau nhay kep neu dung ten do.
CREATE TABLE app_user (
    id            UUID         PRIMARY KEY,
    username      VARCHAR(50)  NOT NULL UNIQUE,
    password_hash VARCHAR(100) NOT NULL,   -- BCrypt luon 60 ky tu, chua san cho thuat toan khac
    full_name     VARCHAR(100) NOT NULL,
    email         VARCHAR(150) UNIQUE,
    enabled       BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- Muc 9.2: dung 4 vai tro, khong nhieu hon. Bang nay ton tai de rang buoc khoa
-- ngoai — sai chinh ta ma vai tro se that bai ngay o tang database.
CREATE TABLE role (
    code VARCHAR(20) PRIMARY KEY
);

INSERT INTO role (code) VALUES ('ADMIN'), ('MANAGER'), ('SECURITY'), ('RESIDENT');

CREATE TABLE user_role (
    user_id   UUID        NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    role_code VARCHAR(20) NOT NULL REFERENCES role (code),
    PRIMARY KEY (user_id, role_code)
);

-- -----------------------------------------------------------------------------
-- DEV ONLY — DEV ONLY — DEV ONLY
-- Tai khoan quan tri de chay demo va thu API luc phat trien.
--   username: admin   /   mat khau: admin123
-- Hash duoi day sinh that bang BCryptPasswordEncoder (Spring Security 6.5,
-- strength mac dinh 10) — khong phai chuoi bia.
--
-- TODO truoc khi demo/trien khai: doi mat khau tai khoan nay (hoac xoa han va
-- tao admin qua mot migration rieng doc hash tu bien moi truong).
-- -----------------------------------------------------------------------------
INSERT INTO app_user (id, username, password_hash, full_name, email) VALUES
    ('00000000-0000-0000-0000-000000000001',
     'admin',
     '$2a$10$IQk4Y8Yn.Exj8gPU9q54puYriNrRUZtRhTWt9BIJVcQijJI617A4m',
     'Quan tri he thong',
     'admin@srp.local');

INSERT INTO user_role (user_id, role_code) VALUES
    ('00000000-0000-0000-0000-000000000001', 'ADMIN');
