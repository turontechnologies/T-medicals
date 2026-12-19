# API contract

**Author:** Adedara Samuel

One endpoint per user action in the UI. Paths are relative to `/api/v1` and are mirrored in
[`src/lib/api/endpoints.ts`](../src/lib/api/endpoints.ts). Entity shapes are in [domain-model.md](domain-model.md).
The rules behind each action are in [business-rules.md](business-rules.md). The **Ref** column names the `core.ts` function that already
implements the behaviour.

## Conventions

- **Envelope:** `{ "success": true, "message": null, "data": …, "timestamp": "…" }` (`types/api.ts`).
- **Lists:** `?page=0&size=20&sort=at,desc` plus filters, returning `PageResponse<T> {content, page, size, totalElements, totalPages, last}`.
  Small reference lists (roles, fees, drugs for a picker) may return a plain array.
- **Errors:**

  | Status | When                                                                                 |
  | ------ | ------------------------------------------------------------------------------------ |
  | 400    | Validation failed. Return `message`, plus `data: {field: message}` for field errors. |
  | 401    | No or expired token. The client refreshes once, then signs out.                      |
  | 403    | Missing permission. Use the "Your role can’t …" message from business-rules.md §2.   |
  | 404    | Not found, or belongs to another hospital. Never reveal that it exists.              |
  | 409    | Rule or state conflict, e.g. "This bill is already paid."                            |

- **Auth:** `Authorization: Bearer <JWT>`. Claims: `sub` (user id), `kind` (`staff`|`super`), `hid` (hospital id for staff).
  Hospital endpoints read the hospital **only** from `hid`.
- **Who:** the actor snapshot (`by`, `recordedBy` …) is always taken from the token, never from the body.
- Every mutation returns the updated resource (with derived fields such as `totals` and `status`) so the client can
  update its cache without a refetch.

---

## Auth

| Method & path                | Body                | Returns / notes                                                                                                       |
| ---------------------------- | ------------------- | --------------------------------------------------------------------------------------------------------------------- |
| POST `/auth/login`           | `{email, password}` | `{accessToken, refreshToken, me}`. Rejects Disabled accounts and staff of non-Active hospitals. Updates `lastSignIn`. |
| POST `/auth/refresh`         | `{refreshToken}`    | New token pair.                                                                                                       |
| POST `/auth/logout`          | –                   | Revokes the refresh token.                                                                                            |
| GET `/auth/me`               | –                   | `Me` (staff or super) **including** `role` name and `perms`, plus the hospital (name, code, logo) for staff.          |
| POST `/auth/accept-invite`   | `{token, password}` | Invited → Active.                                                                                                     |
| POST `/auth/forgot-password` | `{email}`           | Always 200 (don't reveal whether the account exists).                                                                 |
| POST `/auth/reset-password`  | `{token, password}` |                                                                                                                       |

## Dashboard

| GET `/dashboard/summary` | Counts and lists for the role's home screen: today's patients and registrations, queue, pending pharmacy and lab tasks, today's collections, low stock, and who is on shift. See `components/screens/dashboard.tsx`. |
| ------------------------ | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |

## Patients (`patients` module)

| Method & path                | Perm             | Body / query                                                                                                                         | Ref               | Side effects                                                                  |
| ---------------------------- | ---------------- | ------------------------------------------------------------------------------------------------------------------------------------ | ----------------- | ----------------------------------------------------------------------------- |
| GET `/patients`              | 1                | `q` (name, ID, phone), `status`, `from`, `to`, paging                                                                                | –                 |                                                                               |
| POST `/patients`             | 2                | `PatientInput` (name, sex, dob, phone, email, address, nok?, blood?, genotype?, allergies?, conditions?, medications?, hmo?, photo?) | `registerPatient` | Creates the Registration bill. Returns the patient with `registrationBillId`. |
| GET `/patients/{id}`         | 1                | –                                                                                                                                    | –                 |                                                                               |
| PATCH `/patients/{id}`       | 3                | Partial patient                                                                                                                      | `updatePatient`   | Audit with field changes.                                                     |
| GET `/patients/{id}/history` | 1                | –                                                                                                                                    | `history`         | `HistoryEvent[]`                                                              |
| GET `/patients/{id}/bills`   | 1 (or finance 1) | –                                                                                                                                    | –                 | Bills with `totals`                                                           |
| GET `/patients/{id}/audit`   | 1                | paging                                                                                                                               | –                 |                                                                               |

## Consultations (`consultation` module)

| Method & path                       | Perm              | Body                                                                                      | Ref                    | Side effects                                                               |
| ----------------------------------- | ----------------- | ----------------------------------------------------------------------------------------- | ---------------------- | -------------------------------------------------------------------------- |
| GET `/consultations`                | 1                 | `status`, `doctorId`, `date`, `q`                                                         | `consultVisible`       | Doctors get only their own and unassigned ones.                            |
| POST `/consultations`               | 2 (or patients 2) | `{patientId, typeId, doctorId?}`                                                          | `bookConsultation`     | Creates the Consultation bill.                                             |
| GET `/consultations/{id}`           | 1                 | –                                                                                         | –                      |                                                                            |
| POST `/consultations/{id}/start`    | 3                 | –                                                                                         | `startConsultation`    | 409 while unpaid.                                                          |
| PATCH `/consultations/{id}`         | 3                 | `ClinicalNotes & {orders?: {rx, tests, labNote, step}}`                                   | `saveConsultation`     | Before completion: save and draft. After completion: becomes an amendment. |
| POST `/consultations/{id}/complete` | 3                 | `{notes: ClinicalNotes & {labNote?}, prescription: PrescriptionInput[], tests: string[]}` | `completeConsultation` | Creates the Pharmacy and/or Lab task with bills, and sends notifications.  |

## Pharmacy (`pharmacy` module)

| Method & path                                               | Perm           | Body                               | Ref                                                   |
| ----------------------------------------------------------- | -------------- | ---------------------------------- | ----------------------------------------------------- |
| GET `/pharmacy/tasks`                                       | 1              | `status`, `q`                      | –                                                     |
| GET `/pharmacy/tasks/{id}`                                  | 1              | –                                  | –                                                     |
| PUT `/pharmacy/tasks/{id}/items/{i}/bill-quantity`          | 2              | `{billQty, reason}`                | `adjustPharmacyItem`                                  |
| POST `/pharmacy/tasks/{id}/items/{i}/substitution`          | 2              | `{drugId, reason}`                 | `proposeSubstitute` (emails the doctor)               |
| POST `/pharmacy/tasks/{id}/items/{i}/substitution/decision` | consultation 3 | `{approve}`                        | `decideSubstitute`                                    |
| POST `/pharmacy/tasks/{id}/dispense`                        | 2              | `{quantities: {[itemIndex]: qty}}` | `dispense` (reduces stock in the same DB transaction) |
| POST `/pharmacy/tasks/{id}/cancel`                          | 2              | `{reason}`                         | `cancelPharmTask`                                     |
| GET `/pharmacy/drugs`                                       | 1              | `q`, `category`, `stock`           | – (return `stockStatus` per drug)                     |
| POST `/pharmacy/drugs` · PUT `/pharmacy/drugs/{id}`         | 3              | `DrugInput`                        | `saveDrug`                                            |
| POST `/pharmacy/drugs/{id}/restock`                         | 3              | `{qty, expiry?}`                   | `restock`                                             |

## Laboratory (`laboratory` module)

| Method & path                           | Perm | Body                                                                                                                     | Ref                               |
| --------------------------------------- | ---- | ------------------------------------------------------------------------------------------------------------------------ | --------------------------------- |
| GET `/lab/tasks`                        | 1    | `status`, `q`                                                                                                            | –                                 |
| GET `/lab/tasks/{id}`                   | 1    | –                                                                                                                        | –                                 |
| POST `/lab/tasks/{id}/start`            | 2    | –                                                                                                                        | `startLab`                        |
| PUT `/lab/tasks/{id}/tests/{i}/result`  | 2    | `{value, flag, comment?, file?, reason?}` (`reason` required when correcting; `file` as multipart or a prior upload URL) | `enterResult`                     |
| POST `/lab/tasks/{id}/tests/{i}/cancel` | 2    | `{reason, resolution: "refund"\|"credit"}`                                                                               | `cancelTest`                      |
| POST `/lab/tasks/{id}/complete`         | 2    | –                                                                                                                        | `completeLab` (emails the doctor) |

## Finance (`finance` module)

| Method & path                      | Perm                | Body / query                                  | Ref                                                                                                                    |
| ---------------------------------- | ------------------- | --------------------------------------------- | ---------------------------------------------------------------------------------------------------------------------- |
| GET `/finance/summary`             | 1                   | `from`, `to` (period)                         | – KPIs, a revenue series by day, week or month, and a split by service (see `finance.tsx`)                             |
| GET `/bills`                       | 1                   | `q`, `service`, `status`, `from`, `to`        | –                                                                                                                      |
| GET `/bills/{id}`                  | 1                   | –                                             | `totals` included, with the bill's transactions                                                                        |
| POST `/bills/{id}/payments`        | 2 (none for Online) | `{amount, method, reference?}`                | `recordPayment`                                                                                                        |
| POST `/payments/online/initialize` | any                 | `{billId, amount}`                            | Returns the provider `reference` and access code for the Paystack popup                                                |
| POST `/payments/online/verify`     | any                 | `{billId, reference}`                         | **Server** calls Paystack _verify_, checks the amount and status, then records the payment (idempotent on `reference`) |
| POST `/bills/{id}/refund`          | 2                   | `{amount, reason}`                            | `requestRefund`                                                                                                        |
| POST `/bills/{id}/refund/decision` | 3                   | `{approve, note?}`                            | `decideRefund`                                                                                                         |
| POST `/bills/{id}/cancel`          | 3                   | `{reason}`                                    | `cancelBill`                                                                                                           |
| GET `/transactions`                | 1                   | `q`, `billId`, `method`, `type`, `from`, `to` | –                                                                                                                      |
| GET `/transactions/export`         | 1                   | same filters                                  | CSV (`text/csv`)                                                                                                       |

> **Paystack:** the frontend (`components/tm/payment.tsx`) opens the Paystack inline popup with the public key and
> reference, then calls `/payments/online/verify`. Also handle Paystack's **webhook** (`charge.success`) server-side,
> using the same idempotent record-payment path, so a closed browser never loses a payment.

## Staff & accounts (`staff`, `settings` modules)

| Method & path                             | Perm       | Body                                                                              | Ref                                                                            |
| ----------------------------------------- | ---------- | --------------------------------------------------------------------------------- | ------------------------------------------------------------------------------ |
| GET `/staff`                              | staff 1    | `q`, `roleId`, `department`, `status`                                             | –                                                                              |
| POST `/staff` · PATCH `/staff/{id}`       | staff 2    | `StaffInput` (`status: "Suspended"` disables the account; `"Active"` restores it) | `saveStaff`                                                                    |
| GET `/staff/{id}`                         | staff 1    | –                                                                                 | Include work counts (consultations, dispensings, lab tasks, payments recorded) |
| PUT `/staff/{id}/account`                 | settings 3 | `{status: "Active"\|"Disabled"}` (not yourself)                                   | `setAccount`                                                                   |
| POST `/staff/{id}/account/invite`         | settings 3 | – (only while Invited)                                                            | `sendAccountEmail`                                                             |
| POST `/staff/{id}/account/password-reset` | settings 3 | –                                                                                 | `sendAccountEmail`                                                             |

## Roster (`roster` module)

| Method & path                     | Perm | Body / query             | Ref                                  |
| --------------------------------- | ---- | ------------------------ | ------------------------------------ |
| GET `/roster?week=YYYY-MM-DD`     | 1    | Monday of the week       | `{[day]: {[staffId]: {start, end}}}` |
| PUT `/roster/{date}/{staffId}`    | 2    | `{start, end}`           | `setShift`                           |
| DELETE `/roster/{date}/{staffId}` | 2    | –                        | `setShift(null)`                     |
| POST `/roster/copy-week`          | 2    | `{fromMonday, toMonday}` | `copyWeek`                           |
| GET `/roster/warnings?week=`      | 1    | –                        | `rosterClashes`                      |

The shift dialog's "also apply to" days are sent as several PUTs, or add a bulk `PUT /roster` with `[{date, staffId, start, end}]`.

## Settings (`settings` module)

| Method & path                                             | Perm  | Body                          | Ref                                                             |
| --------------------------------------------------------- | ----- | ----------------------------- | --------------------------------------------------------------- |
| GET / PATCH `/settings/hospital`                          | 1 / 2 | Hospital details (not `code`) | `saveHospitalDetails`                                           |
| GET / PUT `/settings/fees`                                | 1 / 2 | `Fees`                        | `saveFees`                                                      |
| GET `/settings/roles` · POST · PUT `/settings/roles/{id}` | 1 / 3 | `{name, description?, perms}` | `saveRole`                                                      |
| DELETE `/settings/roles/{id}`                             | 3     | –                             | `deleteRole`                                                    |
| GET `/settings/modules`                                   | 1     | –                             | `MODULES` (labels per level), or keep this static in the client |

## Notifications & audit

| Method & path                   | Body                                                              | Ref               |
| ------------------------------- | ----------------------------------------------------------------- | ----------------- |
| GET `/notifications/me`         | `unread?`, paging                                                 | `myNotifications` |
| POST `/notifications/{id}/read` | –                                                                 | `markRead(id)`    |
| POST `/notifications/read-all`  | –                                                                 | `markRead()`      |
| GET `/audit`                    | `q`, `entity`, `entityId`, `patientId`, `from`, `to` (settings 1) | –                 |

---

## Platform (Super Admin): `/platform/*`

| Method & path                                               | Area & level    | Body / query                                                      | Ref                                                                                                                       |
| ----------------------------------------------------------- | --------------- | ----------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------- |
| GET `/platform/dashboard`                                   | dashboard 1     | –                                                                 | Counts and per-hospital revenue (`month`\|`year`\|`all`)                                                                  |
| GET `/platform/hospitals`                                   | hospitals 1     | `q`, `status`                                                     | Include `stats {patients, staff, collectedThisMonth, commissionThisMonth}`                                                |
| POST `/platform/hospitals`                                  | hospitals 2     | `HospitalInput` + `admins[]` (≥1)                                 | `onboardHospital`                                                                                                         |
| GET / PATCH `/platform/hospitals/{id}`                      | hospitals 1 / 2 | details (code immutable)                                          | `saveHospitalDetails`                                                                                                     |
| PUT `/platform/hospitals/{id}/status`                       | hospitals 3     | `{status}`                                                        | `setHospitalStatus` (first activation provisions roles, fees and admin accounts, and emails them)                         |
| GET `/platform/hospitals/{id}/patients`                     | patients 1      | `q`, `status`                                                     | List only, no clinical data                                                                                               |
| GET `/platform/hospitals/{id}/staff`                        | hospitals 1     | `q`                                                               |                                                                                                                           |
| GET `/platform/hospitals/{id}/transactions`                 | finance 1       | `q`, `billId`, `method`                                           | Include `platformFee`                                                                                                     |
| GET `/platform/hospitals/{id}/audit`                        | hospitals 1     | `q`                                                               |                                                                                                                           |
| GET `/platform/patients/{id}`                               | patients 1      | –                                                                 | **Read-only full record. Writes the audit entry "Viewed patient record (Super Admin)" on every call** (`logPatientView`). |
| GET `/platform/finance`                                     | finance 1       | –                                                                 | KPIs and a by-hospital table (month, year, all time)                                                                      |
| GET `/platform/finance/commission`                          | finance 1       | `kind=daily\|weekly\|monthly`                                     | Series (30 days, 12 weeks or 12 months)                                                                                   |
| GET `/platform/finance/export`                              | finance 2       | –                                                                 | CSV of transactions with commission                                                                                       |
| GET / PATCH `/platform/settings`                            | settings 1 / 2  | platform info                                                     | `savePlatform`                                                                                                            |
| PUT `/platform/settings/commission`                         | settings 3      | `Commission` (rate between 0 and 100, or fixed > 0)               | `savePlatform({commission})` (new transactions only)                                                                      |
| GET / POST `/platform/users` · PATCH `/platform/users/{id}` | settings 3      | `{name, email, phone?, roleId}` (email unique)                    | `savePlatformUser` (a new user is Invited and emailed)                                                                    |
| PUT `/platform/users/{id}/status`                           | settings 3      | `{status}` (not yourself)                                         | `setPlatformUserStatus`                                                                                                   |
| GET / POST `/platform/roles` · PUT `/platform/roles/{id}`   | settings 3      | `{name, description?, perms}` (locked roles are read-only)        | `savePlatformRole`                                                                                                        |
| GET `/platform/audit`                                       | settings 1      | `q`, `where` (`platform`\|hospital id), `kind` (`super`\|`views`) |                                                                                                                           |

---

## Invalidation map (TanStack Query)

After a mutation succeeds, invalidate these `queryKeys` (from `src/lib/query/query-keys.ts`):

| Mutation                                     | Invalidate                                                                                                                                |
| -------------------------------------------- | ----------------------------------------------------------------------------------------------------------------------------------------- |
| Register or edit a patient                   | `patients.all`, `bills.all`, `dashboard.all`                                                                                              |
| Book, start, save or complete a consultation | `consultations.all`, `bills.all`, `pharmacyTasks.all`, `labTasks.all`, `patients.history(id)`, `dashboard.all`                            |
| Any payment, refund or bill cancel           | `bills.all`, `transactions.all`, `finance.all`, `patients.all`, `consultations.all`, `pharmacyTasks.all`, `labTasks.all`, `dashboard.all` |
| Pharmacy task actions                        | `pharmacyTasks.all`, `bills.all`, `drugs.all`                                                                                             |
| Drug save or restock                         | `drugs.all`                                                                                                                               |
| Lab actions                                  | `labTasks.all`, `bills.all`, `patients.all`                                                                                               |
| Staff, account, role or fee changes          | `staff.all`, `settings.all`                                                                                                               |
| Roster changes                               | `roster.all`                                                                                                                              |
| Notification read                            | `notifications.all`                                                                                                                       |
| Any platform mutation                        | `platform.all`                                                                                                                            |

Any mutation also writes audit rows, so invalidate `audit.all` when an audit screen is open (or poll it).
