-- Baseline: the schema exactly as Hibernate's ddl-auto=update created it before Flyway was introduced.
-- Existing databases are NOT re-created: they are marked as already at version 1
-- (spring.flyway.baseline-on-migrate=true) and only receive V2 onwards.
CREATE TABLE account (
    id       BIGINT       NOT NULL AUTO_INCREMENT,
    balance  DECIMAL(38, 2) NULL,
    password VARCHAR(255) NULL,
    username VARCHAR(255) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_account_username UNIQUE (username)
) ENGINE = InnoDB;

CREATE TABLE `transaction` (
    id         BIGINT         NOT NULL AUTO_INCREMENT,
    amount     DECIMAL(38, 2) NULL,
    date_time  DATETIME(6)    NULL,
    type       ENUM ('DEPOSIT', 'TRANSFER_IN', 'TRANSFER_OUT', 'WITHDRAW') NULL,
    account_id BIGINT         NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_transaction_account FOREIGN KEY (account_id) REFERENCES account (id)
) ENGINE = InnoDB;
