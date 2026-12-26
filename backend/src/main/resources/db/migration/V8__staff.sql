-- Staff management (contract §11): a person's Activity and Work tabs read the audit log by who acted.
CREATE INDEX ix_audit_actor ON audit_entry(by_id, at DESC);
