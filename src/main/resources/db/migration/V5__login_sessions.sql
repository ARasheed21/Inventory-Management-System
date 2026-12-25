CREATE TABLE login_sessions (
    id VARCHAR(255) NOT NULL,
    account_id VARCHAR(255) NOT NULL,
    current_token_id VARCHAR(255) NOT NULL,
    previous_token_id VARCHAR(255),
    rotated_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    expires_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_login_sessions_account FOREIGN KEY (account_id) REFERENCES accounts (external_id) ON DELETE CASCADE
);
CREATE INDEX idx_login_sessions_account ON login_sessions (account_id);
