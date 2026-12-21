-- Pharmacy: the drug list with stock, and prescriptions (pharmacy tasks) raised by completed consultations.
-- Stock is a running quantity per drug; every change is audited ("Stock received", "Drugs dispensed").
-- A task's items, dispensings and substitution requests are a small JSON document read only with its row.
-- status is stored so lists can filter on it; it is recomputed from the items and the bill on every change.

CREATE SEQUENCE seq_drug          AS BIGINT START WITH 1 INCREMENT BY 1;
CREATE SEQUENCE seq_pharmacy_task AS BIGINT START WITH 1 INCREMENT BY 1;

CREATE TABLE drug (
  id           NVARCHAR(20)   NOT NULL PRIMARY KEY,
  hospital_id  NVARCHAR(20)   NOT NULL REFERENCES hospital(id),
  name         NVARCHAR(120)  NOT NULL,
  category     NVARCHAR(60)   NOT NULL,
  unit         NVARCHAR(30)   NOT NULL,
  price        BIGINT         NOT NULL CHECK (price >= 1),
  qty          INT            NOT NULL CHECK (qty >= 0),
  reorder      INT            NOT NULL CHECK (reorder >= 0),
  expiry       DATE           NOT NULL,
  created_at   DATETIMEOFFSET NOT NULL,
  updated_at   DATETIMEOFFSET NOT NULL,
  version      BIGINT         NOT NULL DEFAULT 0
);
-- The default collation ignores case, so "amoxicillin 500 mg" and "Amoxicillin 500 mg" clash.
CREATE UNIQUE INDEX ux_drug_hospital_name ON drug(hospital_id, name);

CREATE TABLE pharmacy_task (
  id                NVARCHAR(20)   NOT NULL PRIMARY KEY,
  hospital_id       NVARCHAR(20)   NOT NULL REFERENCES hospital(id),
  patient_id        NVARCHAR(20)   NOT NULL REFERENCES patient(id),
  consultation_id   NVARCHAR(20)   NOT NULL REFERENCES consultation(id),
  doctor_id         NVARCHAR(20)   NOT NULL REFERENCES staff(id),
  status            NVARCHAR(20)   NOT NULL
                    CHECK (status IN ('Pending', 'Processing', 'Partially Fulfilled', 'Completed', 'Awaiting doctor', 'Cancelled')),
  paid              BIT            NOT NULL DEFAULT 0,
  bill_id           NVARCHAR(20)   NULL REFERENCES bill(id),
  drug_names        NVARCHAR(2000) NOT NULL,
  items_json        NVARCHAR(MAX)  NOT NULL,
  dispensings_json  NVARCHAR(MAX)  NOT NULL,
  completed_at      DATETIMEOFFSET NULL,
  cancelled_at      DATETIMEOFFSET NULL,
  cancelled_by_id   NVARCHAR(20)   NULL,
  cancelled_by_name NVARCHAR(120)  NULL,
  cancelled_by_role NVARCHAR(80)   NULL,
  cancel_reason     NVARCHAR(400)  NULL,
  created_at        DATETIMEOFFSET NOT NULL,
  updated_at        DATETIMEOFFSET NOT NULL,
  version           BIGINT         NOT NULL DEFAULT 0
);
CREATE INDEX ix_pharmacy_task_hospital_status ON pharmacy_task(hospital_id, status, created_at DESC);
CREATE INDEX ix_pharmacy_task_patient ON pharmacy_task(patient_id, created_at DESC);
CREATE UNIQUE INDEX ux_pharmacy_task_consultation ON pharmacy_task(consultation_id);
