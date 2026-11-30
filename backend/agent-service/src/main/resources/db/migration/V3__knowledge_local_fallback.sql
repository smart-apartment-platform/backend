-- Cho phep kho tri thuc van tim kiem theo tu khoa khi chua co khoa embedding.
-- Ban ghi REMOTE giu nguyen vector search; LOCAL chi dung lexical search.
ALTER TABLE knowledge_version
    ADD COLUMN embedding_mode VARCHAR(16) NOT NULL DEFAULT 'REMOTE';
