INSERT INTO customers (id, full_name, email, region, status)
SELECT customer_id,
       'Customer ' || customer_id,
       'customer' || customer_id || '@example.test',
       CASE
           WHEN customer_id % 3 = 0 THEN 'US'
           WHEN customer_id % 2 = 0 THEN 'EU'
           ELSE 'PL'
       END,
       'ACTIVE'
FROM generate_series(1, 100) AS customer_id;

INSERT INTO carts (id, customer_id, status)
SELECT cart_id,
       ((cart_id - 1001) % 100) + 1,
       'OPEN'
FROM generate_series(1001, 1500) AS cart_id;

INSERT INTO cart_items (id, cart_id, product_id, quantity)
SELECT cart_id * 10 + line_no,
       cart_id,
       'P' || LPAD((100 + ((cart_id - 1001) * 4 + line_no - 1) % 800)::TEXT, 4, '0'),
       1 + ((cart_id + line_no) % 3)
FROM generate_series(1001, 1500) AS cart_id
CROSS JOIN generate_series(1, 4) AS line_no;

INSERT INTO carts (id, customer_id, status)
VALUES
    (1601, 1, 'OPEN'),
    (1602, 2, 'CLOSED'),
    (1603, 3, 'OPEN');

INSERT INTO cart_items (id, cart_id, product_id, quantity)
VALUES
    (16021, 1602, 'P2001', 1),
    (16022, 1602, 'P2002', 2),
    (16023, 1602, 'P2003', 1),
    (16031, 1603, 'P999-OOS', 1),
    (16032, 1603, 'P2200', 2);
