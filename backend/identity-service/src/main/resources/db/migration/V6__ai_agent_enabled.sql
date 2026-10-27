-- Admin khoa tro ly AI theo tung tai khoan (spec AI Agent muc 1).
ALTER TABLE app_user ADD COLUMN ai_agent_enabled BOOLEAN NOT NULL DEFAULT TRUE;
