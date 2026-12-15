INSERT INTO carts (id, customer_id, status, created_at, updated_at)
SELECT cart_id,
       ((cart_id - 1001) % 100) + 1,
       'OPEN',
       TIMESTAMPTZ '2026-03-01T00:00:00Z',
       TIMESTAMPTZ '2026-03-01T00:00:00Z'
FROM generate_series(2001, 5500) AS cart_id
ON CONFLICT (id) DO NOTHING;

INSERT INTO cart_items (id, cart_id, product_id, quantity, added_at)
SELECT cart_id * 10 + line_no,
       cart_id,
       'P' || LPAD((100 + ((cart_id - 1001) * 4 + line_no - 1) % 800)::TEXT, 4, '0'),
       1 + ((cart_id + line_no) % 3),
       TIMESTAMPTZ '2026-03-01T00:00:00Z'
FROM generate_series(2001, 5500) AS cart_id
CROSS JOIN generate_series(1, 4) AS line_no
ON CONFLICT (id) DO NOTHING;
