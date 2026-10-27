-- Kho tri thuc AI (spec muc 8): moi lan nap file .md la mot phien ban; chi phien ban active co chunk.
CREATE TABLE knowledge_version (
    id           UUID PRIMARY KEY,
    file_name    VARCHAR(200) NOT NULL,
    uploaded_by  VARCHAR(100) NOT NULL,
    uploaded_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    chunk_count  INT          NOT NULL,
    active       BOOLEAN      NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX ux_knowledge_version_active ON knowledge_version (active) WHERE active;

CREATE TABLE knowledge_chunk (
    id            UUID PRIMARY KEY,
    version_id    UUID NOT NULL REFERENCES knowledge_version(id) ON DELETE CASCADE,
    heading_path  VARCHAR(500) NOT NULL,
    content       TEXT NOT NULL,
    embedding     public.vector(768) NOT NULL
);
CREATE INDEX ix_knowledge_chunk_version ON knowledge_chunk (version_id);
CREATE INDEX ix_knowledge_chunk_embedding ON knowledge_chunk USING hnsw (embedding public.vector_cosine_ops);
