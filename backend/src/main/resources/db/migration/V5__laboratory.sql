-- Laboratory: lab requests (lab tasks) raised by completed consultations, their results, and result files.
-- A task's tests, results and earlier results are a small JSON document read only with its row.
-- status is stored so lists can filter on it; it is recomputed from the tests on every change.
-- Result files (images, PDFs up to 5 MB) are kept in lab_file and served through short-lived signed links.

CREATE SEQUENCE seq_lab_task AS BIGINT START WITH 1 INCREMENT BY 1;
CREATE SEQUENCE seq_lab_file AS BIGINT START WITH 1 INCREMENT BY 1;

CREATE TABLE lab_task (
  id                  NVARCHAR(20)   NOT NULL PRIMARY KEY,
  hospital_id         NVARCHAR(20)   NOT NULL REFERENCES hospital(id),
  patient_id          NVARCHAR(20)   NOT NULL REFERENCES patient(id),
  consultation_id     NVARCHAR(20)   NOT NULL REFERENCES consultation(id),
  doctor_id           NVARCHAR(20)   NOT NULL REFERENCES staff(id),
  status              NVARCHAR(20)   NOT NULL CHECK (status IN ('Pending', 'Processing', 'Completed', 'Cancelled')),
  paid                BIT            NOT NULL DEFAULT 0,
  bill_id             NVARCHAR(20)   NULL REFERENCES bill(id),
  clinical_note       NVARCHAR(2000) NOT NULL,
  test_names          NVARCHAR(2000) NOT NULL,
  tests_json          NVARCHAR(MAX)  NOT NULL,
  paid_at             DATETIMEOFFSET NULL,
  started_at          DATETIMEOFFSET NULL,
  started_by_id       NVARCHAR(20)   NULL,
  started_by_name     NVARCHAR(120)  NULL,
  started_by_role     NVARCHAR(80)   NULL,
  completed_at        DATETIMEOFFSET NULL,
  completed_by_id     NVARCHAR(20)   NULL,
  completed_by_name   NVARCHAR(120)  NULL,
  completed_by_role   NVARCHAR(80)   NULL,
  cancelled_at        DATETIMEOFFSET NULL,
  created_at          DATETIMEOFFSET NOT NULL,
  updated_at          DATETIMEOFFSET NOT NULL,
  version             BIGINT         NOT NULL DEFAULT 0
);
CREATE INDEX ix_lab_task_hospital_status ON lab_task(hospital_id, status, paid, created_at);
CREATE INDEX ix_lab_task_patient ON lab_task(patient_id, created_at DESC);
CREATE INDEX ix_lab_task_doctor_completed ON lab_task(doctor_id, completed_at);
CREATE UNIQUE INDEX ux_lab_task_consultation ON lab_task(consultation_id);

CREATE TABLE lab_file (
  id            NVARCHAR(20)    NOT NULL PRIMARY KEY,
  hospital_id   NVARCHAR(20)    NOT NULL REFERENCES hospital(id),
  lab_task_id   NVARCHAR(20)    NOT NULL REFERENCES lab_task(id),
  name          NVARCHAR(200)   NOT NULL,
  content_type  NVARCHAR(100)   NOT NULL,
  size_bytes    INT             NOT NULL CHECK (size_bytes BETWEEN 1 AND 5242880),
  data          VARBINARY(MAX)  NOT NULL,
  created_at    DATETIMEOFFSET  NOT NULL,
  updated_at    DATETIMEOFFSET  NOT NULL,
  version       BIGINT          NOT NULL DEFAULT 0
);
CREATE INDEX ix_lab_file_task ON lab_file(lab_task_id);
