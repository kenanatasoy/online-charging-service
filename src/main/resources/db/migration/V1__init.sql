CREATE TABLE account (
    id       VARCHAR(64) PRIMARY KEY,
    balance  BIGINT NOT NULL CHECK (balance >= 0),
    reserved BIGINT NOT NULL DEFAULT 0 CHECK (reserved >= 0 AND reserved <= balance),
    version  BIGINT NOT NULL DEFAULT 0
);

CREATE TABLE charging_session (
    id            VARCHAR(128) PRIMARY KEY,
    account_id    VARCHAR(64)  NOT NULL REFERENCES account (id),
    granted_units BIGINT       NOT NULL,
    status        VARCHAR(16)  NOT NULL,
    version       BIGINT       NOT NULL DEFAULT 0
);

CREATE INDEX idx_session_account ON charging_session (account_id);

-- demo data
INSERT INTO account (id, balance, reserved) VALUES ('905551112233', 1000, 0);
