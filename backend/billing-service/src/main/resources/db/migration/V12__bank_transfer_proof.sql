-- Optional evidence for manual transfers. Existing payments and Web contracts are unchanged.
CREATE TABLE bank_transfer_proof (
    payment_id UUID PRIMARY KEY REFERENCES payment(id) ON DELETE CASCADE,
    uploaded_by UUID NOT NULL,
    mime_type VARCHAR(20) NOT NULL CHECK (mime_type IN ('image/jpeg', 'image/png')),
    content BYTEA NOT NULL CHECK (octet_length(content) BETWEEN 1 AND 5242880),
    uploaded_at TIMESTAMPTZ NOT NULL
);
