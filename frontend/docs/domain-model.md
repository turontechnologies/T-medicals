# Domain model

**Author:** Adedara Samuel

The field names here match [`src/types/domain.ts`](../src/types/domain.ts), which is what the API must return
(camelCase JSON). Below each entity is a **suggested SQL Server table**. Treat it as a starting point and adjust it in the
Flyway migrations as you see fit.

**Conventions**

- Timestamps are `DATETIMEOFFSET` in the database and ISO-8601 UTC strings in JSON.
- Calendar dates (DOB, expiry, roster day) are `DATE` in the database and `"YYYY-MM-DD"` in JSON.
- Money is whole Naira: `DECIMAL(18,0)` in the database and a number in JSON.
- IDs are human-readable strings (`NVARCHAR(20)`) generated server-side (see backend-handoff.md §4).
- **Actor snapshots** (`createdBy`, `recordedBy`, `by`) are `{id, name, role}` captured at the time. Store the three
  columns (`*_by_id`, `*_by_name`, `*_by_role`) so later renames don't rewrite history.
- Every hospital-scoped table has `hospital_id` and an index on it.

## Entity map

```
Platform 1──* PlatformRole 1──* SuperAdmin
Hospital 1──* Role 1──* Staff
Hospital 1──1 Fees (ConsultType*, LabTestDef*)      Hospital 1──* Drug
Hospital 1──* Patient 1──* Consultation 1──0..1 PharmacyTask (PrescriptionItem*, Dispensing*)
                                       └──0..1 LabTask (LabTestOrder*, LabResult history)
Patient 1──* Bill (BillLine*, BillAdjustment*, RefundRequest?) 1──* Transaction
Hospital 1──* RosterShift    Staff/SuperAdmin 1──* Notification    * AuditEntry (append-only)
```

## Platform

| Entity                    | Key fields                                                                                                                                            |
| ------------------------- | ----------------------------------------------------------------------------------------------------------------------------------------------------- |
| **Platform** (single row) | `name, legalName, rcNumber, supportEmail, supportPhone, website, address, currency, timezone, commission`                                             |
| **Commission** (embedded) | `type ("percent"\|"fixed"), rate, cap, fixed, appliesTo ("All hospital payments"\|"Online payments only"), settlement ("Daily"\|"Weekly"\|"Monthly")` |
| **PlatformRole**          | `id (PR-01), name, description?, locked?, perms {dashboard, hospitals, patients, finance, settings: 0–3}`                                             |
| **SuperAdmin**            | `id (SA-001), name, email (unique), phone, roleId, status (Active\|Invited\|Disabled), lastSignIn, createdAt, photo?`                                 |

```sql
CREATE TABLE platform_settings (id TINYINT PRIMARY KEY CHECK (id = 1), name NVARCHAR(120), legal_name NVARCHAR(200),
  rc_number NVARCHAR(40), support_email NVARCHAR(200), support_phone NVARCHAR(40), website NVARCHAR(200),
  address NVARCHAR(400), currency CHAR(3), timezone NVARCHAR(60),
  commission_type VARCHAR(10), commission_rate DECIMAL(5,2), commission_cap DECIMAL(18,0),
  commission_fixed DECIMAL(18,0), commission_applies_to NVARCHAR(40), commission_settlement VARCHAR(10));
CREATE TABLE platform_role (id NVARCHAR(20) PRIMARY KEY, name NVARCHAR(80), description NVARCHAR(300), locked BIT DEFAULT 0);
CREATE TABLE platform_role_perm (role_id NVARCHAR(20) REFERENCES platform_role(id), area VARCHAR(20), level TINYINT,
  PRIMARY KEY (role_id, area));
CREATE TABLE super_admin (id NVARCHAR(20) PRIMARY KEY, name NVARCHAR(120), email NVARCHAR(200) UNIQUE, phone NVARCHAR(40),
  role_id NVARCHAR(20) REFERENCES platform_role(id), status VARCHAR(10), password_hash NVARCHAR(200) NULL,
  last_sign_in DATETIMEOFFSET NULL, created_at DATETIMEOFFSET, photo_url NVARCHAR(400) NULL);
```

## Hospitals, roles, staff

| Entity       | Key fields                                                                                                                                                                                                                                                                                                   |
| ------------ | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ |
| **Hospital** | `id (H01), code (2–4 letters, unique, immutable), name, reg, type, address, city, state, phone, email, website, beds, logo?, currency, status (Pending\|Active\|Suspended), createdAt, activatedAt?, admins[] {name, email, phone?, title?}` (`adminName/Email/Phone` = first admin, kept for older UI code) |
| **Role**     | `id, hospitalId, name, description?, locked?, perms {patients, consultation, pharmacy, laboratory, finance, staff, roster, settings: 0–3}`                                                                                                                                                                   |
| **Staff**    | `id ({CODE}-ST001), hospitalId, name, title, roleId, departments[], sex, licence, email, phone, employedAt, status (Active\|Suspended), account {status (Active\|Invited\|Disabled), lastSignIn}, dob?, address?, nok?, photo?`                                                                              |

`Department` is one of Administration, Counter / Reception, Consultation, Pharmacy, Laboratory or Finance.

```sql
CREATE TABLE hospital (id NVARCHAR(20) PRIMARY KEY, code VARCHAR(4) UNIQUE NOT NULL, name NVARCHAR(200), reg NVARCHAR(80),
  type NVARCHAR(60), address NVARCHAR(400), city NVARCHAR(80), state NVARCHAR(80), phone NVARCHAR(40), email NVARCHAR(200),
  website NVARCHAR(200), beds INT, logo_url NVARCHAR(400), currency CHAR(3), status VARCHAR(10),
  created_at DATETIMEOFFSET, activated_at DATETIMEOFFSET NULL);
CREATE TABLE hospital_admin_contact (hospital_id NVARCHAR(20) REFERENCES hospital(id), position TINYINT,
  name NVARCHAR(120), email NVARCHAR(200), phone NVARCHAR(40), title NVARCHAR(80), PRIMARY KEY (hospital_id, position));
CREATE TABLE role (id NVARCHAR(40) PRIMARY KEY, hospital_id NVARCHAR(20) REFERENCES hospital(id), name NVARCHAR(80),
  description NVARCHAR(300), locked BIT DEFAULT 0);
CREATE TABLE role_perm (role_id NVARCHAR(40) REFERENCES role(id), module VARCHAR(20), level TINYINT, PRIMARY KEY (role_id, module));
CREATE TABLE staff (id NVARCHAR(20) PRIMARY KEY, hospital_id NVARCHAR(20) REFERENCES hospital(id), name NVARCHAR(120),
  title NVARCHAR(80), role_id NVARCHAR(40) REFERENCES role(id), sex NVARCHAR(10), licence NVARCHAR(60),
  email NVARCHAR(200) UNIQUE, phone NVARCHAR(40), employed_at DATE, status VARCHAR(10),
  account_status VARCHAR(10), last_sign_in DATETIMEOFFSET NULL, password_hash NVARCHAR(200) NULL,
  dob DATE NULL, address NVARCHAR(400) NULL, nok_json NVARCHAR(MAX) NULL, photo_url NVARCHAR(400) NULL);
CREATE TABLE staff_department (staff_id NVARCHAR(20) REFERENCES staff(id), department NVARCHAR(40), PRIMARY KEY (staff_id, department));
```

## Fees and catalogue

| Entity          | Key fields                                                                                               |
| --------------- | -------------------------------------------------------------------------------------------------------- |
| **Fees**        | `registration, consultTypes[], labTests[]` (one set per hospital)                                        |
| **ConsultType** | `id, name, fee, description?, archived?`                                                                 |
| **LabTestDef**  | `id, name, price, unit, range, archived?`                                                                |
| **Drug**        | `id (DRG-0001), hospitalId, name, category, unit, price, qty, reorder, expiry` (stock status is derived) |

```sql
CREATE TABLE hospital_fees (hospital_id NVARCHAR(20) PRIMARY KEY REFERENCES hospital(id), registration DECIMAL(18,0));
CREATE TABLE consult_type (hospital_id NVARCHAR(20), id NVARCHAR(40), name NVARCHAR(80), fee DECIMAL(18,0),
  description NVARCHAR(300), archived BIT DEFAULT 0, PRIMARY KEY (hospital_id, id));
CREATE TABLE lab_test_def (hospital_id NVARCHAR(20), id NVARCHAR(40), name NVARCHAR(120), price DECIMAL(18,0),
  unit NVARCHAR(40), range_text NVARCHAR(120), archived BIT DEFAULT 0, PRIMARY KEY (hospital_id, id));
CREATE TABLE drug (id NVARCHAR(20) PRIMARY KEY, hospital_id NVARCHAR(20) REFERENCES hospital(id), name NVARCHAR(160),
  category NVARCHAR(80), unit NVARCHAR(40), price DECIMAL(18,0), qty INT, reorder INT, expiry DATE);
```

## Patients

**Patient:** `id ({CODE}-000123), hospitalId, status (Pending payment|Active|Suspended), name, sex, dob, phone, email, address,
nok? {name, relationship, phone, email?, address?}, blood?, genotype?, allergies[], conditions[], medications[],
hmo? {provider, number}, photo?, credit?, createdAt, createdBy, registeredAt?, registrationBillId?, suspendedReason?`

```sql
CREATE TABLE patient (id NVARCHAR(20) PRIMARY KEY, hospital_id NVARCHAR(20) REFERENCES hospital(id), status VARCHAR(20),
  name NVARCHAR(160), sex NVARCHAR(10), dob DATE, phone NVARCHAR(40), email NVARCHAR(200), address NVARCHAR(400),
  nok_json NVARCHAR(MAX), blood VARCHAR(5), genotype VARCHAR(5), allergies_json NVARCHAR(MAX),
  conditions_json NVARCHAR(MAX), medications_json NVARCHAR(MAX), hmo_provider NVARCHAR(80), hmo_number NVARCHAR(60),
  photo_url NVARCHAR(400), credit DECIMAL(18,0) DEFAULT 0, created_at DATETIMEOFFSET,
  created_by_id NVARCHAR(20), created_by_name NVARCHAR(120), created_by_role NVARCHAR(80),
  registered_at DATETIMEOFFSET NULL, registration_bill_id NVARCHAR(20) NULL, suspended_reason NVARCHAR(400) NULL);
CREATE INDEX ix_patient_hosp ON patient(hospital_id, created_at DESC);
```

## Consultations

**Consultation:** `id (CN-00001), hospitalId, patientId, typeId, doctorId|null, status (Awaiting payment|Waiting|In progress|Completed),
bookedAt, bookedBy, queuedAt?, startedAt?, completedAt?, billId?, vitals {bp, temp, pulse, weight, …}, complaint?, history?,
exam?, diagnosis?, notes?, followUp?, amendments[] {at, by, changes[]}, draft? {rx[], tests[], labNote, step, savedAt},
outcome? ("Pharmacy"|"Laboratory")[], pharmacyTaskId?, labTaskId?`

Store `vitals` and `draft` as JSON columns, and `amendments` in a child table `consultation_amendment(consultation_id, at, by_*, changes_json)`.

## Pharmacy

- **PharmacyTask:** `id (RX-00001), hospitalId, patientId, consultationId, doctorId, status, createdAt, completedAt?, billId?, cancelled?, items[], dispensings[]`.
- **PrescriptionItem:** `drugId, name, dose, freq, duration, qty (prescribed, immutable), billQty, dispensed, sub?`.
- **Substitution:** `drugId, name, reason, status (Pending|Approved|Rejected), by, at, decidedBy?, decidedAt?`.
- **Dispensing:** `at, by, lines[] {name, qty}`.

Tables: `pharmacy_task`, `prescription_item (task_id, idx, …)`, `dispensing (id, task_id, at, by_*)`,
`dispensing_line (dispensing_id, item_idx, qty)`.

## Laboratory

- **LabTask:** `id (LB-00001), hospitalId, patientId, consultationId, doctorId, status, createdAt, paidAt|null, startedAt?, startedBy?, completedAt?, completedBy?, clinicalNote, tests[], billId?`.
- **LabTestOrder:** `testId, name, price, unit, range, status (Pending|Done|Cancelled), result|null, previous[], cancelled? {by, at, reason, resolution}`.
- **LabResult:** `value, flag (Normal|High|Low|Abnormal|Critical), comment?, file? {name, size, url}, by, at`.

Tables: `lab_task`, `lab_test_order (task_id, idx, …)`, `lab_result (id, task_id, idx, value, flag, comment, file_url, by_*, at, replaced_at NULL, replaced_by_* NULL, replace_reason NULL)`.
The current result is the row with `replaced_at IS NULL`, and older rows make up `previous[]`.

## Billing

- **Bill:** `id (BL-00001), hospitalId, patientId, service (Registration|Consultation|Pharmacy|Laboratory), ref {type, id}, lines[], createdAt, createdBy, adjustments[], cancelled?, refund?`.
- **BillLine:** `desc, qty, unit, amount, drugId?, testId?`.
- **BillAdjustment:** `at, by, line, from, to, reason`.
- **RefundRequest:** `amount, reason, status (Requested|Approved|Rejected), requestedBy, at, decidedBy?, decidedAt?, note?`.
- **Transaction:** `id (TX-00001), billId, hospitalId, patientId, service, type (Payment|Refund), amount, method (Online|Cash|Bank transfer|POS), reference, status (Successful|Failed), at, recordedBy, platformFee`.

**Return derived totals with every bill:** `totals: {total, paid, refunded, net, balance, status, credit}` (business-rules.md §5).

```sql
CREATE TABLE bill (id NVARCHAR(20) PRIMARY KEY, hospital_id NVARCHAR(20), patient_id NVARCHAR(20) REFERENCES patient(id),
  service VARCHAR(20), ref_type VARCHAR(20), ref_id NVARCHAR(20), created_at DATETIMEOFFSET, created_by_id NVARCHAR(20),
  created_by_name NVARCHAR(120), created_by_role NVARCHAR(80), cancelled_at DATETIMEOFFSET NULL, cancelled_by_id NVARCHAR(20) NULL,
  cancelled_by_name NVARCHAR(120) NULL, cancel_reason NVARCHAR(400) NULL);
CREATE TABLE bill_line (bill_id NVARCHAR(20) REFERENCES bill(id), idx INT, description NVARCHAR(200), qty INT,
  unit DECIMAL(18,0), amount DECIMAL(18,0), drug_id NVARCHAR(20) NULL, test_id NVARCHAR(40) NULL, PRIMARY KEY (bill_id, idx));
CREATE TABLE bill_adjustment (id BIGINT IDENTITY PRIMARY KEY, bill_id NVARCHAR(20), at DATETIMEOFFSET, by_id NVARCHAR(20),
  by_name NVARCHAR(120), line NVARCHAR(200), from_amount DECIMAL(18,0) NULL, to_amount DECIMAL(18,0), reason NVARCHAR(400));
CREATE TABLE refund_request (bill_id NVARCHAR(20) PRIMARY KEY REFERENCES bill(id), amount DECIMAL(18,0), reason NVARCHAR(400),
  status VARCHAR(10), requested_by_id NVARCHAR(20), requested_by_name NVARCHAR(120), requested_at DATETIMEOFFSET,
  decided_by_id NVARCHAR(20) NULL, decided_by_name NVARCHAR(120) NULL, decided_at DATETIMEOFFSET NULL, note NVARCHAR(400) NULL);
CREATE TABLE [transaction] (id NVARCHAR(20) PRIMARY KEY, bill_id NVARCHAR(20) REFERENCES bill(id), hospital_id NVARCHAR(20),
  patient_id NVARCHAR(20), service VARCHAR(20), type VARCHAR(10), amount DECIMAL(18,0), method VARCHAR(20),
  reference NVARCHAR(120), status VARCHAR(12), at DATETIMEOFFSET, recorded_by_id NVARCHAR(20), recorded_by_name NVARCHAR(120),
  recorded_by_role NVARCHAR(80), platform_fee DECIMAL(18,0) NOT NULL);
CREATE INDEX ix_tx_hosp_at ON [transaction](hospital_id, at DESC);
CREATE UNIQUE INDEX ux_tx_reference ON [transaction](reference) WHERE method = 'Online';  -- a provider reference is recorded once
```

## Roster

`roster[hospitalId][YYYY-MM-DD][staffId] = {start: "HH:mm", end: "HH:mm"}`. Warnings are computed (`RosterWarning {type: rest|gap, date, staffId?, text}`).

```sql
CREATE TABLE roster_shift (hospital_id NVARCHAR(20), day DATE, staff_id NVARCHAR(20) REFERENCES staff(id),
  start_time TIME(0), end_time TIME(0), PRIMARY KEY (hospital_id, day, staff_id));
```

## Notifications, email outbox, audit

- **Notification:** `id, hospitalId|null, to (staff or super admin id), text, link (route path), at, read, email`.
- **OutboxEmail:** `id, to, subject, at` (the demo stands in for a real mailer; the backend sends real emails).
- **AuditEntry:** `id (AU-000001), at, by, hospitalId|null, action, entity, entityId, patientId|null, changes[] {field, from, to}`.

```sql
CREATE TABLE notification (id NVARCHAR(20) PRIMARY KEY, hospital_id NVARCHAR(20) NULL, recipient_id NVARCHAR(20),
  text NVARCHAR(400), link NVARCHAR(200), at DATETIMEOFFSET, is_read BIT DEFAULT 0, emailed BIT DEFAULT 0);
CREATE INDEX ix_notif_to ON notification(recipient_id, at DESC);
CREATE TABLE audit_entry (id NVARCHAR(20) PRIMARY KEY, at DATETIMEOFFSET, by_id NVARCHAR(20), by_name NVARCHAR(120),
  by_role NVARCHAR(80), hospital_id NVARCHAR(20) NULL, action NVARCHAR(120), entity NVARCHAR(40), entity_id NVARCHAR(60),
  patient_id NVARCHAR(20) NULL, changes_json NVARCHAR(MAX));
CREATE INDEX ix_audit_hosp ON audit_entry(hospital_id, at DESC);
CREATE INDEX ix_audit_patient ON audit_entry(patient_id, at DESC);
```

## Patient history (read model)

`GET /patients/{id}/history` returns `HistoryEvent[] {at, kind (registration|consultation|prescription|dispensing|lab-request|lab-result), title, by?, ref?}`,
newest first, built from the tables above. See `history()` in `core.ts`.
