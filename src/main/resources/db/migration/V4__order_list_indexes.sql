-- With the status, so the fulfillment queue can skip finished orders without reading them
CREATE INDEX idx_orders_created ON orders (created_at, id, status);
CREATE INDEX idx_orders_customer_created ON orders (customer_id, created_at, id);
CREATE INDEX idx_orders_status_created ON orders (status, created_at, id);
CREATE INDEX idx_order_items_order ON order_items (order_id);
