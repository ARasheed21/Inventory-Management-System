DELETE FROM order_items;
DELETE FROM orders;
DELETE FROM products;
INSERT INTO products (external_id, name, description, price, currency, quantity_in_stock, version)
VALUES ('LAMP', 'Lamp', 'Desk lamp', 10.00, 'USD', 10, 0),
       ('DESK', 'Desk', 'Standing desk', 200.00, 'USD', 2, 0);
