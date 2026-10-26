-- Phan quyen chi tiet: ADMIN cap them quyen cho tung tai khoan nhan vien, BO SUNG cho vai tro.
-- Ma quyen la enum vn.edu.srp.identity.Permission (khong co bang danh muc: danh muc nam trong
-- code, va gateway/frontend dung cung bo ma). Khi user doi vai tro, quyen khong con hop le
-- KHONG bi xoa — chi bi loc luc doc va luc cap token.
CREATE TABLE user_permission (
    user_id         UUID        NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    permission_code VARCHAR(40) NOT NULL,
    granted_by      UUID,
    granted_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, permission_code)
);
