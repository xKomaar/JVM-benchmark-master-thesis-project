CREATE TABLE accounts (
    id BIGINT PRIMARY KEY,
    owner_name VARCHAR(200) NOT NULL,
    currency VARCHAR(3) NOT NULL,
    status VARCHAR(32) NOT NULL,
    available_balance NUMERIC(19, 2) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE account_limits (
    account_id BIGINT PRIMARY KEY REFERENCES accounts(id),
    daily_limit NUMERIC(19, 2) NOT NULL,
    monthly_limit NUMERIC(19, 2) NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE transactions (
    id BIGINT PRIMARY KEY,
    account_id BIGINT NOT NULL REFERENCES accounts(id),
    direction VARCHAR(16) NOT NULL,
    amount NUMERIC(19, 2) NOT NULL,
    title VARCHAR(255) NOT NULL,
    booking_time TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_transactions_account_booking_time_desc
    ON transactions (account_id, booking_time DESC);
