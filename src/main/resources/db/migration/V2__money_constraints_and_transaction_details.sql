-- 1. Money columns: fixed DECIMAL(19,2) and NOT NULL (matches the @Digits limits on the API).
UPDATE account SET balance = 0 WHERE balance IS NULL;
ALTER TABLE account MODIFY balance DECIMAL(19, 2) NOT NULL;

-- 2. MySQL cannot change the nullability of a column used by a foreign key (error 1832), so the FK
--    is dropped here and re-created below. Databases created by Hibernate gave it a generated name
--    (e.g. FK6g20fcr3bhr6bihgy24rq1r1b), so look the actual name up instead of hard-coding it.
SET @fk_name = (SELECT CONSTRAINT_NAME
                FROM information_schema.KEY_COLUMN_USAGE
                WHERE TABLE_SCHEMA = DATABASE()
                  AND TABLE_NAME = 'transaction'
                  AND COLUMN_NAME = 'account_id'
                  AND REFERENCED_TABLE_NAME = 'account'
                LIMIT 1);
SET @drop_fk = CONCAT('ALTER TABLE `transaction` DROP FOREIGN KEY `', @fk_name, '`');
PREPARE drop_fk_stmt FROM @drop_fk;
EXECUTE drop_fk_stmt;
DEALLOCATE PREPARE drop_fk_stmt;

-- 3. Transaction: tighten columns the application has always filled in, store the type as
--    VARCHAR so new TransactionType values no longer need an ENUM change, and add the new details.
ALTER TABLE `transaction`
    MODIFY amount     DECIMAL(19, 2) NOT NULL,
    MODIFY type       VARCHAR(20)    NOT NULL,
    MODIFY date_time  DATETIME(6)    NOT NULL,
    MODIFY account_id BIGINT         NOT NULL,
    ADD COLUMN reference_id          VARCHAR(36)    NULL,
    ADD COLUMN counterparty_username VARCHAR(255)   NULL,
    ADD COLUMN balance_after         DECIMAL(19, 2) NULL;

-- Old rows cannot be paired reliably (a transfer's two legs were never linked),
-- so each existing row gets its own reference. counterparty/balance_after stay NULL for them.
UPDATE `transaction` SET reference_id = UUID() WHERE reference_id IS NULL;

ALTER TABLE `transaction`
    MODIFY reference_id VARCHAR(36) NOT NULL,
    -- Both legs of one transfer share a reference_id but differ in type.
    ADD CONSTRAINT uk_transaction_reference_type UNIQUE (reference_id, type),
    -- Serves the paginated history query (by account, newest first).
    ADD INDEX idx_transaction_account_date (account_id, date_time),
    ADD CONSTRAINT fk_transaction_account FOREIGN KEY (account_id) REFERENCES account (id);
