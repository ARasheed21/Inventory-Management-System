-- How often a refund was looked for, and when to look again. NULL when there is nothing to do
ALTER TABLE payment_transactions ADD COLUMN refund_checks INTEGER DEFAULT 0 NOT NULL;
ALTER TABLE payment_transactions ADD COLUMN next_refund_check_at TIMESTAMP(6) WITH TIME ZONE;

-- Money that paid for nothing before refunds were automatic
UPDATE payment_transactions SET next_refund_check_at = CURRENT_TIMESTAMP WHERE refund_status = 'DUE';

CREATE INDEX idx_payment_transactions_next_refund_check ON payment_transactions (next_refund_check_at);
