-- Platform admins, hospitals, roles, staff, price lists, sessions, email log and audit trail.
-- Text is NVARCHAR throughout: Hibernate binds strings as NVARCHAR, and a VARCHAR column would
-- force an implicit conversion that stops SQL Server using the index.

-- Global id sequences. They never lock, so ids may have gaps after a rollback.
CREATE SEQUENCE seq_hospital      AS BIGINT START WITH 1 INCREMENT BY 1;
CREATE SEQUENCE seq_super_admin   AS BIGINT START WITH 1 INCREMENT BY 1;
CREATE SEQUENCE seq_audit         AS BIGINT START WITH 1 INCREMENT BY 1;
CREATE SEQUENCE seq_email         AS BIGINT START WITH 1 INCREMENT BY 1;

-- Per-hospital counters (e.g. staff numbers), one row per hospital and kind.
CREATE TABLE id_counter (
  name      NVARCHAR(60) NOT NULL PRIMARY KEY,
  seq_value BIGINT       NOT NULL
);

/* ---------- Platform ---------- */

CREATE TABLE platform_role (
  id          NVARCHAR(20)   NOT NULL PRIMARY KEY,
  name        NVARCHAR(80)   NOT NULL,
  description NVARCHAR(300)  NULL,
  locked      BIT            NOT NULL DEFAULT 0,
  created_at  DATETIMEOFFSET NOT NULL,
  updated_at  DATETIMEOFFSET NOT NULL,
  version     BIGINT         NOT NULL DEFAULT 0
);

CREATE TABLE platform_role_perm (
  role_id NVARCHAR(20) NOT NULL REFERENCES platform_role(id),
  area    NVARCHAR(20) NOT NULL,
  level   INT          NOT NULL CHECK (level BETWEEN 0 AND 3),
  PRIMARY KEY (role_id, area)
);

CREATE TABLE super_admin (
  id            NVARCHAR(20)   NOT NULL PRIMARY KEY,
  name          NVARCHAR(120)  NOT NULL,
  email         NVARCHAR(200)  NOT NULL CONSTRAINT ux_super_admin_email UNIQUE,
  phone         NVARCHAR(40)   NOT NULL DEFAULT '',
  role_id       NVARCHAR(20)   NOT NULL REFERENCES platform_role(id),
  status        NVARCHAR(10)   NOT NULL CHECK (status IN ('Active', 'Invited', 'Disabled')),
  password_hash NVARCHAR(200)  NULL,
  last_sign_in  DATETIMEOFFSET NULL,
  photo         NVARCHAR(MAX)  NULL,
  created_at    DATETIMEOFFSET NOT NULL,
  updated_at    DATETIMEOFFSET NOT NULL,
  version       BIGINT         NOT NULL DEFAULT 0
);

INSERT INTO platform_role (id, name, description, locked, created_at, updated_at) VALUES
  ('PR-01', 'Super Admin', 'Full access to the platform.',               1, SYSDATETIMEOFFSET(), SYSDATETIMEOFFSET()),
  ('PR-02', 'Operations',  'Onboards and supports hospitals.',           0, SYSDATETIMEOFFSET(), SYSDATETIMEOFFSET()),
  ('PR-03', 'Finance',     'Tracks commission and hospital collections.', 0, SYSDATETIMEOFFSET(), SYSDATETIMEOFFSET()),
  ('PR-04', 'Support',     'Answers hospital questions. Read-only.',     0, SYSDATETIMEOFFSET(), SYSDATETIMEOFFSET());

INSERT INTO platform_role_perm (role_id, area, level) VALUES
  ('PR-01', 'dashboard', 1), ('PR-01', 'hospitals', 3), ('PR-01', 'patients', 1), ('PR-01', 'finance', 3), ('PR-01', 'settings', 3),
  ('PR-02', 'dashboard', 1), ('PR-02', 'hospitals', 2), ('PR-02', 'patients', 1), ('PR-02', 'finance', 1), ('PR-02', 'settings', 1),
  ('PR-03', 'dashboard', 1), ('PR-03', 'hospitals', 1), ('PR-03', 'patients', 0), ('PR-03', 'finance', 3), ('PR-03', 'settings', 1),
  ('PR-04', 'dashboard', 1), ('PR-04', 'hospitals', 1), ('PR-04', 'patients', 0), ('PR-04', 'finance', 0), ('PR-04', 'settings', 0);

/* ---------- Hospitals ---------- */

CREATE TABLE hospital (
  id           NVARCHAR(20)   NOT NULL PRIMARY KEY,
  code         NVARCHAR(4)    NOT NULL CONSTRAINT ux_hospital_code UNIQUE,
  name         NVARCHAR(200)  NOT NULL,
  reg          NVARCHAR(80)   NOT NULL,
  type         NVARCHAR(60)   NOT NULL,
  address      NVARCHAR(400)  NOT NULL,
  city         NVARCHAR(80)   NOT NULL,
  state        NVARCHAR(80)   NOT NULL,
  phone        NVARCHAR(40)   NOT NULL,
  email        NVARCHAR(200)  NOT NULL,
  website      NVARCHAR(200)  NOT NULL DEFAULT '',
  beds         INT            NOT NULL DEFAULT 0,
  logo         NVARCHAR(MAX)  NULL,
  currency     NVARCHAR(3)    NOT NULL,
  status       NVARCHAR(10)   NOT NULL CHECK (status IN ('Pending', 'Active', 'Suspended')),
  activated_at DATETIMEOFFSET NULL,
  created_at   DATETIMEOFFSET NOT NULL,
  updated_at   DATETIMEOFFSET NOT NULL,
  version      BIGINT         NOT NULL DEFAULT 0
);

CREATE TABLE hospital_admin_contact (
  hospital_id NVARCHAR(20)  NOT NULL REFERENCES hospital(id),
  position    INT           NOT NULL,
  name        NVARCHAR(120) NOT NULL,
  email       NVARCHAR(200) NOT NULL,
  phone       NVARCHAR(40)  NOT NULL DEFAULT '',
  title       NVARCHAR(80)  NOT NULL,
  PRIMARY KEY (hospital_id, position)
);

/* ---------- Roles and staff ---------- */

CREATE TABLE role (
  id          NVARCHAR(40)   NOT NULL PRIMARY KEY,
  hospital_id NVARCHAR(20)   NOT NULL REFERENCES hospital(id),
  name        NVARCHAR(80)   NOT NULL,
  description NVARCHAR(300)  NULL,
  locked      BIT            NOT NULL DEFAULT 0,
  created_at  DATETIMEOFFSET NOT NULL,
  updated_at  DATETIMEOFFSET NOT NULL,
  version     BIGINT         NOT NULL DEFAULT 0
);
CREATE INDEX ix_role_hospital ON role(hospital_id);

CREATE TABLE role_perm (
  role_id NVARCHAR(40) NOT NULL REFERENCES role(id),
  module  NVARCHAR(20) NOT NULL,
  level   INT          NOT NULL CHECK (level BETWEEN 0 AND 3),
  PRIMARY KEY (role_id, module)
);

CREATE TABLE staff (
  id             NVARCHAR(20)   NOT NULL PRIMARY KEY,
  hospital_id    NVARCHAR(20)   NOT NULL REFERENCES hospital(id),
  name           NVARCHAR(120)  NOT NULL,
  title          NVARCHAR(80)   NOT NULL,
  role_id        NVARCHAR(40)   NOT NULL REFERENCES role(id),
  sex            NVARCHAR(10)   NOT NULL DEFAULT '',
  licence        NVARCHAR(60)   NOT NULL DEFAULT '',
  email          NVARCHAR(200)  NOT NULL CONSTRAINT ux_staff_email UNIQUE,
  phone          NVARCHAR(40)   NOT NULL DEFAULT '',
  employed_at    DATE           NOT NULL,
  status         NVARCHAR(10)   NOT NULL CHECK (status IN ('Active', 'Suspended')),
  account_status NVARCHAR(10)   NOT NULL CHECK (account_status IN ('Active', 'Invited', 'Disabled')),
  password_hash  NVARCHAR(200)  NULL,
  last_sign_in   DATETIMEOFFSET NULL,
  dob            DATE           NULL,
  address        NVARCHAR(400)  NULL,
  nok_json       NVARCHAR(MAX)  NULL,
  photo          NVARCHAR(MAX)  NULL,
  created_at     DATETIMEOFFSET NOT NULL,
  updated_at     DATETIMEOFFSET NOT NULL,
  version        BIGINT         NOT NULL DEFAULT 0
);
CREATE INDEX ix_staff_hospital ON staff(hospital_id);
CREATE INDEX ix_staff_role ON staff(role_id);

CREATE TABLE staff_department (
  staff_id   NVARCHAR(20) NOT NULL REFERENCES staff(id),
  department NVARCHAR(40) NOT NULL,
  PRIMARY KEY (staff_id, department)
);

/* ---------- Price lists ---------- */

CREATE TABLE hospital_fees (
  hospital_id  NVARCHAR(20)   NOT NULL PRIMARY KEY REFERENCES hospital(id),
  registration DECIMAL(18,0)  NOT NULL CHECK (registration >= 0),
  created_at   DATETIMEOFFSET NOT NULL,
  updated_at   DATETIMEOFFSET NOT NULL,
  version      BIGINT         NOT NULL DEFAULT 0
);

CREATE TABLE consult_type (
  hospital_id NVARCHAR(20)  NOT NULL REFERENCES hospital_fees(hospital_id),
  position    INT           NOT NULL,
  id          NVARCHAR(40)  NOT NULL,
  name        NVARCHAR(80)  NOT NULL,
  fee         DECIMAL(18,0) NOT NULL CHECK (fee >= 0),
  description NVARCHAR(300) NULL,
  archived    BIT           NOT NULL DEFAULT 0,
  PRIMARY KEY (hospital_id, position),
  CONSTRAINT ux_consult_type UNIQUE (hospital_id, id)
);

CREATE TABLE lab_test_def (
  hospital_id NVARCHAR(20)  NOT NULL REFERENCES hospital_fees(hospital_id),
  position    INT           NOT NULL,
  id          NVARCHAR(40)  NOT NULL,
  name        NVARCHAR(120) NOT NULL,
  price       DECIMAL(18,0) NOT NULL CHECK (price >= 0),
  unit        NVARCHAR(40)  NOT NULL DEFAULT '',
  range_text  NVARCHAR(120) NOT NULL DEFAULT '',
  archived    BIT           NOT NULL DEFAULT 0,
  PRIMARY KEY (hospital_id, position),
  CONSTRAINT ux_lab_test_def UNIQUE (hospital_id, id)
);

/* ---------- Sessions and account emails ---------- */

-- One row per sign-in. Only the SHA-256 of the current refresh token is stored.
CREATE TABLE auth_session (
  id           NVARCHAR(36)   NOT NULL PRIMARY KEY,
  user_kind    NVARCHAR(10)   NOT NULL CHECK (user_kind IN ('staff', 'super')),
  user_id      NVARCHAR(20)   NOT NULL,
  refresh_hash NVARCHAR(64)   NOT NULL,
  created_at   DATETIMEOFFSET NOT NULL,
  expires_at   DATETIMEOFFSET NOT NULL,
  revoked_at   DATETIMEOFFSET NULL
);
CREATE INDEX ix_auth_session_user ON auth_session(user_kind, user_id);

-- Single-use invitation and password-reset links. Only the hash of the token is stored.
CREATE TABLE account_token (
  id         NVARCHAR(36)   NOT NULL PRIMARY KEY,
  user_kind  NVARCHAR(10)   NOT NULL CHECK (user_kind IN ('staff', 'super')),
  user_id    NVARCHAR(20)   NOT NULL,
  purpose    NVARCHAR(10)   NOT NULL CHECK (purpose IN ('invite', 'reset')),
  token_hash NVARCHAR(64)   NOT NULL CONSTRAINT ux_account_token_hash UNIQUE,
  created_at DATETIMEOFFSET NOT NULL,
  expires_at DATETIMEOFFSET NOT NULL,
  used_at    DATETIMEOFFSET NULL
);
CREATE INDEX ix_account_token_user ON account_token(user_kind, user_id, purpose);

-- What was emailed and whether it went out. Bodies are not kept: they can hold sign-in links.
CREATE TABLE outbox_email (
  id         NVARCHAR(20)   NOT NULL PRIMARY KEY,
  recipient  NVARCHAR(200)  NOT NULL,
  subject    NVARCHAR(300)  NOT NULL,
  at         DATETIMEOFFSET NOT NULL,
  sent_at    DATETIMEOFFSET NULL,
  failed_at  DATETIMEOFFSET NULL
);

/* ---------- Audit (append-only) ---------- */

CREATE TABLE audit_entry (
  id           NVARCHAR(20)   NOT NULL PRIMARY KEY,
  at           DATETIMEOFFSET NOT NULL,
  by_id        NVARCHAR(20)   NOT NULL,
  by_name      NVARCHAR(120)  NOT NULL,
  by_role      NVARCHAR(80)   NOT NULL,
  hospital_id  NVARCHAR(20)   NULL,
  action       NVARCHAR(120)  NOT NULL,
  entity       NVARCHAR(40)   NOT NULL,
  entity_id    NVARCHAR(60)   NOT NULL,
  patient_id   NVARCHAR(20)   NULL,
  changes_json NVARCHAR(MAX)  NOT NULL
);
CREATE INDEX ix_audit_hospital ON audit_entry(hospital_id, at DESC);
CREATE INDEX ix_audit_patient ON audit_entry(patient_id, at DESC);
