ALTER TABLE products ADD COLUMN IF NOT EXISTS quantity_reserved INTEGER DEFAULT 0 NOT NULL;
ALTER TABLE products_aud ADD COLUMN IF NOT EXISTS quantity_reserved INTEGER;

-- The column may already be there, either empty or filled by hand, so always count again
UPDATE products
SET quantity_reserved = COALESCE((
    SELECT SUM(order_items.quantity)
    FROM order_items
    JOIN orders ON orders.id = order_items.order_id
    WHERE orders.status = 'PENDING' AND order_items.product_id = products.external_id
), 0);
