-- Login lockout and token revocation state. Existing accounts start unlocked at token version 0,
-- which matches JWTs issued before this change (they carry no "ver" claim and are read as 0).
ALTER TABLE account
    ADD COLUMN failed_login_attempts INT         NOT NULL DEFAULT 0,
    ADD COLUMN locked_until          DATETIME(6) NULL,
    ADD COLUMN token_version         INT         NOT NULL DEFAULT 0;

CREATE TABLE idempotency_record (
    id              BIGINT         NOT NULL AUTO_INCREMENT,
    account_id      BIGINT         NOT NULL,
    idempotency_key VARCHAR(100)   NOT NULL,
    to_username     VARCHAR(255)   NOT NULL,
    amount          DECIMAL(19, 2) NOT NULL,
    reference_id    VARCHAR(36)    NOT NULL,
    created_at      DATETIME(6)    NOT NULL,
    PRIMARY KEY (id),
    -- Also the safety net if two requests with the same key ever get past the row locks together.
    CONSTRAINT uk_idempotency_account_key UNIQUE (account_id, idempotency_key),
    CONSTRAINT fk_idempotency_account FOREIGN KEY (account_id) REFERENCES account (id)
) ENGINE = InnoDB;

-- No foreign key on username on purpose: failed logins record the name as typed, which may not exist.
CREATE TABLE audit_log (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    event_type VARCHAR(40)  NOT NULL,
    username   VARCHAR(255) NULL,
    outcome    VARCHAR(10)  NOT NULL,
    details    VARCHAR(500) NULL,
    ip_address VARCHAR(45)  NULL,
    user_agent VARCHAR(255) NULL,
    created_at DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    INDEX idx_audit_username_created (username, created_at)
) ENGINE = InnoDB;
