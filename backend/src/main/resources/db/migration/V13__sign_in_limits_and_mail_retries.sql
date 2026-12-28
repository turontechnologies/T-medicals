-- Sign-in limits (SignInLimiter): failed sign-ins and password-reset requests, kept for a day.
CREATE TABLE auth_attempt (
  id       BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
  kind     NVARCHAR(20)   NOT NULL CHECK (kind IN ('LOGIN_FAILED', 'RESET_REQUESTED')),
  subject  NVARCHAR(260)  NOT NULL,
  at       DATETIMEOFFSET NOT NULL
);
CREATE INDEX ix_auth_attempt_subject ON auth_attempt(kind, subject, at);
CREATE INDEX ix_auth_attempt_at ON auth_attempt(at);

-- Email retries. The body is kept only until the email is sent or given up on, and only encrypted,
-- because it can hold a sign-in link.
ALTER TABLE outbox_email ADD
  body_enc        VARBINARY(MAX) NULL,
  attempts        INT            NOT NULL CONSTRAINT df_outbox_email_attempts DEFAULT 0,
  next_attempt_at DATETIMEOFFSET NULL,
  gave_up_at      DATETIMEOFFSET NULL;
GO
CREATE INDEX ix_outbox_email_due ON outbox_email(next_attempt_at) WHERE sent_at IS NULL AND gave_up_at IS NULL;
