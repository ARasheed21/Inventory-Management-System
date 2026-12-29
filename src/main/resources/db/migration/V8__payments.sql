-- Orders from before have neither
ALTER TABLE orders ADD COLUMN shipping_recipient_name VARCHAR(255);
ALTER TABLE orders ADD COLUMN shipping_phone VARCHAR(255);
ALTER TABLE orders_aud ADD COLUMN shipping_recipient_name VARCHAR(255);
ALTER TABLE orders_aud ADD COLUMN shipping_phone VARCHAR(255);

-- One row for each time a customer starts to pay. Records of money stay, so an order with payments cannot be deleted
CREATE TABLE payments (
    id VARCHAR(255) NOT NULL,
    order_id VARCHAR(255) NOT NULL,
    gateway_order_id VARCHAR(255) NOT NULL,
    amount NUMERIC(38, 2) NOT NULL,
    currency VARCHAR(255) NOT NULL,
    status VARCHAR(255) NOT NULL,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    next_check_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_payments_gateway_order UNIQUE (gateway_order_id),
    CONSTRAINT fk_payments_order FOREIGN KEY (order_id) REFERENCES orders (external_id)
);
CREATE INDEX idx_payments_order ON payments (order_id);
CREATE INDEX idx_payments_next_check ON payments (status, next_check_at);

-- What happened at the payment service. One payment can fail with one card and succeed with the next
CREATE TABLE payment_transactions (
    id VARCHAR(255) NOT NULL,
    payment_id VARCHAR(255) NOT NULL,
    succeeded BOOLEAN NOT NULL,
    amount NUMERIC(38, 2) NOT NULL,
    currency VARCHAR(255) NOT NULL,
    refund_status VARCHAR(255) NOT NULL,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_payment_transactions_payment FOREIGN KEY (payment_id) REFERENCES payments (id)
);
CREATE INDEX idx_payment_transactions_payment ON payment_transactions (payment_id);
