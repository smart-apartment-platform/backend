-- Han muc tro ly AI ghi de theo tai khoan; NULL = theo vai tro.
ALTER TABLE app_user ADD COLUMN ai_daily_message_limit INT NULL CHECK (ai_daily_message_limit > 0);
ALTER TABLE app_user ADD COLUMN ai_daily_token_limit INT NULL CHECK (ai_daily_token_limit > 0);
