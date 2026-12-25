-- Orders from before get 'Unknown'. The defaults are dropped again, so a new order cannot go without
ALTER TABLE orders ADD COLUMN shipping_street VARCHAR(255) DEFAULT 'Unknown' NOT NULL;
ALTER TABLE orders ADD COLUMN shipping_city VARCHAR(255) DEFAULT 'Unknown' NOT NULL;
ALTER TABLE orders ADD COLUMN shipping_state VARCHAR(255);
ALTER TABLE orders ADD COLUMN shipping_postal_code VARCHAR(255);
ALTER TABLE orders ADD COLUMN shipping_country VARCHAR(255) DEFAULT 'ZZ' NOT NULL;
ALTER TABLE orders ALTER COLUMN shipping_street DROP DEFAULT;
ALTER TABLE orders ALTER COLUMN shipping_city DROP DEFAULT;
ALTER TABLE orders ALTER COLUMN shipping_country DROP DEFAULT;

ALTER TABLE orders_aud ADD COLUMN shipping_street VARCHAR(255);
ALTER TABLE orders_aud ADD COLUMN shipping_city VARCHAR(255);
ALTER TABLE orders_aud ADD COLUMN shipping_state VARCHAR(255);
ALTER TABLE orders_aud ADD COLUMN shipping_postal_code VARCHAR(255);
ALTER TABLE orders_aud ADD COLUMN shipping_country VARCHAR(255);

ALTER TABLE order_items ADD COLUMN product_name VARCHAR(255) DEFAULT 'Unknown' NOT NULL;
ALTER TABLE order_items ALTER COLUMN product_name DROP DEFAULT;
ALTER TABLE order_items_aud ADD COLUMN product_name VARCHAR(255);
