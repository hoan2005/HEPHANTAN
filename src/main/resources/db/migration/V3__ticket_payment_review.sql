ALTER TABLE tickets
    ADD COLUMN payment_expires_at DATETIME(6),
    ADD INDEX idx_ticket_payment_expiry (payment_status, payment_expires_at, trip_id);

UPDATE tickets
SET payment_expires_at = UTC_TIMESTAMP(6) + INTERVAL 5 MINUTE,
    status = 'HELD'
WHERE status = 'BOOKED' AND payment_status = 'UNPAID';

CREATE TABLE ticket_payment_receipts (
    ticket_id CHAR(36) NOT NULL PRIMARY KEY,
    content_type VARCHAR(32) NOT NULL,
    image MEDIUMBLOB NOT NULL,
    CONSTRAINT fk_payment_receipts_ticket FOREIGN KEY (ticket_id) REFERENCES tickets(id)
);
