CREATE TABLE idempotency_keys (
    id              BIGSERIAL PRIMARY KEY,
    owner_id        VARCHAR(255) NOT NULL,
    idempotency_key VARCHAR(100) NOT NULL,
    request_hash    VARCHAR(64)  NOT NULL,
    response_status INTEGER      NOT NULL,
    response_body   TEXT         NOT NULL,
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    CONSTRAINT idempotency_owner_key_unique UNIQUE (owner_id, idempotency_key)
);