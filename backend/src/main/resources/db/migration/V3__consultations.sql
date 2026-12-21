-- Consultations: booked at the front desk, paid, queued, seen by a doctor, completed.
-- The consultation type's name and fee are copied at booking, so later fee changes don't rewrite history.
-- Vitals, amendments, the doctor's draft and the outcome are small JSON documents read only with their row.

CREATE SEQUENCE seq_consultation AS BIGINT START WITH 1 INCREMENT BY 1;

CREATE TABLE consultation (
  id               NVARCHAR(20)   NOT NULL PRIMARY KEY,
  hospital_id      NVARCHAR(20)   NOT NULL REFERENCES hospital(id),
  patient_id       NVARCHAR(20)   NOT NULL REFERENCES patient(id),
  type_id          NVARCHAR(40)   NOT NULL,
  type_name        NVARCHAR(120)  NOT NULL,
  type_fee         BIGINT         NOT NULL,
  doctor_id        NVARCHAR(20)   NULL REFERENCES staff(id),
  status           NVARCHAR(20)   NOT NULL
                   CHECK (status IN ('Awaiting payment', 'Waiting', 'In progress', 'Completed', 'Cancelled')),
  booked_at        DATETIMEOFFSET NOT NULL,
  booked_by_id     NVARCHAR(20)   NOT NULL,
  booked_by_name   NVARCHAR(120)  NOT NULL,
  booked_by_role   NVARCHAR(80)   NOT NULL,
  queued_at        DATETIMEOFFSET NULL,
  started_at       DATETIMEOFFSET NULL,
  completed_at     DATETIMEOFFSET NULL,
  cancelled_at     DATETIMEOFFSET NULL,
  bill_id          NVARCHAR(20)   NULL REFERENCES bill(id),
  vitals_json      NVARCHAR(MAX)  NOT NULL,
  complaint        NVARCHAR(MAX)  NULL,
  history          NVARCHAR(MAX)  NULL,
  exam             NVARCHAR(MAX)  NULL,
  diagnosis        NVARCHAR(MAX)  NULL,
  notes            NVARCHAR(MAX)  NULL,
  follow_up        NVARCHAR(MAX)  NULL,
  outcome_json     NVARCHAR(MAX)  NULL,
  pharmacy_task_id NVARCHAR(20)   NULL,
  lab_task_id      NVARCHAR(20)   NULL,
  amendments_json  NVARCHAR(MAX)  NOT NULL,
  draft_json       NVARCHAR(MAX)  NULL,
  created_at       DATETIMEOFFSET NOT NULL,
  updated_at       DATETIMEOFFSET NOT NULL,
  version          BIGINT         NOT NULL DEFAULT 0
);
CREATE INDEX ix_consultation_hospital_status ON consultation(hospital_id, status, queued_at);
CREATE INDEX ix_consultation_hospital_booked ON consultation(hospital_id, booked_at DESC);
CREATE INDEX ix_consultation_patient ON consultation(patient_id, booked_at DESC);
CREATE INDEX ix_consultation_doctor ON consultation(doctor_id, status);

-- A patient has at most one open consultation. The service checks first and says which one;
-- this catches two front-desk bookings at the same moment.
CREATE UNIQUE INDEX ux_consultation_open_per_patient ON consultation(patient_id)
  WHERE status IN ('Awaiting payment', 'Waiting', 'In progress');
