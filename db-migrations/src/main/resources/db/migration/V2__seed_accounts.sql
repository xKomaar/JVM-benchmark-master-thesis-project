INSERT INTO accounts (id, owner_name, currency, status, available_balance, created_at)
SELECT
    account_id,
    'Owner ' || account_id,
    'PLN',
    'ACTIVE',
    (1000.00 + account_id * 100.00)::NUMERIC(19, 2),
    TIMESTAMPTZ '2026-03-01T00:00:00Z'
FROM generate_series(1, 1000) AS account_id;

INSERT INTO account_limits (account_id, daily_limit, monthly_limit, updated_at)
SELECT
    account_id,
    2000.00::NUMERIC(19, 2),
    15000.00::NUMERIC(19, 2),
    TIMESTAMPTZ '2026-03-01T00:00:00Z'
FROM generate_series(1, 1000) AS account_id;

INSERT INTO transactions (id, account_id, direction, amount, title, booking_time)
SELECT
    (account_id * 1000 + transaction_no),
    account_id,
    CASE WHEN transaction_no % 2 = 0 THEN 'INCOMING' ELSE 'OUTGOING' END,
    (transaction_no * 10.00)::NUMERIC(19, 2),
    'Transaction ' || transaction_no,
    TIMESTAMPTZ '2026-03-01T00:00:00Z' + (transaction_no || ' minutes')::INTERVAL
FROM generate_series(1, 1000) AS account_id
CROSS JOIN generate_series(1, 100) AS transaction_no;
