ALTER TABLE orders
    ADD CONSTRAINT uk_orders_cart_id UNIQUE (cart_id);
