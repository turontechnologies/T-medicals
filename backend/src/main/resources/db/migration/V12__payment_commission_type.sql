/* Each payment remembers how its commission was worked out, so a refund hands back commission by what the bill
   was actually charged, not by today's settings (contract §9.6). Null on refunds and failed attempts. */

ALTER TABLE payment_transaction ADD commission_type NVARCHAR(10) NULL
  CONSTRAINT ck_payment_transaction_commission_type CHECK (commission_type IN ('percent', 'fixed'));
GO

/* The commission could not be changed before this release, so every past payment was charged under today's
   setting. */
UPDATE payment_transaction
SET commission_type = (SELECT commission_type FROM platform_settings WHERE id = 1)
WHERE type = 'Payment' AND status = 'Successful';
