DELETE FROM payment_transactions;
DELETE FROM payments;
DELETE FROM order_items;
DELETE FROM orders;
DELETE FROM products;
INSERT INTO products (external_id, name, description, price, currency, quantity_in_stock, version)
VALUES ('LAMP', 'Lamp', 'Desk lamp', 10.00, 'EGP', 10, 0),
       ('IMPORT', 'Import', 'Priced in dollars', 10.00, 'USD', 10, 0);
