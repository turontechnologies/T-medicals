-- Patients, bills, payments and refunds, online payment attempts, and the platform commission.
-- Money in these tables is whole Naira (or the hospital's currency) as BIGINT: no kobo, no rounding.
-- Bill status is never stored. total / paid / refunded are running sums kept in step with
-- bill_line and payment_transaction in the same transaction, so lists can filter and sort on them.

CREATE SEQUENCE seq_bill        AS BIGINT START WITH 1 INCREMENT BY 1;
CREATE SEQUENCE seq_transaction AS BIGINT START WITH 1 INCREMENT BY 1;

/* ---------- Platform commission (one row) ---------- */

CREATE TABLE platform_settings (
  id                     INT            NOT NULL PRIMARY KEY CHECK (id = 1),
  commission_type        NVARCHAR(10)   NOT NULL CHECK (commission_type IN ('percent', 'fixed')),
  commission_rate        DECIMAL(5, 2)  NOT NULL CHECK (commission_rate BETWEEN 0 AND 100),
  commission_cap         BIGINT         NOT NULL CHECK (commission_cap >= 0),
  commission_fixed       BIGINT         NOT NULL CHECK (commission_fixed >= 0),
  commission_applies_to  NVARCHAR(30)   NOT NULL CHECK (commission_applies_to IN ('All hospital payments', 'Online payments only')),
  commission_settlement  NVARCHAR(10)   NOT NULL CHECK (commission_settlement IN ('Daily', 'Weekly', 'Monthly')),
  updated_at             DATETIMEOFFSET NOT NULL,
  version                BIGINT         NOT NULL DEFAULT 0
);

INSERT INTO platform_settings (id, commission_type, commission_rate, commission_cap, commission_fixed,
                               commission_applies_to, commission_settlement, updated_at)
VALUES (1, 'percent', 2.50, 5000, 150, 'All hospital payments', 'Weekly', SYSDATETIMEOFFSET());

/* ---------- Patients ---------- */

CREATE TABLE patient (
  id                   NVARCHAR(20)   NOT NULL PRIMARY KEY,
  hospital_id          NVARCHAR(20)   NOT NULL REFERENCES hospital(id),
  status               NVARCHAR(20)   NOT NULL CHECK (status IN ('Pending payment', 'Active', 'Suspended')),
  name                 NVARCHAR(120)  NOT NULL,
  sex                  NVARCHAR(10)   NOT NULL,
  dob                  DATE           NOT NULL,
  phone                NVARCHAR(40)   NOT NULL,
  phone_digits         NVARCHAR(40)   NOT NULL,
  email                NVARCHAR(200)  NOT NULL DEFAULT '',
  address              NVARCHAR(400)  NOT NULL DEFAULT '',
  nok_json             NVARCHAR(MAX)  NULL,
  blood                NVARCHAR(5)    NULL,
  genotype             NVARCHAR(5)    NULL,
  allergies_json       NVARCHAR(MAX)  NOT NULL,
  conditions_json      NVARCHAR(MAX)  NOT NULL,
  medications_json     NVARCHAR(MAX)  NOT NULL,
  hmo_provider         NVARCHAR(120)  NULL,
  hmo_number           NVARCHAR(60)   NULL,
  photo                NVARCHAR(MAX)  NULL,
  credit               BIGINT         NOT NULL DEFAULT 0,
  created_by_id        NVARCHAR(20)   NOT NULL,
  created_by_name      NVARCHAR(120)  NOT NULL,
  created_by_role      NVARCHAR(80)   NOT NULL,
  registered_at        DATETIMEOFFSET NULL,
  registration_bill_id NVARCHAR(20)   NULL,
  suspended_reason     NVARCHAR(400)  NULL,
  last_visit_at        DATETIMEOFFSET NULL,
  created_at           DATETIMEOFFSET NOT NULL,
  updated_at           DATETIMEOFFSET NOT NULL,
  version              BIGINT         NOT NULL DEFAULT 0
);
CREATE INDEX ix_patient_hospital_created ON patient(hospital_id, created_at DESC);
CREATE INDEX ix_patient_hospital_phone ON patient(hospital_id, phone_digits);
CREATE INDEX ix_patient_hospital_name ON patient(hospital_id, name);

/* ---------- Bills ---------- */

CREATE TABLE bill (
  id                    NVARCHAR(20)   NOT NULL PRIMARY KEY,
  hospital_id           NVARCHAR(20)   NOT NULL REFERENCES hospital(id),
  patient_id            NVARCHAR(20)   NOT NULL REFERENCES patient(id),
  service               NVARCHAR(20)   NOT NULL CHECK (service IN ('Registration', 'Consultation', 'Pharmacy', 'Laboratory')),
  ref_type              NVARCHAR(20)   NOT NULL CHECK (ref_type IN ('patient', 'consultation', 'pharmacy', 'lab')),
  ref_id                NVARCHAR(20)   NOT NULL,
  total_amount          BIGINT         NOT NULL,
  paid_amount           BIGINT         NOT NULL DEFAULT 0,
  refunded_amount       BIGINT         NOT NULL DEFAULT 0,
  has_failed_payment    BIT            NOT NULL DEFAULT 0,
  created_by_id         NVARCHAR(20)   NOT NULL,
  created_by_name       NVARCHAR(120)  NOT NULL,
  created_by_role       NVARCHAR(80)   NOT NULL,
  cancelled_at          DATETIMEOFFSET NULL,
  cancelled_by_id       NVARCHAR(20)   NULL,
  cancelled_by_name     NVARCHAR(120)  NULL,
  cancelled_by_role     NVARCHAR(80)   NULL,
  cancel_reason         NVARCHAR(400)  NULL,
  refund_amount         BIGINT         NULL,
  refund_reason         NVARCHAR(400)  NULL,
  refund_status         NVARCHAR(10)   NULL CHECK (refund_status IN ('Requested', 'Approved', 'Rejected')),
  refund_at             DATETIMEOFFSET NULL,
  refund_by_id          NVARCHAR(20)   NULL,
  refund_by_name        NVARCHAR(120)  NULL,
  refund_by_role        NVARCHAR(80)   NULL,
  refund_decided_at     DATETIMEOFFSET NULL,
  refund_decided_by_id  NVARCHAR(20)   NULL,
  refund_decided_by_name NVARCHAR(120) NULL,
  refund_decided_by_role NVARCHAR(80)  NULL,
  refund_note           NVARCHAR(400)  NULL,
  created_at            DATETIMEOFFSET NOT NULL,
  updated_at            DATETIMEOFFSET NOT NULL,
  version               BIGINT         NOT NULL DEFAULT 0
);
CREATE INDEX ix_bill_hospital_created ON bill(hospital_id, created_at DESC);
CREATE INDEX ix_bill_patient ON bill(patient_id, created_at DESC);
CREATE INDEX ix_bill_ref ON bill(ref_type, ref_id);

CREATE TABLE bill_line (
  bill_id     NVARCHAR(20)  NOT NULL REFERENCES bill(id),
  position    INT           NOT NULL,
  description NVARCHAR(200) NOT NULL,
  qty         INT           NOT NULL,
  unit        BIGINT        NOT NULL,
  amount      BIGINT        NOT NULL,
  drug_id     NVARCHAR(20)  NULL,
  test_id     NVARCHAR(20)  NULL,
  PRIMARY KEY (bill_id, position)
);

CREATE TABLE bill_adjustment (
  bill_id     NVARCHAR(20)   NOT NULL REFERENCES bill(id),
  position    INT            NOT NULL,
  at          DATETIMEOFFSET NOT NULL,
  by_id       NVARCHAR(20)   NOT NULL,
  by_name     NVARCHAR(120)  NOT NULL,
  by_role     NVARCHAR(80)   NOT NULL,
  line        NVARCHAR(200)  NOT NULL,
  from_amount BIGINT         NULL,
  to_amount   BIGINT         NOT NULL,
  reason      NVARCHAR(400)  NOT NULL,
  PRIMARY KEY (bill_id, position)
);

/* ---------- Money in and out ---------- */

CREATE TABLE payment_transaction (
  id               NVARCHAR(20)   NOT NULL PRIMARY KEY,
  bill_id          NVARCHAR(20)   NOT NULL REFERENCES bill(id),
  hospital_id      NVARCHAR(20)   NOT NULL REFERENCES hospital(id),
  patient_id       NVARCHAR(20)   NOT NULL REFERENCES patient(id),
  service          NVARCHAR(20)   NOT NULL,
  type             NVARCHAR(10)   NOT NULL CHECK (type IN ('Payment', 'Refund')),
  amount           BIGINT         NOT NULL CHECK (amount > 0),
  method           NVARCHAR(20)   NOT NULL CHECK (method IN ('Online', 'Cash', 'Bank transfer', 'POS')),
  reference        NVARCHAR(100)  NOT NULL DEFAULT '',
  status           NVARCHAR(10)   NOT NULL CHECK (status IN ('Successful', 'Failed')),
  at               DATETIMEOFFSET NOT NULL,
  recorded_by_id   NVARCHAR(20)   NOT NULL,
  recorded_by_name NVARCHAR(120)  NOT NULL,
  recorded_by_role NVARCHAR(80)   NOT NULL,
  platform_fee     BIGINT         NOT NULL
);
CREATE INDEX ix_tx_hospital_at ON payment_transaction(hospital_id, at DESC);
CREATE INDEX ix_tx_bill ON payment_transaction(bill_id, at DESC);
-- An online reference can be recorded as money received only once.
CREATE UNIQUE INDEX ux_tx_online_reference ON payment_transaction(reference)
  WHERE method = 'Online' AND type = 'Payment' AND status = 'Successful';

-- One row per Paystack checkout. Verifying or a webhook locks the row, so a payment is recorded once.
CREATE TABLE online_payment (
  reference       NVARCHAR(100)  NOT NULL PRIMARY KEY,
  bill_id         NVARCHAR(20)   NOT NULL REFERENCES bill(id),
  hospital_id     NVARCHAR(20)   NOT NULL REFERENCES hospital(id),
  amount          BIGINT         NOT NULL,
  currency        NVARCHAR(3)    NOT NULL,
  email           NVARCHAR(200)  NOT NULL,
  status          NVARCHAR(10)   NOT NULL CHECK (status IN ('Pending', 'Successful', 'Failed')),
  transaction_id  NVARCHAR(20)   NULL,
  started_by_id   NVARCHAR(20)   NOT NULL,
  started_by_name NVARCHAR(120)  NOT NULL,
  started_by_role NVARCHAR(80)   NOT NULL,
  settled_at      DATETIMEOFFSET NULL,
  created_at      DATETIMEOFFSET NOT NULL,
  updated_at      DATETIMEOFFSET NOT NULL,
  version         BIGINT         NOT NULL DEFAULT 0
);
CREATE INDEX ix_online_payment_bill ON online_payment(bill_id);
