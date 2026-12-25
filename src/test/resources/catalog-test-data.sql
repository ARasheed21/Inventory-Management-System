DELETE FROM cart_items;
DELETE FROM order_items;
DELETE FROM orders;
DELETE FROM products;

INSERT INTO products (external_id, name, description, price, currency, quantity_in_stock, quantity_reserved, version, category) VALUES
    ('LAMP', 'Lamp', 'Desk lamp', 45.00, 'USD', 5, 0, 0, 'lighting'),
    ('BULB', 'Bulb', 'Warm bulb', 3.00, 'USD', 5, 0, 0, 'Lighting'),
    ('CHAIR', 'Chair', 'Office chair', 99.00, 'USD', 5, 0, 0, 'Furniture'),
    ('SOLD-OUT', 'Radio', 'Kitchen radio', 20.00, 'USD', 0, 0, 0, 'audio'),
    ('NO-CATEGORY', 'Gift', 'Surprise', 10.00, 'USD', 5, 0, 0, NULL),
    ('BLANK-CATEGORY', 'Other', 'Something else', 10.00, 'USD', 5, 0, 0, '  ');
