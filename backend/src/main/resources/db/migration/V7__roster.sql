-- The duty roster: at most one shift per person per day (contract §12).
-- start_time/end_time are "HH:mm"; an end at or before the start means the shift ends the next day.

CREATE SEQUENCE seq_shift AS BIGINT START WITH 1 INCREMENT BY 1;

CREATE TABLE roster_shift (
  id           NVARCHAR(20)   NOT NULL PRIMARY KEY,
  hospital_id  NVARCHAR(20)   NOT NULL REFERENCES hospital(id),
  staff_id     NVARCHAR(20)   NOT NULL REFERENCES staff(id),
  shift_date   DATE           NOT NULL,
  start_time   NVARCHAR(5)    NOT NULL,
  end_time     NVARCHAR(5)    NOT NULL,
  created_at   DATETIMEOFFSET NOT NULL,
  updated_at   DATETIMEOFFSET NOT NULL,
  version      BIGINT         NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX ux_roster_shift_staff_day ON roster_shift(staff_id, shift_date);
CREATE INDEX ix_roster_shift_hospital_day ON roster_shift(hospital_id, shift_date);
