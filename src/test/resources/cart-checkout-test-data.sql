DELETE FROM cart_items;
DELETE FROM order_items;
DELETE FROM orders;
DELETE FROM products;
INSERT INTO products (external_id, name, description, price, currency, quantity_in_stock, version)
VALUES ('LAMP', 'Lamp', 'Desk lamp', 10.00, 'USD', 10, 0),
       ('DESK', 'Desk', 'Standing desk', 200.00, 'USD', 2, 0),
       ('RUG', 'Rug', 'Wool rug', 80.00, 'EUR', 5, 0);
INSERT INTO cart_items (external_id, customer_id, product_id, quantity)
VALUES ('other-item', 'warehouse', 'LAMP', 1);
