-- agent-service (AI Agent): role + schema rieng. Chay lai nhieu lan khong loi.
DO $$
BEGIN
    IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'agent_user') THEN
        CREATE ROLE agent_user LOGIN PASSWORD 'agent_dev';
    END IF;
END $$;
CREATE SCHEMA IF NOT EXISTS agent AUTHORIZATION agent_user;
GRANT USAGE ON SCHEMA public TO agent_user;   -- kieu vector nam o public
