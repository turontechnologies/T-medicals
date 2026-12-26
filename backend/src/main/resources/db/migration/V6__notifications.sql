-- In-app notifications, one row per recipient (contract §14). Sent only by the server.
-- recipient_id is a staff ID (or a Super Admin ID); hospital_id is null for platform notifications.
-- link_type/link_id point at the record to open, e.g. ('labTask', 'LB-00009'); link_id is null for
-- screens such as the drug inventory.

CREATE SEQUENCE seq_notification AS BIGINT START WITH 1 INCREMENT BY 1;

CREATE TABLE notification (
  id            NVARCHAR(20)   NOT NULL PRIMARY KEY,
  hospital_id   NVARCHAR(20)   NULL REFERENCES hospital(id),
  recipient_id  NVARCHAR(20)   NOT NULL,
  type          NVARCHAR(20)   NOT NULL CHECK (type IN ('consult', 'pharmacy', 'lab', 'bill', 'roster', 'other')),
  text          NVARCHAR(500)  NOT NULL,
  link_type     NVARCHAR(30)   NULL,
  link_id       NVARCHAR(20)   NULL,
  at            DATETIMEOFFSET NOT NULL,
  read_at       DATETIMEOFFSET NULL,
  emailed       BIT            NOT NULL DEFAULT 0,
  created_at    DATETIMEOFFSET NOT NULL,
  updated_at    DATETIMEOFFSET NOT NULL,
  version       BIGINT         NOT NULL DEFAULT 0
);
CREATE INDEX ix_notification_recipient ON notification(recipient_id, at DESC);
CREATE INDEX ix_notification_unread ON notification(recipient_id, read_at);
