-- Bang vector dac trung khuon mat. Chay idempotent moi lan khoi dong.
--
-- KHONG co "CREATE EXTENSION vector" o day: ai_user khong phai superuser.
-- Extension da do srp_admin tao trong infra/postgres/init.sql.
CREATE TABLE IF NOT EXISTS ai.face_embedding (
    id          UUID PRIMARY KEY,
    resident_id UUID        NOT NULL,
    embedding   vector(512) NOT NULL,
    quality     REAL        NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_face_embedding_resident
    ON ai.face_embedding (resident_id);

-- HNSW cho tim 1:N theo cosine. Vector da chuan hoa L2 nen cosine la dung phep do.
CREATE INDEX IF NOT EXISTS idx_face_embedding_vec
    ON ai.face_embedding USING hnsw (embedding vector_cosine_ops);
