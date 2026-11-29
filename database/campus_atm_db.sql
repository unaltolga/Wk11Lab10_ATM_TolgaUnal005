-- Campus Bank ATM Banking Simulator: database script
-- Creates campus_atm_db with the two tables and three FICTIONAL sample accounts.
-- Running it again resets the sample data (the database is dropped and created again).
-- Educational simulation only: no real people, accounts or banking data.

DROP DATABASE IF EXISTS campus_atm_db;
CREATE DATABASE campus_atm_db;
USE campus_atm_db;

CREATE TABLE accounts (
    account_id INT PRIMARY KEY AUTO_INCREMENT,
    account_number VARCHAR(20) NOT NULL UNIQUE,
    customer_name VARCHAR(100) NOT NULL,
    pin_hash VARCHAR(255) NOT NULL,          -- salted PBKDF2 hash, never the PIN itself
    balance DECIMAL(12,2) NOT NULL DEFAULT 0.00,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    -- Safety net: even a faulty program cannot store a negative balance.
    CONSTRAINT chk_balance_not_negative CHECK (balance >= 0)
);

CREATE TABLE transactions (
    transaction_id BIGINT PRIMARY KEY AUTO_INCREMENT,
    account_id INT NOT NULL,
    transaction_type VARCHAR(20) NOT NULL,
    amount DECIMAL(12,2) NOT NULL,
    balance_after DECIMAL(12,2) NOT NULL,
    transaction_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (account_id) REFERENCES accounts(account_id),
    CONSTRAINT chk_transaction_type CHECK (transaction_type IN ('DEPOSIT', 'WITHDRAWAL')),
    CONSTRAINT chk_amount_positive CHECK (amount > 0),
    INDEX idx_transactions_account_time (account_id, transaction_time)
);

-- Fictional sample accounts. Test PINs (also in README.md):
--   20260001 / 1234   Jordan Lee   500.00
--   20260002 / 4321   Sam Taylor   250.00
--   20260003 / 2468   Riley Chen   100.00  (good for the concurrency test)
INSERT INTO accounts (account_number, customer_name, pin_hash, balance) VALUES
    ('20260001', 'Jordan Lee', 'pbkdf2_sha256$65536$gkhi/80ZUiLXEAuqgZczeQ==$UF6pBZWZ76HjDqsbLBs2u3y+bI++sC/LcrWkMUHJqEQ=', 500.00),
    ('20260002', 'Sam Taylor', 'pbkdf2_sha256$65536$/dU4oBJ0a0MtIjikEJyC6g==$iAXrznC7Mff9t6HYtslquT6vU4wr5KjHUvJH8rHWRMU=', 250.00),
    ('20260003', 'Riley Chen', 'pbkdf2_sha256$65536$Bx9LJHxb67/60CnGM0I5Rw==$iINfs/L+aOlgAa+k/le2mBgG94+Qlry0afCMcjojBsM=', 100.00);

-- Opening deposit of each account, so the history is not empty at the first login.
INSERT INTO transactions (account_id, transaction_type, amount, balance_after)
SELECT account_id, 'DEPOSIT', balance, balance FROM accounts;

SELECT account_number, customer_name, balance FROM accounts;
