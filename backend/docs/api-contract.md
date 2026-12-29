# T-Medical API contract

**Version:** 1.23 (29 Dec 2026) · **Owner:** Backend · **Audience:** Frontend

This document is the source of truth for every request and response between the T-Medical web app and the API. It covers every screen in the prototype (`T-Medical.html`, v15) and every story in the *T-Medical User Stories Guide*. Field names match `frontend/src/types/domain.ts`. Where a list row or screen needs more than the entity (a patient's name next to a bill, for example), the response carries it so the client never has to fetch rows one by one.

Each endpoint is marked:

- **Built**: live on the API now, with tests.
- **Planned**: this is the agreed shape. Build the screen against it. If the shape has to change, the backend will bump the version above and list the change in the changelog at the end.

---

## Contents

1. [Conventions](#1-conventions)
2. [Shared shapes](#2-shared-shapes)
3. [Auth](#3-auth) (Built)
4. [Dashboard](#4-dashboard)
5. [Patients](#5-patients) (mostly Built)
6. [Consultations](#6-consultations)
7. [Pharmacy](#7-pharmacy)
8. [Laboratory](#8-laboratory)
9. [Bills, payments and refunds](#9-bills-payments-and-refunds) (Built)
10. [Finance reports](#10-finance-reports)
11. [Staff](#11-staff)
12. [Roster](#12-roster)
13. [Hospital settings](#13-hospital-settings)
14. [Notifications](#14-notifications)
15. [Audit log](#15-audit-log)
16. [Platform (Super Admin)](#16-platform-super-admin)
17. [Cache invalidation map](#17-cache-invalidation-map)
18. [Changelog](#18-changelog)

---

## 1. Conventions

### 1.1 Base URL and headers

| | |
|---|---|
| Base URL | `{NEXT_PUBLIC_API_BASE_URL}`, e.g. `http://localhost:8080/api/v1`. Every path below is relative to it. |
| Auth header | `Authorization: Bearer <accessToken>` on everything except the public auth endpoints. |
| Body | `Content-Type: application/json; charset=utf-8`. CSV exports respond with `text/csv`. |
| CORS | `Content-Disposition` is listed in `Access-Control-Expose-Headers`, so the page can read the server's file name on CSV exports and files. |
| Interactive docs | Swagger UI at `/swagger-ui.html` and OpenAPI JSON at `/v3/api-docs` (dev and staging only). |

### 1.2 Response envelope

Every JSON response uses one envelope (`types/api.ts`):

```json
{
  "success": true,
  "message": "Hospital onboarded.",
  "data": { },
  "timestamp": "2026-12-21T09:14:03.118Z"
}
```

- `message` is optional on success. When present, it is a ready-made toast, so show it as is.
- On failure, `success` is `false`, `message` is the user-facing sentence to show, and `data` is usually absent.

### 1.3 Errors

| Status | Meaning | What the client does |
|---|---|---|
| 400 | Validation failed. `message` is `"Check the highlighted fields."` and `data` is `{ "<field>": "<message>" }`. Nested fields use dots and indexes, e.g. `admins[0].email`. A rule broken by a single value (e.g. "Use 2 to 4 letters for the short code.") also comes as 400, with only `message`. | Show `data` messages under the matching inputs. Otherwise show `message`. |
| 401 | No token, a bad token or an expired token, and failed sign-ins. | Refresh once (§3.2). If that fails, sign out. On `/auth/login`, show `message`. |
| 403 | Signed in, but not allowed: missing permission, wrong kind of user, or account disabled. | Show `message`, e.g. "Your role can’t record payments. Ask your hospital admin for access." |
| 404 | The record does not exist, or it belongs to another hospital. These two cases are deliberately indistinguishable. | Show the screen's "not found" empty state. |
| 405 | Wrong HTTP method. | This is a client bug. |
| 409 | A business-rule or state conflict, e.g. "This bill is already paid." Also returned when two people edit the same record at once: "Someone else just changed this. Refresh and try again." | Show `message`. On the concurrent-edit message, refetch. |
| 429 | Too many tries: sign-in and forgot-password only (§3.1, §3.7). `message` says how long to wait, e.g. "Too many sign-in attempts. Try again in 15 minutes." The `Retry-After` header gives the wait in seconds. | Show `message`. Don't retry automatically. Disable the button until `Retry-After` has passed if you like. |
| 500 | "Something went wrong on our side. Try again in a moment." | Show it. The details are in the server log. |

Every message is written for the end user, in sentence case, with curly apostrophes (’). Show it verbatim. Don't build your own text from status codes.

### 1.4 Lists and paging

List endpoints take `?page=0&size=20` (page is zero-based; size is clamped to 1–100) and return:

```json
{
  "content": [ ],
  "page": 0,
  "size": 20,
  "totalElements": 134,
  "totalPages": 7,
  "last": false
}
```

The server applies each list's default order, so the client sends no `sort` parameter. Short reference lists (roles, consultation types, a drug picker) return a plain array, and each endpoint says which it returns.

**Search** (`q`) is case-insensitive and matches "contains". Spaces are ignored when matching phone numbers and IDs. `%` and `_` are treated as ordinary characters.

**Tabs with counts.** Where a screen shows tab counts (e.g. "Queue (4)"), the list endpoint takes a `view` parameter, and a separate `/counts` endpoint returns every tab's count in a single call.

### 1.5 Values

| Kind | Format |
|---|---|
| Instant (`*At`) | ISO-8601 UTC string, e.g. `"2026-12-21T09:14:03Z"`. |
| Date (`dob`, `expiry`, `employedAt`, roster days) | `"YYYY-MM-DD"`. |
| "Today", "this week", "this month" | Worked out by the server in the hospital's timezone (`Africa/Lagos`, UTC+1). Weeks start on Monday. |
| Money | Whole Naira as integers (`2000` means ₦2,000). There are no kobo and no floats. The client formats with `toLocaleString("en-NG")`. |
| Enums | Sent and received as the **display label** in `domain.ts`, e.g. `"Pending payment"`, `"Partially Paid"`, `"Bank transfer"`, `"Counter / Reception"`. Query-string filters use the same labels, URL-encoded. |
| Missing values | Fields with no value are **left out** of responses (so an optional `?` field in TypeScript simply isn't there). Fields typed `T \| null` in `domain.ts` (e.g. `lastSignIn`, `FieldChange.from`, `Bill.refund`) are always present and may be `null`. |
| Images and files | Sent inline as data URLs (`data:image/png;base64,…`) or `https://` URLs. Limits: photos and logos 2 MB, lab result files 5 MB. |

### 1.6 IDs

The server issues every ID. A client never sends one when creating a record.

| Record | Format | Example |
|---|---|---|
| Hospital | `H-` + 3 digits | `H-001` |
| Super Admin | `SA-` + 3 digits | `SA-001` |
| Staff | `{CODE}-ST` + 3 digits, counted per hospital | `HSH-ST001` |
| Patient | `{CODE}-` + 6 digits, counted per hospital | `HSH-000042` |
| Consultation · Rx task · Lab task | `CN-` · `RX-` · `LB-` + 5 digits | `CN-00057` |
| Bill · Transaction | `BL-` · `TX-` + 5 digits | `BL-00057` |
| Role | `{hospitalId}-{slug}` for default roles, `{hospitalId}-R` + 3 digits for custom ones | `H-001-doctor` |
| Platform role | `PR-` + 2 digits | `PR-01` |
| Drug | `DR-` + 5 digits | `DR-00012` |
| Consult type · Lab test | A lower-case code, unique within the hospital | `general` · `fbc` |
| Notification · Audit | `NT-` · `AU-` + 6 digits | `AU-000981` |

Treat IDs as opaque strings. Don't parse them.

### 1.7 Permissions

A hospital staff member's `perms` (on `/auth/me`) gives a level per module:

| Level | Meaning |
|---|---|
| 0 | No access. Hide the module. |
| 1 | View. |
| 2 | Create and edit. |
| 3 | Full: approve, delete, configure. |

The modules are `patients`, `consultation`, `pharmacy`, `laboratory`, `finance`, `staff`, `roster` and `settings`. Each endpoint below lists the level it needs as `module ≥ n`. The UI should hide or disable what the level doesn't allow. The server checks again regardless, and refuses with 403 "Your role can’t {action}. Ask your hospital admin for access."

Super Admins have `perms` per area (`dashboard`, `hospitals`, `patients`, `finance`, `settings`), at the same levels. When a Super Admin lacks the level, the refusal reads "Your role can’t {action}. Ask a Super Admin for access." A hospital staff member calling `/platform/*` gets 403 "Only T-Medical admins can do this." A Super Admin calling a hospital endpoint gets 403 "Only hospital staff can do this."

**Tenancy:** hospital endpoints take the hospital from the access token, never from the URL or body. A record from another hospital returns 404.

### 1.8 Who did it

Whenever a record says who acted (`by`, `createdBy`, `recordedBy`, `requestedBy`, `decidedBy`), the server sets it from the access token as an `ActorRef`. The client never sends it.

### 1.9 Writes return the result

Every create and update returns the full updated resource, with the same shape as its GET, including derived fields such as `totals`, `status` and `stockStatus`. So the client can update its cache from the response. §17 lists what else to refetch.

### 1.10 Audit and email are automatic

Every state change writes an audit entry in the same database transaction. Invites, password links and notification emails are queued in that transaction too, and only go out once it commits, so a failed request sends nothing. If the mail server is down, an email is retried 1, 5, 30, 120, 360 and 720 minutes after each failure (about 21 hours), then given up on and logged for the backend team. The client never calls an "audit" or "send email" endpoint.

---

## 2. Shared shapes

Responses reuse these shapes. They are written in TypeScript to line up with `domain.ts`.

```ts
type ActorRef = { id: string; name: string; role: string };
type FieldChange = { field: string; from: unknown | null; to: unknown | null };

/** Patient summary on rows that show a patient (bills, queue, tasks). */
type PatientRef = {
  id: string; name: string; sex: string; dob: string; age: number;
  phone: string; photo?: string; allergies: string[];
};

/** Staff summary (doctor on a consultation, people on the roster). */
type StaffRef = { id: string; name: string; title: string; photo?: string };

/** Derived bill money, always computed by the server (business-rules.md §4). */
type BillTotals = {
  total: number;     // sum of line amounts
  paid: number;      // successful payments
  refunded: number;  // successful refunds
  net: number;       // paid - refunded
  balance: number;   // max(0, total - net); 0 when cancelled
  credit: number;    // max(0, net - total): overpaid
  status: BillStatus;
};

type Page<T> = {
  content: T[]; page: number; size: number;
  totalElements: number; totalPages: number; last: boolean;
};
```

---

## 3. Auth

**Built.** Every endpoint in this section is live.

**Roles come from signing in. There is no role switcher.** The prototype's role switcher is a demo tool only. Leave it out of the app. Whoever signs in gets the role an admin assigned to their account (Staff, §11), and that role alone decides what they can see and do:

- Build the navigation, screens and buttons from `GET /auth/me` (§3.4): `role`, `perms` (§1.7) and, for staff, `departments`. Then use the `can` flags on each record for row-level actions such as start, pay or amend.
- The server never takes a role, a permission level or "act as" from the client. Tokens carry only who you are and your session, and the server loads your role again on every request. A hidden button is for convenience only. Calling the endpoint anyway returns 403.
- When an admin changes someone's role, the change applies on their next request without signing out. Call `/auth/me` again after a 403, or when the app regains focus, so the menus stay current.
- To try another role, sign in as a staff member who has it. In development, create one account per role under Staff, for example a receptionist, a doctor, a pharmacist, a lab scientist and a cashier.

### 3.1 `POST /auth/login` · public · Built

```json
{ "email": "tunde@hsh.ng", "password": "••••••••" }
```

**200**

```json
{
  "accessToken": "eyJhbGciOiJIUzI1NiJ9…",
  "refreshToken": "8f0c…e1.Qm9v…",
  "me": { "kind": "staff", "id": "HSH-ST001" }
}
```

`me` has the same shape as `GET /auth/me` (§3.4), so the app can render straight away.

| Status | Message |
|---|---|
| 400 | `data.email` "Enter a valid email address." · `data.password` "Enter your password." |
| 401 | "That email or password isn’t right." (also returned for Invited accounts that have no password yet) |
| 403 | "Your account is disabled. Ask your admin for help." (account Disabled, or staff Suspended) |
| 403 | "Your hospital’s T-Medical workspace isn’t active. Contact T-Medical support." (staff of a Pending or Suspended hospital) |
| 429 | "Too many sign-in attempts. Try again in N minutes." with `Retry-After` in seconds (see below) |

Side effects: sets `lastSignIn` and writes the audit entry "Signed in".

**Limits.** After 5 failed sign-ins for one email within 15 minutes, that email gets 429, even with the right password, until the oldest of those failures is 15 minutes old. The same applies to 20 failures from one network address, for any email. A successful sign-in clears that email's count. The limit applies whether or not the email has an account, so a 429 never reveals which accounts exist.

### 3.2 `POST /auth/refresh` · public · Built

```json
{ "refreshToken": "8f0c…e1.Qm9v…" }
```

**200**: `{ "accessToken": "…", "refreshToken": "…" }`

- The access token lasts **15 minutes**. The refresh token lasts **7 days** and can be used **only once**: each refresh returns a new pair, and the client must store the new refresh token.
- If an already-used refresh token is presented again, the server treats it as theft and ends that session. The response is 401.
- If two tabs refresh at the same moment, one succeeds and the other gets 401. Share a single in-flight refresh across tabs (for example a promise in the Axios interceptor, plus `BroadcastChannel` to pass the new pair).
- 401 "Your session has ended. Sign in again." covers an expired, reused or revoked token, and an account that was disabled.

### 3.3 `POST /auth/logout` · signed in · Built

No body. **200**, with `data` absent. Ends the current session, so its refresh token stops working, and writes the audit entry "Signed out". The access token keeps working until it expires (at most 15 minutes), so the client should delete it.

### 3.4 `GET /auth/me` · signed in · Built

**Staff (200)**

```json
{
  "kind": "staff",
  "id": "HSH-ST001",
  "hospitalId": "H-001",
  "name": "Tunde Bakare",
  "title": "Hospital Administrator",
  "roleId": "H-001-admin",
  "role": "Global Admin",
  "perms": { "patients": 3, "consultation": 3, "pharmacy": 3, "laboratory": 3, "finance": 3, "staff": 3, "roster": 3, "settings": 3 },
  "departments": ["Administration"],
  "sex": "Male",
  "licence": "",
  "email": "tunde@hsh.ng",
  "phone": "+234 803 000 0000",
  "employedAt": "2026-12-20",
  "status": "Active",
  "account": { "status": "Active", "lastSignIn": "2026-12-21T08:02:11Z" },
  "hospital": { "name": "Harmony Specialist Hospital", "code": "HSH", "logo": "data:image/png;base64,…" }
}
```

`dob`, `address`, `photo` and `nok` appear only when set.

**Super Admin (200)**

```json
{
  "kind": "super",
  "id": "SA-001",
  "name": "Local Admin",
  "email": "admin@tmedical.ng",
  "phone": "",
  "roleId": "PR-01",
  "role": "Super Admin",
  "perms": { "dashboard": 3, "hospitals": 3, "patients": 3, "finance": 3, "settings": 3 },
  "status": "Active",
  "lastSignIn": "2026-12-21T08:00:00Z",
  "createdAt": "2026-12-19T10:00:00Z"
}
```

Call this on load and after any change to your own role. `perms` always reflects the current role, because the server reloads it on every request.

### 3.5 `POST /auth/accept-invite` · public · Built

### 3.6 `POST /auth/reset-password` · public · Built

Both take the same body:

```json
{ "token": "<from the email link>", "password": "at-least-8-chars" }
```

The email links are `{FRONTEND_URL}/accept-invite?token=…` and `{FRONTEND_URL}/reset-password?token=…`. Read `token` from the query string.

**200**, with `data` absent. Accepting an invite moves the account from Invited to Active. Either action ends every other session for that account. The user then signs in with the new password.

| Status | Message |
|---|---|
| 400 | `data.password` "Use at least 8 characters." · `data.token` "This link is incomplete." |
| 400 | "Use a shorter password (72 characters at most)." |
| 400 | "This link has expired or was already used. Ask for a new one." |

Invite links last 7 days and reset links last 1 hour. Each link works once, and sending a new link cancels older ones.

### 3.7 `POST /auth/forgot-password` · public · Built

`{ "email": "…" }` → **200**, whether or not the account exists. Show "If that email has an account, we’ve sent a link." An Invited account gets its invite again instead of a reset link.

**Limits.** 3 requests for one email, or 10 from one network address, per hour. The next one gets 429 "Too many password reset requests. Try again in N minutes." with `Retry-After` in seconds. Like sign-in, this happens whether or not the account exists.

If the mail server is down, the email is retried for about 21 hours (§1.10), so the link can arrive late. A reset link is valid for an hour from when it was made, and asking again sends a fresh one and retires the old.

---

## 4. Dashboard

### 4.1 `GET /dashboard` · staff · Built

This is the hospital home screen (story HA-01). It returns only the parts the caller's role can see, so the client renders whatever comes back. The rules follow the prototype's `Dashboard` in `dashboard.tsx`.

**200**

```json
{
  "greetingName": "Tunde",
  "hospitalName": "Harmony Specialist Hospital",
  "tiles": [
    { "key": "registered", "label": "Patients registered today", "value": 6,  "sub": "2 awaiting fee payment", "href": "/patients" },
    { "key": "queue",      "label": "In the queue",              "value": 4,  "sub": "3 for you or any doctor", "href": "/consultation" },
    { "key": "seen",       "label": "Seen today",                "value": 11, "sub": "1 in progress now", "href": "/consultation" },
    { "key": "dispense",   "label": "Ready to dispense",         "value": 2,  "sub": "1 awaiting payment", "href": "/pharmacy" },
    { "key": "lab",        "label": "Lab work to do",            "value": 3,  "sub": "2 awaiting payment", "href": "/laboratory" },
    { "key": "collected",  "label": "Collected today",           "value": 184500, "money": true, "sub": "23 payments", "href": "/finance" }
  ],
  "queue": [ /* ConsultationRow (§6.1), at most 6 */ ],
  "attention": [
    { "tone": "violet",  "text": "Pharmacy asks to swap Amoxicillin 500 mg for Azithromycin 500 mg (Amaka Obi)", "link": { "type": "pharmacyTask", "id": "RX-00012" } },
    { "tone": "success", "text": "Results ready for Amaka Obi", "link": { "type": "labTask", "id": "LB-00009" } },
    { "tone": "warning", "text": "3 drugs low, out of stock or expired", "link": { "type": "inventory" } },
    { "tone": "danger",  "text": "Refund of ₦5,000 on BL-00031 needs approval", "link": { "type": "bill", "id": "BL-00031" } },
    { "tone": "warning", "text": "4 bills from today still to be paid", "link": { "type": "transactions" } }
  ],
  "recentActivity": [
    { "id": "AU-000981", "at": "2026-12-21T09:02:00Z", "action": "Payment recorded", "entity": "Bill", "entityId": "BL-00057",
      "by": { "id": "HSH-ST002", "name": "Ngozi Eze", "role": "Receptionist" }, "patient": { "id": "HSH-000042", "name": "Amaka Obi" } }
  ],
  "onDuty": {
    "count": 7,
    "bands": [
      { "band": "M", "label": "Morning", "people": [
        { "staff": { "id": "HSH-ST004", "name": "Dr. Kemi Ade", "title": "Medical Officer", "photo": "data:image/…" },
          "start": "08:00", "end": "16:00", "label": "8am – 4pm" } ] }
    ]
  }
}
```

The server includes each part only when the caller's permissions allow it:

| Part | Included when | Value and `sub` |
|---|---|---|
| Tile `registered` | patients ≥ 1 | Patients created today · all patients still "Pending payment" ("2 awaiting fee payment") |
| Tile `queue` | consultation ≥ 1 | "Waiting" consultations · consultation 3: waiting for you or unassigned ("3 for you or any doctor"); below 3: "Awaiting payment" count ("2 awaiting payment") |
| Tile `seen` | consultation ≥ 1 | Completed today · "In progress" count ("1 in progress now") |
| `queue` | consultation ≥ 1 | At most 6 `ConsultationRow`s (§6.1): "In progress" first, then "Waiting" from the longest wait. `null` (left out) below consultation 1 |
| Tile `dispense` | pharmacy ≥ 1 | Processing or Partially Fulfilled tasks · Pending tasks ("1 awaiting payment") |
| Tile `lab` | laboratory ≥ 1 | Paid tasks still Pending or Processing · unpaid Pending tasks ("2 awaiting payment") |
| Tile `collected` | finance ≥ 1 | Successful payments today, whole naira, `money: true` · how many ("23 payments", "1 payment") |
| `attention` | see below | Always an array, `[]` when there is nothing |
| `recentActivity` | always | The last 8 audit entries for the hospital, leaving out any action containing "Bill created" or "Viewed". `patient` is left out when there is none |
| `onDuty` | always | Today's roster: active staff only, grouped by band (Morning, Afternoon, Night; empty bands left out), each band by start time then name. `count` is everyone on it |

- Counts for consultations follow the same who-sees-what rule as the queue (§6.1): a doctor counts only their own and unassigned patients.
- `money` is only sent on the money tile. `href` is the screen's path.
- "Today" is the hospital's day.
- `greetingName` is the first word of the person's name, without a leading "Dr.". The client adds "Good morning" and so on from the device clock.
- `onDuty` people: `label` is the roster label (§12). `photo` is left out when there is none.

`attention` items, in this order, at most 8 in all:

| Item | Shown to | Tone |
|---|---|---|
| "Pharmacy asks to swap X for Y (Patient)", one per waiting item on this doctor's prescriptions | consultation ≥ 3 | `violet` |
| "Results ready for Patient", the same list as `resultsReady` (§6.2): this doctor's lab requests completed in the last 3 days | consultation ≥ 3 | `success` |
| "N drugs low, out of stock or expired" (or "1 drug …") | pharmacy ≥ 1, when N > 0 | `warning` |
| "Refund of ₦X on BL-… needs approval", one per requested refund, oldest first | finance ≥ 3 | `danger` |
| "N bills from today still to be paid" (Unpaid or Partially Paid, made today) | finance ≥ 2, when N > 0 | `warning` |

**`link.type`** is one of `patient`, `consultation`, `pharmacyTask`, `labTask`, `bill`, `inventory`, `transactions`, `roster` or `staff`. `link.id` is left out for `inventory` and `transactions`. The client maps it to a route. The server never sends hash URLs.

Errors: 401 when signed out · 403 "Only hospital staff have a dashboard." for Super Admins (their home is §16.1).

---

## 5. Patients

Patient shape (`Patient` in `domain.ts`), plus derived fields:

```json
{
  "id": "HSH-000042",
  "hospitalId": "H-001",
  "status": "Active",
  "name": "Amaka Obi",
  "sex": "Female",
  "dob": "1990-04-02",
  "age": 36,
  "phone": "0803 123 4567",
  "email": "amaka@example.com",
  "address": "12 Allen Avenue, Ikeja",
  "nok": { "name": "Chidi Obi", "relationship": "Spouse", "phone": "0802…", "email": "", "address": "" },
  "blood": "O+",
  "genotype": "AA",
  "allergies": ["Penicillin"],
  "conditions": [],
  "medications": [],
  "hmo": { "provider": "AXA Mansard", "number": "AXA-55102" },
  "photo": "data:image/jpeg;base64,…",
  "credit": 0,
  "createdAt": "2026-12-20T10:00:00Z",
  "createdBy": { "id": "HSH-ST002", "name": "Ngozi Eze", "role": "Receptionist" },
  "registeredAt": "2026-12-20T10:03:00Z",
  "registrationBillId": "BL-00040",
  "lastVisitAt": "2026-12-21T09:30:00Z"
}
```

- `nok` and `hmo` are `null` when none is recorded. `allergies`, `conditions` and `medications` are always arrays, possibly empty.
- `registeredAt` is set once the registration fee is fully paid, which also moves the status from "Pending payment" to "Active".
- `lastVisitAt` is the most recent completed consultation. It is absent if there has been none.
- `credit` is money held for the patient after a cancelled lab test (§8.6). It goes up when the lab chooses `credit`; nothing spends it yet.
- `suspendedReason` is present only while the status is "Suspended".

### 5.1 `GET /patients` · patients ≥ 1 · Built

Query: `q` (name, patient ID or phone), `status` (`Active` | `Pending payment` | `Suspended`), `sex` (`Female` | `Male`), `page`, `size`.

**200** `Page<PatientRow>`, newest registration first.

```ts
type PatientRow = Pick<Patient, "id" | "name" | "sex" | "dob" | "phone" | "photo" | "status" | "registrationBillId">
  & { age: number; hmo: Hmo | null; lastVisitAt?: string; allergies: string[]; registrationBalance: number };
```

`registrationBalance` is what is still owed on the registration bill, so the "Take fee" button knows the amount without another request.

### 5.2 `POST /patients` · patients ≥ 2 · Built

This is the register-patient dialog (RC-01). Its steps are Personal → Medical → Insurance and next of kin. The client sends everything in one request at the end.

```json
{
  "name": "Amaka Obi",
  "sex": "Female",
  "dob": "1990-04-02",
  "phone": "0803 123 4567",
  "email": "amaka@example.com",
  "address": "12 Allen Avenue, Ikeja",
  "photo": "data:image/jpeg;base64,…",
  "blood": "O+",
  "genotype": "AA",
  "allergies": ["Penicillin"],
  "conditions": [],
  "medications": [],
  "hmo": { "provider": "AXA Mansard", "number": "AXA-55102" },
  "nok": { "name": "Chidi Obi", "relationship": "Spouse", "phone": "0802…" }
}
```

The required fields are `name`, `sex`, `dob` and `phone`. Everything else is optional. Send `hmo: null` for a self-pay patient.

**201** `{ "patient": Patient, "bill": Bill }`. The patient comes back with status "Pending payment", and `bill` is the registration bill (§9) carrying the hospital's current registration fee. The client then opens the payment dialog on `bill.id`.

| Status | Message |
|---|---|
| 400 | `data.name` "Enter the patient’s name." · `data.sex` "Choose sex." · `data.dob` "Enter a date of birth in the past." · `data.phone` "Enter a phone number." (also when it has fewer than 7 digits) · `data.email` "Check the email address." · `data.photo` "Use a photo under 2 MB." or "Use a JPG or PNG photo." (it must be a `data:image/…` URL) · `data["nok.phone"]`, `data["hmo.number"]` and similar when a nested field is missing |
| 409 | "A patient with this phone number and name is already registered (HSH-000042)." |

Duplicates are matched on the phone number's digits (spaces and dashes ignored) and the name (case ignored), within the hospital. The patient ID is counted per hospital: `HSH-000001`, `HSH-000002`, …

If the hospital's registration fee is ₦0, the bill is already "Fully Paid" and the patient comes back "Active".

Audit: "Patient registered" and "Bill created".

### 5.3 `GET /patients/{id}` · patients ≥ 1 · Built

**200** `Patient` (as above) with a `can` object, so the profile screen knows which sections to show:

```json
{
  "patient": { },
  "can": { "edit": true, "suspend": true, "notes": true, "prescriptions": true, "lab": true, "bills": true, "activity": true, "book": true }
}
```

| Section | Shown when |
|---|---|
| `notes` | consultation ≥ 3 |
| `prescriptions` | consultation ≥ 3 or pharmacy ≥ 1 |
| `lab` | consultation ≥ 3 or laboratory ≥ 1 |
| `bills` | finance ≥ 1 or patients ≥ 2 |
| `activity` | patients ≥ 3 or finance ≥ 3 |
| `edit`, `suspend` | patients ≥ 3 |
| `book` | patients ≥ 2, and the patient is Active |

The section endpoints below apply the same rules, and refuse with 403 when the section isn't allowed.

### 5.4 `PATCH /patients/{id}` · patients ≥ 3 · Built

The edit-patient dialog (RC-05). Send only the fields that changed, using the same fields as §5.2. Send `null` to clear `hmo`, `nok`, `photo`, `blood` or `genotype`.

**200** `Patient`. Audit: "Patient updated", with one `FieldChange` per changed field (nothing is logged when nothing changed). The photo is logged as `{ "field": "Photo", "from": null, "to": "changed" }` or `"removed"`, never the image.

`name`, `sex`, `dob` and `phone` can't be cleared: sending `null` for one returns 400 with the same `data` messages as §5.2. Changing the name or phone can return the same 409 duplicate message as §5.2.

### 5.5 `PUT /patients/{id}/status` · patients ≥ 3 · Built

```json
{ "status": "Suspended", "reason": "Duplicate record of HSH-000011" }
```

`status` is `Active` or `Suspended`, and `reason` is required when suspending. A suspended patient can't be booked. Booking one returns 409 "This patient is suspended."

| Status | Message |
|---|---|
| 400 | `data.reason` "Give a reason." |
| 409 | "Finish this patient’s registration payment first." (a "Pending payment" patient can't be activated by hand) |

Reactivating a Suspended patient who never paid the registration fee puts them back to "Pending payment". Asking for the status a patient already has changes nothing and returns **200**.

**200** `Patient`. Audit: "Patient suspended" or "Patient reactivated".

### 5.6 `GET /patients/{id}/history` · patients ≥ 1 · Built

The timeline on the profile, newest first. **200** `HistoryEvent[]` (not paged):

```json
[
  { "at": "2026-12-21T09:30:00Z", "kind": "consultation", "title": "Consultation with Dr. Kemi Ade: Uncomplicated malaria",
    "by": { "id": "HSH-ST004", "name": "Dr. Kemi Ade" }, "ref": { "type": "consultation", "id": "CN-00057" } },
  { "at": "2026-12-21T10:10:00Z", "kind": "lab-result", "title": "Results: Malaria parasite (MP), Full blood count (FBC)",
    "ref": { "type": "labTask", "id": "LB-00009" } }
]
```

`kind` is `registration` | `consultation` | `prescription` | `dispensing` | `lab-request` | `lab-result`. Events the caller can't see are left out: consultation events need `notes`, prescription and dispensing events need `prescriptions`, and lab events need `lab` (§5.3).

`ref` is a link, not an embedded record. Open it with the matching GET. The registration event links to its bill: `"ref": { "type": "bill", "id": "BL-00040" }`.

**Built so far:** `registration`, `consultation` (one per completed consultation), `prescription` (one per prescription, titled "Prescription: <drug names>") and `dispensing` (one per hand-over, "Dispensed: Amoxicillin 500 mg × 10"). Both pharmacy kinds link with `"ref": { "type": "pharmacyTask", "id": "RX-00012" }`. `lab-request` (one per request, "Lab request: Malaria Parasite, Full Blood Count", by the doctor) and `lab-result` (once the request is completed, "Results: <tests done>", by whoever completed it) link with `"ref": { "type": "labTask", "id": "LB-00009" }`.

### 5.7 `GET /patients/{id}/consultations` · consultation ≥ 3 · Built

Query: `page`, `size`. `Page<ConsultationRow>` (§6.1) for this patient, newest booking first, filtered by the same who-sees-what rule as §6.1. This feeds the "Visits" table and the doctor's side history panel.

### 5.8 `GET /patients/{id}/prescriptions` · `prescriptions` section · Built

Query: `page`, `size`. `Page<PharmacyTaskRow>` (§7.1) for this patient, newest first. Needs consultation ≥ 3 or pharmacy ≥ 1, the same as the `prescriptions` section.

### 5.9 `GET /patients/{id}/lab-tasks` · `lab` section · Built

Query: `page`, `size`. `Page<LabTaskRow>` (§8.1) for this patient, newest first, with `results` filled in: one entry per test with its current result. Needs consultation ≥ 3 or laboratory ≥ 1, the same as the `lab` section.

```json
"results": [ { "testId": "mp", "name": "Malaria Parasite", "status": "Done", "value": "Seen (++)", "flag": "Critical",
               "unit": "", "range": "Not seen", "at": "2026-12-21T10:05:00Z" } ]
```

`value`, `flag` and `at` are left out for a test without a result (Pending or Cancelled).

### 5.10 `GET /patients/{id}/bills` · `bills` section · Built

`Page<BillRow>` (§9.1), newest first.

### 5.11 `GET /patients/{id}/activity` · `activity` section · Built

`Page<AuditEntry>` (§15) for this patient, newest first. It includes actions on the patient's bills, such as payments and refunds.

---

## 6. Consultations

Consultation shape (`Consultation` in `domain.ts`), with refs expanded:

```json
{
  "id": "CN-00057",
  "hospitalId": "H-001",
  "patient": { "id": "HSH-000042", "name": "Amaka Obi", "sex": "Female", "dob": "1990-04-02", "age": 36, "phone": "0803…", "allergies": ["Penicillin"] },
  "patientId": "HSH-000042",
  "type": { "id": "general", "name": "General", "fee": 5000 },
  "typeId": "general",
  "doctor": { "id": "HSH-ST004", "name": "Dr. Kemi Ade", "title": "Medical Officer" },
  "doctorId": "HSH-ST004",
  "status": "Completed",
  "bookedAt": "2026-12-21T08:30:00Z",
  "bookedBy": { "id": "HSH-ST002", "name": "Ngozi Eze", "role": "Receptionist" },
  "queuedAt": "2026-12-21T08:41:00Z",
  "startedAt": "2026-12-21T09:05:00Z",
  "completedAt": "2026-12-21T09:30:00Z",
  "cancelledAt": null,
  "billId": "BL-00057",
  "bill": { "total": 5000, "paid": 5000, "refunded": 0, "net": 5000, "balance": 0, "credit": 0, "status": "Fully Paid" },
  "vitals": { "bp": "120/80", "temp": 37.9, "pulse": 88, "weight": 64 },
  "complaint": "Fever and headache for 3 days",
  "history": "…",
  "exam": "…",
  "diagnosis": "Uncomplicated malaria",
  "notes": "…",
  "followUp": "Return in 3 days if no better",
  "outcome": ["Pharmacy", "Laboratory"],
  "pharmacyTaskId": "RX-00012",
  "labTaskId": "LB-00009",
  "amendments": [
    { "at": "2026-12-21T11:00:00Z", "by": { "id": "HSH-ST004", "name": "Dr. Kemi Ade", "role": "Doctor" },
      "changes": [ { "field": "Diagnosis", "from": "Uncomplicated malaria", "to": "Severe malaria" } ] }
  ],
  "draft": { "rx": [], "tests": [], "labNote": "", "step": 3, "savedAt": "2026-12-21T09:20:00Z" },
  "can": { "start": false, "continue": false, "amend": true, "pay": false }
}
```

- `doctor` is `null` for "any doctor" bookings until someone starts the consultation. Starting assigns the doctor who started it.
- The status runs **Awaiting payment → Waiting → In progress → Completed**. The move to Waiting happens on its own, when the bill is fully paid (`queuedAt` is set then).
- **Cancelled** (new in 1.2, not in `domain.ts` yet): cancelling the consultation bill (§9.7) before the patient is seen cancels the consultation and sets `cancelledAt`. A cancelled consultation shows only under `view=all`, and the patient can be booked again. Add `"Cancelled"` to `ConsultationStatus` on the client.
- `type` holds the name and fee **at booking**. Later fee changes don't rewrite past visits.
- `draft` holds the in-progress prescription and tests from the wizard. It is shown only to the doctor working on the consultation, and only before completion.
- Clinical fields (`vitals` through `followUp`, `amendments`, `draft`) are left out unless the caller has consultation ≥ 3.
- `can` reflects the caller's options. `start` means consultation ≥ 3 and the status is Waiting. `continue` means it's your consultation and it's In progress. `amend` means it's Completed and either your own or you have the see-all permission. `pay` means it's Awaiting payment and you have finance ≥ 2.

**Who sees what** (`seesAllConsults` in `core.ts`). These callers see every consultation: the locked Global Admin role, anyone with consultation below 3 (front desk, cashiers), and anyone with settings 3. Everyone else, meaning doctors with consultation 3, sees their own consultations plus unassigned ones that aren't Completed. A consultation the caller can't see answers **404** "Consultation not found." on every endpoint, and lists and counts leave it out.

### 6.1 `GET /consultations` · consultation ≥ 1 · Built

Query:

- `view` = `queue` (Waiting and In progress) | `awaiting-payment` | `completed-today` | `all`
- `doctorId` (or the literal `none`, for unassigned)
- `q` (patient name or ID)
- `from`, `to` (dates, for `all`)
- `page`, `size`

The order follows the view: `queue` puts In progress first, then the longest wait. `awaiting-payment` puts the newest booking first. `completed-today` puts the latest finish first.

**200** `Page<ConsultationRow>`:

```ts
type ConsultationRow = Pick<Consultation, "id" | "status" | "bookedAt" | "queuedAt" | "startedAt" | "completedAt" | "outcome" | "billId" | "diagnosis">
  & { patient: PatientRef; doctor: StaffRef | null; type: { id: string; name: string }; balance: number; can: { start: boolean; continue: boolean; pay: boolean } };
```

`diagnosis` is present only for consultation ≥ 3.

### 6.2 `GET /consultations/counts` · consultation ≥ 1 · Built

Query: `doctorId` (optional). **200**:

```json
{ "queue": 4, "awaitingPayment": 2, "completedToday": 11, "resultsReady": [ { "labTaskId": "LB-00009", "patient": { "id": "HSH-000042", "name": "Amaka Obi" } } ] }
```

`resultsReady` lists lab tasks completed in the last 3 days for the calling doctor's own consultations, latest first, at most 20. It feeds the "Results ready" callout. It is always for the caller, whatever `doctorId` says, and `[]` for anyone below consultation 3. The counts follow the same who-sees-what rule as the list.

### 6.3 `POST /consultations` · consultation ≥ 2 or patients ≥ 2 · Built

The book-consultation dialog (RC-03).

```json
{ "patientId": "HSH-000042", "typeId": "general", "doctorId": "HSH-ST004" }
```

Leave out `doctorId`, or send `null`, for "Any doctor". The dialog's patient search uses `GET /patients?q=&status=Active&size=8`, and its doctor list uses §6.8.

**201** `{ "consultation": Consultation, "bill": Bill }`. The consultation comes back as "Awaiting payment", and `bill` is the consultation bill at the type's current fee. The client opens the payment dialog on `bill.id`.

| Status | Message |
|---|---|
| 409 | "Finish this patient’s registration payment first." |
| 409 | "This patient is suspended." |
| 409 | "This patient already has an open consultation (CN-00051)." |
| 400 | `data.typeId` "Choose an active consultation type." · `data.doctorId` "Choose an active doctor." |

The bill has one line, `"<type name> consultation"`, qty 1 at the type's fee. Audit: "Consultation booked". A Global Admin can book with their own account. Paying the bill uses §9.3 as usual.

### 6.4 `GET /consultations/{id}` · consultation ≥ 1 · Built

**200** `Consultation`. Opening it does not change anything.

### 6.5 `POST /consultations/{id}/start` · consultation ≥ 3 · Built

No body. **200** `Consultation` with status "In progress", `startedAt` set and the doctor assigned to the caller.

| Status | Message |
|---|---|
| 409 | "This consultation isn’t paid yet, so it can’t start." |
| 409 | "Dr. Kemi Ade has already started this consultation." |
| 403 | "This consultation is booked with another doctor." |
| 409 | "This consultation was cancelled." · "This consultation is already completed." |

Starting your own consultation again returns it unchanged. Audit: "Consultation started".

### 6.6 `PATCH /consultations/{id}` · consultation ≥ 3 (assigned doctor) · Built

The wizard's **Save draft**, and **amendments** after completion. The wizard steps are Vitals → Complaint and history → Examination → Diagnosis → Prescription → Lab.

```json
{
  "vitals": { "bp": "120/80", "temp": 37.9, "pulse": 88, "weight": 64 },
  "complaint": "…", "history": "…", "exam": "…", "diagnosis": "…", "notes": "…", "followUp": "…",
  "draft": { "rx": [ { "drugId": "DR-00012", "qty": 21, "dose": "500 mg", "freq": "Three times daily", "duration": "7 days" } ],
             "tests": ["mp"], "labNote": "Rule out malaria", "step": 4 }
}
```

- **In progress:** this saves the fields and the draft. Only the assigned doctor can do it. **200** `Consultation`.
- **Completed:** this records an **amendment**. Only the clinical fields (`complaint` through `followUp`, plus `vitals`) may change. `draft` is refused with 400. The server adds an entry to `amendments` with one `FieldChange` per field. Orders can't be amended.
- Any other status returns 409 "Start the consultation first."
- A field left out is unchanged. Send `""` to empty a text field and `{}` to empty vitals. Text is trimmed.
- An amendment lists only fields whose value really changed. If nothing changed, no amendment is added. Amending is open to the doctor who saw the patient and to callers who see every consultation (403 "Only the doctor who saw this patient can amend these notes." otherwise). `draft` on a completed consultation gives 400 `data.draft` "Orders can’t be changed after the consultation is completed."
- `draft.savedAt` is set by the server.

Audit: "Consultation saved" or "Consultation amended".

### 6.7 `POST /consultations/{id}/complete` · consultation ≥ 3 (assigned doctor) · Built

```json
{
  "notes": { "vitals": {}, "complaint": "…", "history": "…", "exam": "…", "diagnosis": "Uncomplicated malaria", "notes": "…", "followUp": "…" },
  "prescription": [ { "drugId": "DR-00012", "qty": 21, "dose": "500 mg", "freq": "Three times daily", "duration": "7 days" } ],
  "tests": ["mp", "fbc"],
  "labNote": "Rule out malaria"
}
```

**200** `{ "consultation": Consultation, "pharmacyTask"?: PharmacyTask, "labTask"?: LabTask }`

What the server does, all in one transaction:

1. Saves the notes and sets the status to Completed. `outcome` becomes `["Pharmacy"]`, `["Laboratory"]`, both, or `[]`.
2. If there is a prescription, creates an RX task and its Pharmacy bill (qty × the drug's current price).
3. If there are tests, creates an LB task and its Laboratory bill (each test's current price).
4. Notifies the pharmacy and lab teams, and emails the patient each bill.

| Status | Message |
|---|---|
| 400 | "Add a diagnosis or assessment before finishing." |
| 400 | "Choose a drug for every prescription line." · "Enter a quantity of at least 1." |
| 409 | "Amoxicillin clashes with the patient’s allergy to Penicillin." (the client also warns about this earlier) |
| 409 | "This consultation is already completed." |

Field errors come back as 400 "Check the highlighted fields." with `data.diagnosis`, or `data["prescription[0].drugId"]` and `data["prescription[0].qty"]` for each bad line.

**Built:** steps 1 to 4. The pharmacy and lab teams get "New prescription for Amaka Obi" and "New lab request for Amaka Obi" (§14).

- Each bill the visit creates is emailed to the patient: "Your pharmacy bill at Harmony Specialist Hospital" and "Your laboratory bill at …". The email lists the bill's lines and total, and says the patient can pay at the cashier's desk or ask for a payment link. A patient without an email address gets nothing. The email is sent after the visit is saved, so a mail problem never stops the doctor finishing.

- Steps 1 and 2, with the allergy check. Completing saves the notes, clears the draft, updates the patient's `lastVisitAt` and records "Consultation completed". With a prescription, it also creates the RX task and its Pharmacy bill: one line per drug, `"Amoxicillin 500 mg × 21"` at the drug's current price. `outcome` becomes `["Pharmacy"]` and `consultation.pharmacyTaskId` is set. The response carries `pharmacyTask` (§7), or `null` when nothing was prescribed.
- A `drugId` that isn't on this hospital's drug list gives 400 `data["prescription[i].drugId"]` "Choose a drug for every prescription line."
- The allergy check compares each drug's name with the patient's allergies. A drug clashes when its name contains the allergy, or when the allergy is a known class and the drug belongs to it: penicillin → amoxicillin, sulfa → co-trimoxazole, plus aspirin and codeine. This is the same rule as `clash` in the consultation screen. On a clash, nothing is saved.
- Step 3. With `tests`, it creates the LB task and its Laboratory bill: one line per test, named after the test (`"Malaria Parasite"`), at its current price. A repeated test ID is ordered once. `labNote` becomes the task's `clinicalNote`. `outcome` gets `"Laboratory"` (after `"Pharmacy"` when both are ordered), `consultation.labTaskId` is set, and the response carries `labTask` (§8).
- A test ID that isn't on the hospital's price list, or is archived, gives 400 `data["tests[i]"]` "Choose a test from the price list." Nothing is saved.
- `pharmacyTask` and `labTask` are always in the response: `null` when nothing of that kind was ordered.

### 6.8 `GET /consultations/doctors` · consultation ≥ 1 or patients ≥ 2 · Built

**200** `StaffRef[]`: active staff with consultation 3 in the Consultation department, sorted by name. Used for the booking dialog and the queue's doctor filter.

---

## 7. Pharmacy

**Built.** Every endpoint in this section is live, except where an item says "not built yet".

Pharmacy task shape (`PharmacyTask`), with refs:

```json
{
  "id": "RX-00012",
  "hospitalId": "H-001",
  "patient": { },
  "patientId": "HSH-000042",
  "consultationId": "CN-00057",
  "doctor": { "id": "HSH-ST004", "name": "Dr. Kemi Ade", "title": "Medical Officer" },
  "doctorId": "HSH-ST004",
  "status": "Partially Fulfilled",
  "createdAt": "2026-12-21T09:30:00Z",
  "items": [
    { "drugId": "DR-00012", "name": "Amoxicillin 500 mg", "dose": "500 mg", "freq": "Three times daily", "duration": "7 days",
      "qty": 21, "billQty": 21, "dispensed": 10, "stock": 330, "unit": "capsule",
      "sub": null }
  ],
  "dispensings": [ { "at": "2026-12-21T10:02:00Z", "by": { "id": "HSH-ST006", "name": "Bisi Ola", "role": "Pharmacist" },
                     "lines": [ { "name": "Amoxicillin 500 mg", "qty": 10 } ] } ],
  "billId": "BL-00058",
  "bill": { "total": 4200, "paid": 4200, "refunded": 0, "net": 4200, "balance": 0, "credit": 0, "status": "Fully Paid" },
  "cancelled": null,
  "can": { "adjust": true, "substitute": false, "decide": false, "dispense": true, "cancel": false }
}
```

- `status` follows `pharmStatus` in `core.ts`, and the first rule that matches wins:
  1. Cancelled.
  2. "Awaiting doctor": a substitution is pending.
  3. Completed: every item has `dispensed ≥ billQty`.
  4. "Partially Fulfilled": something has been dispensed.
  5. Processing: the bill is fully paid.
  6. Pending.
- `completedAt` appears once the task is Completed.
- `items[i].qty` is what the doctor prescribed, and it never changes. `billQty` is what the patient pays for. `stock` and `unit` are the drug's current stock, for the dispense dialog.
- `sub` is `null`, or a `Substitution`: `{ drugId, name, reason, status: "Pending" | "Approved" | "Rejected", by, at, decidedBy?, decidedAt? }`. An answered substitution stays on the item for the record.
- `cancelled` is `null`, or `{ by, at, reason }`.
- `can` lists what the caller may do now:
  - `adjust`: pharmacy ≥ 2 and the task is still open.
  - `substitute`: as `adjust`, and nothing is paid on the bill yet.
  - `decide`: you are the prescribing doctor and a substitution is waiting.
  - `dispense`: as `adjust`, the bill is fully paid, and no substitution is waiting.
  - `cancel`: as `adjust`, and nothing has been dispensed.
- **Who sees what.** Anyone with pharmacy ≥ 1 sees every task. A doctor (consultation ≥ 3) sees the tasks they prescribed. Anything else answers 404 "Prescription not found."
- A task that is Cancelled or Completed can't change. Writes answer 409 "This prescription was cancelled." or "This prescription is already completed."

`{i}` in the paths below is the item's zero-based index. An index that doesn't exist answers 404.

### 7.1 `GET /pharmacy/tasks` · pharmacy ≥ 1 · Built

Query: `view`, `q` (patient name, patient ID or drug name), `page`, `size`.

| `view` | Statuses | Order |
|---|---|---|
| `open` (default) | everything not Completed or Cancelled: the prototype's first tab | oldest first |
| `pending` | Pending (awaiting payment) | oldest first |
| `ready` | Processing, Partially Fulfilled | oldest first |
| `awaiting-doctor` | Awaiting doctor | oldest first |
| `completed-today` | Completed since midnight, hospital time | latest finish first |
| `history` | Completed, Cancelled: the prototype's History tab | newest first |

**200** `Page<PharmacyTaskRow>`:

```ts
type PharmacyTaskRow = Pick<PharmacyTask, "id" | "status" | "createdAt" | "completedAt" | "consultationId" | "billId">
  & { patient: PatientRef; doctor: StaffRef; drugs: string[]; billTotal: number; billStatus: BillStatus };
```

### 7.2 `GET /pharmacy/tasks/counts` · pharmacy ≥ 1 · Built

**200** `{ "open": 3, "pending": 1, "ready": 2, "awaitingDoctor": 0, "completedToday": 5 }`. The sidebar badge shows `ready`.

### 7.3 `GET /pharmacy/tasks/{id}` · pharmacy ≥ 1, or consultation ≥ 3 for the doctor's own · Built

**200** `PharmacyTask`.

### 7.4 `PUT /pharmacy/tasks/{id}/items/{i}/bill-quantity` · pharmacy ≥ 2 · Built

```json
{ "billQty": 14, "reason": "Patient already has 7 at home" }
```

This changes how many are billed (story PH-01). The bill line's quantity and amount change with it, an adjustment with the reason is added to the bill, and "Bill adjusted" is audited. If the change leaves the bill exactly paid, the bill becomes Fully Paid and the task moves to Processing. Sending the current `billQty` changes nothing.

| Status | Message |
|---|---|
| 400 | `data.reason` "Give a reason for the change." · `data.billQty` "Enter how many to bill." |
| 409 | "You can’t bill fewer than already dispensed." · "You can’t bill more than was prescribed." |
| 409 | "This would put the bill below what’s been paid. Request a refund instead." |

**200** `PharmacyTask`.

### 7.5 `POST /pharmacy/tasks/{id}/items/{i}/substitution` · pharmacy ≥ 2 · Built

```json
{ "drugId": "DR-00019", "reason": "Amoxicillin out of stock" }
```

**200** `PharmacyTask` with the item's `sub.status` set to "Pending". Until the doctor answers, the task shows "Awaiting doctor" and can't be dispensed. Audit: "Substitution proposed".

| Status | Message |
|---|---|
| 400 | `data.drugId` "Choose a different drug." (missing, the same drug, or not on the drug list) · `data.reason` "Give a reason." |
| 409 | "This item already has a substitution waiting for the doctor." |
| 409 | "This bill already has payments, so the drug can’t be swapped here. Cancel and re-prescribe." |

The prescribing doctor is notified and emailed: "Pharmacy asks to substitute Amoxicillin 500 mg with Azithromycin 500 mg for Amaka Obi" (§14). `can.decide` on the task tells the doctor's screen to show the answer buttons.

### 7.6 `POST /pharmacy/tasks/{id}/items/{i}/substitution/decision` · consultation ≥ 3 (the prescribing doctor) · Built

`{ "approve": true }`. If approved, the item switches to the new drug (`drugId` and `name`). The bill line is replaced with `"<new drug> × <billQty>"` at the new drug's price, and a bill adjustment "Substitution for Amoxicillin 500 mg, approved by prescriber" is recorded. If rejected, the item keeps its drug. Either way `sub` stays on the item with its decision. Audit: "Substitution approved" or "Substitution rejected". **200** `PharmacyTask`.

| Status | Message |
|---|---|
| 409 | "There’s no substitution waiting on this item." |
| 409 | "This bill already has payments, so the drug can’t be swapped here. Cancel and re-prescribe." (the bill was paid after the request) |
| 403 | "Only the prescribing doctor can answer this request." |

The pharmacist who asked is notified: "Approved: substitute for Amaka Obi" or "Rejected: substitute for Amaka Obi".

### 7.7 `POST /pharmacy/tasks/{id}/dispense` · pharmacy ≥ 2 · Built

```json
{ "quantities": { "0": 10, "1": 6 } }
```

The keys are item indexes, and items left out or sent as `0` are skipped. A partial dispense is allowed (story PH-01). Stock goes down in the same transaction, and the drug rows are locked so two pharmacists can't hand out the same stock. The hand-over is added to `dispensings`. When everything billed has been dispensed, the task is Completed.

| Status | Message |
|---|---|
| 409 | "Drugs can only be dispensed after the bill is fully paid." |
| 409 | "Wait for the doctor to answer the substitution request." |
| 409 | "Only 11 of Amoxicillin 500 mg left to dispense." |
| 409 | "Only 4 capsule of Amoxicillin 500 mg in stock." |
| 400 | `data.quantities` "Enter a quantity to dispense." (nothing above 0) · `data["quantities.7"]` "There’s no item 7 on this prescription." |

**200** `PharmacyTask`. Audit: "Drugs dispensed".

When a hand-over takes a drug from above its reorder level to at or below it, everyone with pharmacy ≥ 3 is notified: "Paracetamol 500 mg is low: 8 tablet left", linking to the inventory. It is sent once per drop, not on every later hand-over.

### 7.8 `POST /pharmacy/tasks/{id}/cancel` · pharmacy ≥ 2 · Built

`{ "reason": "Patient declined" }`. **200** `PharmacyTask` (Cancelled). Audit: "Prescription cancelled".

- **Nothing paid:** the Pharmacy bill is cancelled too. `message` is "Prescription cancelled."
- **Something paid:** a refund request for everything paid is raised on the bill ("Prescription cancelled: <reason>"), and a finance manager approves it as usual (§9.6). `message` is "Cancelled. A refund of ₦4,200 is waiting for finance approval."

| Status | Message |
|---|---|
| 400 | `data.reason` "Give a reason." |
| 409 | "Some drugs were already dispensed." |
| 409 | "This bill already has a refund waiting for approval." |

### 7.9 `GET /pharmacy/drugs` · pharmacy ≥ 1, or consultation ≥ 3 for the prescription picker · Built

Query:
- `q`: name contains this.
- `category`: exact match.
- `stock`: `In stock` | `Low stock` | `Out of stock` | `Expiring soon` | `Expired`.
- `inStock=true`: only drugs that can be given now (qty above 0 and not expired). The doctor's picker sends `size=100&inStock=true`.
- `page`, `size`.

**200** `Page<Drug & { stockStatus: StockStatus }>`, sorted by name.

```json
{ "id": "DR-00012", "hospitalId": "H-001", "name": "Amoxicillin 500 mg", "category": "Antibiotics", "unit": "capsule",
  "price": 200, "qty": 340, "reorder": 50, "expiry": "2027-11-30", "stockStatus": "In stock" }
```

`stockStatus` follows `stockStatus` in `core.ts`, and the first rule that matches wins:
1. Expired: the expiry date has passed.
2. Out of stock: qty is 0.
3. Low stock: qty ≤ reorder.
4. Expiring soon: it expires within 90 days.
5. In stock.

Drug IDs look like `DR-00012`.

`GET /pharmacy/drugs/{id}` (same access) returns one drug in the same shape.

### 7.10 `GET /pharmacy/drugs/summary` · pharmacy ≥ 1 · Built

**200** `{ "total": 84, "lowStock": 3, "outOfStock": 1, "expiringSoon": 2, "expired": 0, "stockValue": 1845000, "categories": ["Analgesics", "Antibiotics"] }`. This feeds the inventory header chips and the category filter. `categories` is sorted.

`stockValue` is what the stock on hand is worth at today's prices, in naira: quantity × price over every drug that hasn't expired. It feeds the header's stock value chip.

### 7.11 `POST /pharmacy/drugs` · `PUT /pharmacy/drugs/{id}` · pharmacy ≥ 3 · Built

```json
{ "name": "Amoxicillin 500 mg", "category": "Antibiotics", "unit": "capsule", "price": 200, "qty": 500, "reorder": 50, "expiry": "2027-11-30" }
```

`qty` is used only on create, and it defaults to 0. On `PUT` it is ignored. To change stock later, use restock (§7.12), which keeps an audit trail. Names are unique within the hospital, ignoring case.

400 field messages:
- `data.name` "Enter the drug name."
- `data.category` "Choose a category."
- `data.unit` "Enter the unit, such as tablet or bottle."
- `data.price` "Enter a price of at least 1."
- `data.qty` "Stock can’t be negative."
- `data.reorder` "Reorder level can’t be negative."
- `data.expiry` "Enter the expiry date."

409 "A drug called Amoxicillin 500 mg already exists."

**201/200** `Drug & { stockStatus }`. Audit: "Drug added" (with the starting stock) or "Drug updated" (one change per field that changed). A new price applies to prescriptions written from then on. Existing bills keep their prices.

### 7.12 `POST /pharmacy/drugs/{id}/restock` · pharmacy ≥ 3 · Built

The receive-stock dialog (story PH-03).

```json
{ "qty": 200, "expiry": "2028-01-31", "batch": "AMX-2412-B" }
```

`qty` (1 to 1,000,000) and `expiry` are required, and `batch` is optional. The quantity is added, and the drug's `expiry` becomes the new batch's date. **200** `Drug & { stockStatus }`. Audit: "Stock received", with Quantity before and after, the batch and the expiry.

400: `data.qty` "Enter a quantity of at least 1." · `data.expiry` "Enter the expiry date."

---

## 8. Laboratory

**Built.** Every endpoint in this section is live, except where an item says "not built yet".

Lab task shape (`LabTask`), with refs:

```json
{
  "id": "LB-00009",
  "hospitalId": "H-001",
  "patient": { },
  "patientId": "HSH-000042",
  "consultationId": "CN-00057",
  "doctor": { "id": "HSH-ST004", "name": "Dr. Kemi Ade", "title": "Medical Officer" },
  "doctorId": "HSH-ST004",
  "status": "Processing",
  "readyToStart": false,
  "createdAt": "2026-12-21T09:30:00Z",
  "paidAt": "2026-12-21T09:40:00Z",
  "startedAt": "2026-12-21T09:45:00Z",
  "startedBy": { "id": "HSH-ST007", "name": "Tolu Bello", "role": "Lab Scientist" },
  "clinicalNote": "Rule out malaria",
  "tests": [
    { "testId": "mp", "name": "Malaria Parasite", "price": 2000, "unit": "", "range": "Not seen", "status": "Done",
      "result": { "value": "Seen (++)", "flag": "Critical", "comment": "Repeat in 48h",
                  "file": { "id": "LF-000003", "name": "mp-slide.jpg", "size": 48213, "contentType": "image/jpeg",
                            "url": "/api/v1/lab/files/LF-000003?expires=1797890000&signature=…" },
                  "by": { }, "at": "2026-12-21T10:05:00Z" },
      "previous": [ { "value": "Seen (+)", "flag": "Abnormal", "comment": "", "file": null, "by": { }, "at": "…",
                      "replacedAt": "2026-12-21T10:05:00Z", "replacedBy": { }, "reason": "Wrong sample keyed in" } ] },
    { "testId": "fbc", "name": "Full Blood Count", "price": 4500, "unit": "", "range": "See panel", "status": "Cancelled",
      "result": null, "previous": [],
      "cancelled": { "by": { }, "at": "…", "reason": "Analyser down", "resolution": "credit" } }
  ],
  "billId": "BL-00059",
  "bill": { "total": 2000, "paid": 6500, "refunded": 0, "net": 6500, "balance": 0, "credit": 4500, "status": "Fully Paid" },
  "can": { "start": false, "enterResults": true, "cancelTests": false, "complete": true }
}
```

- `status` follows `labStatus` in `core.ts`, and the first rule that matches wins:
  1. Cancelled: the bill was cancelled, or every test was cancelled.
  2. Completed: the lab completed it (§8.7).
  3. Processing: started.
  4. Pending.
- `readyToStart` is Pending with `paidAt` set: the list's **"Ready to start"** label.
- `paidAt` is always present (`null` until paid). It is set the first time the bill becomes fully paid, and stays set.
- `completedAt`, `completedBy` and `cancelledAt` appear once they happen.
- A test's `status` is Pending, Done or Cancelled. `price`, `unit` and `range` are copied from the price list when the test was ordered, so later price changes don't change the request.
- `result` is `null` until a result is recorded. `previous` holds earlier results that were corrected, oldest first.
- `result.file` is `null` or `{ id, name, size, contentType, url }`. `url` is a signed link that works **without a token** for 15 minutes, so it can go straight into an `<img src>` or open in a new tab. Prefix it with the API host. Fetch the task again for a fresh link.
- `can` lists what the caller may do now:
  - `start`: laboratory ≥ 2, Pending, and the bill is fully paid.
  - `enterResults`: laboratory ≥ 2, started and not cancelled. This stays true after completion, for corrections.
  - `cancelTests`: laboratory ≥ 2, Pending or Processing, and a test is still Pending.
  - `complete`: laboratory ≥ 2, Processing, and no test is Pending.
- **Who sees what.** Anyone with laboratory ≥ 1 sees every request. A doctor (consultation ≥ 3) sees the requests they made. Anything else answers 404 "Lab request not found."
- Writes on a cancelled request answer 409 "This lab request was cancelled." Starting, cancelling tests and completing a completed one answer 409 "This lab request is already completed."

`{i}` in the paths below is the test's zero-based index in `tests`. An index that doesn't exist answers 404.

Lab IDs look like `LB-00009`. File IDs look like `LF-000003`.

### 8.1 `GET /lab/tasks` · laboratory ≥ 1 · Built

Query: `view`, `q` (patient name, patient ID or test name), `page`, `size`.

| `view` | Statuses | Order |
|---|---|---|
| `pending` (default) | Pending | paid ones first, then oldest |
| `processing` | Processing | oldest first |
| `completed-today` | Completed since midnight, hospital time | latest finish first |
| `history` | Completed, Cancelled | newest first |

Any other `view` answers 400.

**200** `Page<LabTaskRow>`:

```ts
type LabTaskRow = Pick<LabTask, "id" | "status" | "createdAt" | "paidAt" | "completedAt" | "consultationId" | "billId" | "readyToStart">
  & { patient: PatientRef; doctor: StaffRef; tests: string[]; billTotal: number; billStatus: BillStatus;
      results?: LabResultRow[] };  // results: only in §5.9
```

### 8.2 `GET /lab/tasks/counts` · laboratory ≥ 1 · Built

**200** `{ "pending": 3, "readyToStart": 2, "processing": 1, "completedToday": 4, "history": 120 }`. `readyToStart` is the paid part of `pending`. The sidebar badge shows `readyToStart + processing`.

### 8.3 `GET /lab/tasks/{id}` · laboratory ≥ 1, or consultation ≥ 3 for the doctor's own · Built

**200** `LabTask`.

### 8.4 `POST /lab/tasks/{id}/start` · laboratory ≥ 2 · Built

No body. **200** `LabTask` (Processing), message "Processing started." Audit: "Lab processing started".

409 "This request is already being processed." · "Investigations can’t start until the bill is fully paid."

### 8.5 `PUT /lab/tasks/{id}/tests/{i}/result` · laboratory ≥ 2 · Built

```json
{
  "value": "Seen (++)",
  "flag": "Critical",
  "comment": "Repeat in 48h",
  "file": { "name": "mp-slide.jpg", "dataUrl": "data:image/jpeg;base64,…" },
  "reason": "Wrong sample keyed in"
}
```

- `value` is required, up to 500 characters. `comment` is optional, up to 2,000.
- `flag` is required: `Normal` | `High` | `Low` | `Abnormal` | `Critical`.
- `file` is one of:
  - a new upload: `{ name, dataUrl }`, an image or a PDF of at most 5 MB;
  - the file already on this result, kept: `{ "id": "LF-000003" }`;
  - `null` or left out: no file.
- `reason` is **required when replacing** a result that is already recorded. The old result moves to `previous[]` with `replacedAt`, `replacedBy` and `reason`. Corrections are allowed after the request is completed.

| Status | Message |
|---|---|
| 409 | "Start processing first." · "This test was cancelled." |
| 400 | `data.value` "Enter a result." · `data.flag` "Choose Normal, High, Low, Abnormal or Critical." |
| 400 | `data.reason` "Give a reason for changing a recorded result." |
| 400 | `data.file` "Use an image or a PDF." · "Use a file under 5 MB." · "That file couldn’t be read. Choose it again." · "Choose the file again." (an `id` that isn't this result's file) |

**200** `LabTask`, message "Result saved." Audit: "Lab result recorded", or "Lab result corrected" with the old and new values and the reason.

A "Critical" flag notifies and emails the requesting doctor straight away: "Critical result for Amaka Obi: Malaria Parasite Seen (+++)". A correction that keeps the flag Critical doesn't send it again.

### 8.6 `POST /lab/tasks/{id}/tests/{i}/cancel` · laboratory ≥ 2 · Built

This is "can’t do test" (story LB-02).

```json
{ "reason": "Reagent out of stock", "resolution": "refund" }
```

`resolution` is `refund` (the default) or `credit`. The test's bill line is struck out (amount 0) and an adjustment "Malaria Parasite cancelled: Reagent out of stock" is added to the bill. If the patient has now paid more than the bill costs, the extra is handled by `resolution`:

- `refund` raises a refund request for it, which finance then approves (§9.6). `message`: "Test cancelled. A refund of ₦2,000 is waiting for finance approval."
- `credit` adds it to the patient's `credit` straight away (audit "Credit added"). The bill keeps the payment and shows it as `totals.credit`. `message`: "Test cancelled. ₦2,000 was added to the patient’s credit."
- Nothing extra paid: `message` "Test cancelled." If what was paid now covers the remaining tests, the bill becomes Fully Paid and the request is ready to start.

When the last remaining test is cancelled, the request becomes Cancelled, and an unpaid bill is cancelled too.

| Status | Message |
|---|---|
| 400 | `data.reason` "Give a reason." · `data.resolution` "Choose refund or credit." |
| 409 | "This test already has a result." · "This test was cancelled." |
| 409 | "This bill already has a refund waiting for approval." (only when a refund is needed) |

**200** `LabTask`. Audit: "Lab test cancelled".

### 8.7 `POST /lab/tasks/{id}/complete` · laboratory ≥ 2 · Built

No body. **200** `LabTask` (Completed), message "Results sent to the doctor." Audit: "Lab request completed". The request shows in the doctor's `resultsReady` (§6.2) for 3 days.

409 "Record a result for every test, or cancel the ones you can’t do."

The requesting doctor is notified and emailed: "Results ready for Amaka Obi (LB-00009)".

### 8.8 `GET /lab/files/{id}?expires=…&signature=…` · no token · Built

The `url` of a result file. **200** the file's bytes, with its `Content-Type`, `Content-Disposition: inline` and `Cache-Control: no-store`. **403** "This link has expired. Open the result again to get a new one." for an expired or altered link.

---

## 9. Bills, payments and refunds

Bill shape (`Bill` + totals + transactions):

```json
{
  "id": "BL-00057",
  "hospitalId": "H-001",
  "patient": { "id": "HSH-000042", "name": "Amaka Obi", "photo": "…" },
  "patientId": "HSH-000042",
  "service": "Consultation",
  "ref": { "type": "consultation", "id": "CN-00057" },
  "lines": [ { "desc": "General consultation", "qty": 1, "unit": 5000, "amount": 5000 } ],
  "createdAt": "2026-12-21T08:30:00Z",
  "createdBy": { },
  "adjustments": [ { "at": "…", "by": { }, "line": "Amoxicillin 500 mg", "from": 4200, "to": 2800, "reason": "…" } ],
  "cancelled": null,
  "refund": null,
  "totals": { "total": 5000, "paid": 5000, "refunded": 0, "net": 5000, "balance": 0, "credit": 0, "status": "Fully Paid" },
  "partialAllowed": false,
  "transactions": [ ],
  "can": { "pay": false, "payOffline": true, "requestRefund": true, "decideRefund": false, "cancel": false }
}
```

- `refund` is `null`, or `{ amount, reason, status: "Requested" | "Approved" | "Rejected", requestedBy, at, decidedBy?, decidedAt?, note? }`.
- `cancelled` is `null`, or `{ by, at, reason }`.
- `totals.status` is derived: Cancelled, then Refunded (net 0 after refunds), then "Fully Paid", then "Partially Paid", then Failed (only failed attempts), otherwise Unpaid.
- `partialAllowed` is `true` only for Pharmacy and Laboratory bills. Registration and Consultation bills must be paid in full.
- Lines from cancelled lab tests or reduced quantities appear with `amount: 0` (the UI strikes them through).

Transaction shape (`Transaction`):

```json
{
  "id": "TX-00102",
  "billId": "BL-00057",
  "hospitalId": "H-001",
  "patientId": "HSH-000042",
  "patientName": "Amaka Obi",
  "service": "Consultation",
  "type": "Payment",
  "amount": 5000,
  "method": "Bank transfer",
  "reference": "FBN-77281",
  "status": "Successful",
  "at": "2026-12-21T08:40:00Z",
  "recordedBy": { "id": "HSH-ST002", "name": "Ngozi Eze", "role": "Receptionist" }
}
```

`amount` is always positive; `type` says whether it is a payment or a refund. `platformFee` appears only on Super Admin endpoints (§16.6).

### 9.1 `GET /bills` · finance ≥ 1 · Built

Query: `q` (bill ID, patient name or patient ID), `service`, `status` (any `BillStatus`, or `Refund requested`), `from`, `to` (by `createdAt`), paging. Newest first.

`from` and `to` are calendar days (`2026-12-01`) in the hospital's timezone, and both are included. URL-encode values with spaces: `status=Fully%20Paid`. An unknown status returns 400 "Choose a bill status from the list."; `to` before `from` returns 400 "The end date is before the start date."

**200** `Page<BillRow>`:

```ts
type BillRow = Pick<Bill, "id" | "service" | "createdAt" | "patientId"> & { patient: { id: string; name: string; photo?: string }; totals: BillTotals; refundStatus?: "Requested" | "Approved" | "Rejected" };
```

### 9.2 `GET /bills/export` · finance ≥ 1 · Built

This takes the same filters as §9.1, without paging, and returns `text/csv` (UTF-8 with a byte-order mark, so Excel shows ₦ and names correctly) with `Content-Disposition: attachment; filename="bills-2026-12-01-to-2026-12-21.csv"`. Without dates the file is `bills.csv`. The columns are, in order: Bill reference, Patient, Patient ID, Service, Amount billed, Amount paid (net of refunds), Balance, Status, Date created (`2026-12-21 09:30`, hospital time).

An export holds up to 10,000 rows. More than that returns 400 "Narrow the dates: an export can hold up to 10,000 rows." Download it with a normal `fetch` carrying the `Authorization` header, then save the blob.

### 9.3 `GET /bills/{id}` · finance ≥ 1, patients ≥ 2, pharmacy ≥ 1 or laboratory ≥ 1 · Built

**200** `Bill` (above), with `transactions` newest first.

### 9.4 `POST /bills/{id}/payments` · finance ≥ 2 · Built

This records an **offline** payment: Cash, Bank transfer or POS (story RC-02).

```json
{ "amount": 5000, "method": "Bank transfer", "reference": "FBN-77281" }
```

`reference` is required for Bank transfer and POS.

| Status | Message |
|---|---|
| 400 | `data.amount` "Enter the amount received." · `data.reference` "Add the reference so Finance can match this payment." · `data.method` "Choose how the patient paid." |
| 409 | "This bill was cancelled." · "This bill is already paid." |
| 409 | "That’s more than the ₦3,000 still owed." |
| 409 | "Consultation bills must be paid in full." |
| 400 | "Online payments are only recorded after the provider confirms them." (`method: "Online"` is refused here) |

**200** `{ "bill": Bill, "transaction": Transaction, "receipt": Receipt }`.

When the bill becomes fully paid, the server moves things on by itself, in the same transaction: a Pending-payment patient becomes Active, an Awaiting-payment consultation becomes Waiting, a pharmacy task becomes ready, and a lab task gets `paidAt`. If the patient has an email address, they also get an emailed receipt for every payment.

**Built so far:** the patient step. The consultation, pharmacy and lab steps arrive with those modules.

The `message` on success is "Payment recorded." Two cashiers paying the same bill at once can't both take the last balance: the second gets the 409 for whatever is left.

```ts
type Receipt = {
  hospital: { name: string; address: string; phone: string; logo?: string };
  transactionId: string; billId: string; at: string;
  patient: { id: string; name: string };
  service: BillService; lines: BillLine[]; amount: number; method: PaymentMethod; reference: string;
  balanceAfter: number; recordedBy: { name: string };
};
```

### 9.5 Online payments (Paystack) · any staff who can open the bill · Built

The flow is **initialize → Paystack popup → verify**. The server is the only party that decides whether a payment happened.

**a) `POST /payments/online/initialize`**

```json
{ "billId": "BL-00057", "amount": 5000, "email": "amaka@example.com" }
```

**200**

```json
{ "reference": "TMP-BL-00057-8f3a2c", "accessCode": "0peioxfhpn", "publicKey": "pk_test_…", "amount": 5000, "email": "amaka@example.com",
  "label": "Consultation bill BL-00057", "merchant": "Harmony Specialist Hospital" }
```

The same amount rules apply as in §9.4, with the same 409 messages. `email` is optional and falls back to the patient's email on file, or to a T-Medical payments address when there is none. Open the Paystack inline popup with `accessCode`, `publicKey` and `reference`. The amount goes to Paystack in kobo, and the server does that conversion.

| Status | Message |
|---|---|
| 404 | "Bill not found." |
| 503 | "Online payments aren’t set up yet." (no Paystack keys on this server; hide the Online option) |
| 502 | "We couldn’t reach Paystack. Try again in a moment." |

**b) `POST /payments/online/verify`**

```json
{ "reference": "TMP-BL-00057-8f3a2c" }
```

The server asks Paystack to verify the reference and checks that the amount, currency and status match what initialize created. Only then does it record the payment.

**200** `{ "bill": Bill, "transaction": Transaction, "receipt": Receipt }`, message "Payment received.". Calling it again for the same reference returns the same result and asks Paystack nothing, so it is safe to retry. The transaction's `recordedBy.name` is "Online (verified)".

If the bill was paid some other way while the popup was open, the online payment is still recorded (the money was taken), and the bill shows it as `totals.credit` for Finance to refund.

| Status | Message |
|---|---|
| 402 | "The payment didn’t go through. No money was taken." (Paystack reports it failed or abandoned. A Failed transaction is recorded.) |
| 202 | "We’re still waiting for Paystack to confirm this payment." (still pending. Poll verify every 3 s, up to 30 s.) |
| 404 | "We couldn’t find that payment." |
| 409 | "Paystack reported a different amount for this payment. Contact T-Medical support." (nothing is recorded; this should never happen) |
| 502 | "We couldn’t reach Paystack. Try again in a moment." |

The 202 body is `{ "success": true, "message": "…", "data": { "status": "Pending" } }`. The 402 body has `success: false`.

**c) `POST /payments/paystack/webhook`** (called by Paystack, not the client; no sign-in). The server checks the `x-paystack-signature` header (HMAC-SHA512 of the body with the secret key) and answers 401 if it doesn't match. On `charge.success`, the server asks Paystack to verify the reference and records the payment through the same idempotent path, so a closed browser tab never loses a payment. Other events, and references the server didn't create, get 200 and are ignored.

Backend setup: set `PAYSTACK_SECRET_KEY` and `PAYSTACK_PUBLIC_KEY`, and point the Paystack dashboard's webhook URL at `{API}/api/v1/payments/paystack/webhook`.

**Popup cancelled:** call nothing. Show "Online payment cancelled."

### 9.6 Refunds (story AC-02) · Built

**`POST /bills/{id}/refund` · finance ≥ 2**

```json
{ "amount": 5000, "reason": "Doctor unavailable, patient left" }
```

The dialog's amount options are the full net paid and each line amount that is below it. Both come from `Bill`.

| Status | Message |
|---|---|
| 400 | "Give a reason." · "Enter an amount of at least ₦1." |
| 409 | "You can refund at most ₦5,000." |
| 409 | "This bill already has a refund waiting for approval." |
| 409 | "Nothing has been paid on this bill." |

**200** `Bill` with `refund.status` set to "Requested". Everyone with finance ≥ 3 (except the requester) is notified and emailed: "Refund of ₦1,500 on BL-00040 needs approval". The same goes for refunds raised by a cancelled prescription (§7.8) or a cancelled lab test (§8.6).

**`POST /bills/{id}/refund/decision` · finance ≥ 3**

```json
{ "approve": false, "note": "Patient was seen, consultation done" }
```

`note` is **required when rejecting**, and optional when approving.

- **Approve:** records a Refund transaction (method Cash) for `refund.amount`. **200** `{ "bill": Bill, "transaction": Transaction }`.
- **Reject:** **200** `{ "bill": Bill }`.

Either way, the person who asked for the refund is notified: "Refund of ₦1,500 on BL-00040 approved" or "… rejected".

| Status | Message |
|---|---|
| 400 | "Give a reason for rejecting." |
| 409 | "There’s no refund waiting on this bill." |
| 403 | "You can’t approve your own refund request." |
| 409 | "Only ₦500 is left paid on this bill now. Reject this refund and ask for a new one." (approving after other refunds left less than the amount asked) |

`can.decideRefund` is already `false` for the person who asked, so the UI can hide the buttons.

### 9.7 `POST /bills/{id}/cancel` · finance ≥ 3 · Built

`{ "reason": "Booked twice by mistake" }` → **200** `Bill` (Cancelled). The linked record is cancelled too: a consultation if the patient hasn't been seen yet (Awaiting payment or Waiting), a pharmacy task (an unpaid bill means nothing was dispensed), or a lab task (nothing was started). **Built** for all three.

400 `data.reason` "Give a reason." · 409 "This bill has payments. Refund them instead of cancelling." · "This bill is already cancelled." · "Registration bills can’t be cancelled. Suspend the patient instead."

### 9.8 `GET /transactions` · finance ≥ 1 · Built

Query: `q` (transaction ID, bill ID, payment reference or patient name), `billId`, `method`, `service`, `type` (`Payment` | `Refund`), `from`, `to`, paging. Newest first.

**200** `Page<Transaction>`.

### 9.9 `GET /transactions/export` · finance ≥ 1 · Built

This takes the same filters as §9.8 and returns CSV, with the same format, file naming (`transactions-….csv`) and 10,000-row limit as §9.2. The columns are: Transaction reference, Type, Bill reference, Patient, Service, Amount (refunds are negative), Method, Payment reference, Status, Date, Recorded by.

### 9.10 `GET /transactions/{id}/receipt` · same access as the bill · Built

**200** `Receipt` (§9.4), used for the reprint button.

---

## 10. Finance reports

The Finance overview (story HA-07). The rules follow `Overview` in `finance.tsx`. Money is whole naira. Only **successful** transactions count, and "today", weeks and months are the hospital's.

### 10.1 `GET /finance/summary` · finance ≥ 1 · Built

Query: `period` = `today` | `week` (from Monday) | `month` | `year` | `custom`, default `month`. Each runs up to today. For `custom`, also send `from` and `to` (`YYYY-MM-DD`, both included).

**200**

```json
{
  "from": "2026-12-01",
  "to": "2026-12-21",
  "kpis": {
    "collected":   { "amount": 1845000, "count": 230 },
    "online":      { "amount": 412000,  "percent": 22 },
    "offline":     { "amount": 1433000 },
    "refunded":    { "amount": 15000,   "count": 3 },
    "outstanding": { "amount": 62000,   "bills": 9 }
  },
  "byService": [
    { "service": "Consultation", "amount": 820000 },
    { "service": "Pharmacy", "amount": 610000 },
    { "service": "Laboratory", "amount": 330000 },
    { "service": "Registration", "amount": 70000 }
  ],
  "recent": [ /* Transaction (§9), at most 8 */ ],
  "refundsAwaiting": [ { "billId": "BL-00031", "amount": 5000, "patientId": "HSH-000042", "patientName": "Amaka Obi" } ]
}
```

| Field | Meaning |
|---|---|
| `kpis.collected` | Payments in the period: total and how many ("230 payments") |
| `kpis.online` | Online payments, and their share of `collected` as a whole percent (0 when nothing was collected) |
| `kpis.offline` | `collected` minus `online`: cash, transfer and POS |
| `kpis.refunded` | Refunds paid out in the period: total and how many |
| `kpis.outstanding` | Always **as of now**, whatever the period (the UI tags it "Today"): the sum of `totals.balance` (§9) over every bill that isn't cancelled, and how many have a balance |
| `byService` | All four services, each net of refunds (never below 0), largest first |
| `recent` | The last 8 transactions in the period, newest first, with `patientName` |
| `refundsAwaiting` | Every bill with a refund waiting for a decision, oldest request first. Only for finance ≥ 3; left out otherwise |

Errors: 400 "Choose a start and end date." (`custom` without both) · "The end date is before the start date." · "Choose today, week, month, year or custom."

### 10.2 `GET /finance/series` · finance ≥ 1 · Built

Query: `granularity` = `daily` (last 30 days) | `weekly` (last 12 weeks, Monday to Sunday) | `monthly` (last 12 months), default `monthly`.

**200**

```json
{ "granularity": "daily",
  "points": [ { "label": "21 Dec", "tip": "21 Dec 2026", "from": "2026-12-21", "to": "2026-12-21", "value": 184500 } ] }
```

- Points are oldest first, and the last one is the current day, week or month.
- `value` is collected minus refunded in that bucket.
- `label` and `tip` follow `timeSeries` in `charts.tsx`:
  - daily: "21 Dec" and "21 Dec 2026"
  - weekly: the Monday, "15 Dec" and "Week of 15 Dec 2026"
  - monthly: "Dec" and "Dec 2026"
- Month names are always three letters ("Sep").

Errors: 400 "Choose daily, weekly or monthly."

---

## 11. Staff

**Built.** Rules follow `saveStaff` and `deptForRole` in `core.ts`.

Staff shape (`Staff`), with role and next of kin:

```json
{
  "id": "HSH-ST004",
  "hospitalId": "H-001",
  "name": "Dr. Kemi Ade",
  "title": "Medical Officer",
  "roleId": "H-001-doctor",
  "role": { "id": "H-001-doctor", "name": "Doctor" },
  "departments": ["Consultation"],
  "sex": "Female",
  "licence": "MDCN/12345",
  "email": "kemi@hsh.ng",
  "phone": "0803…",
  "employedAt": "2021-03-01",
  "status": "Active",
  "account": { "status": "Active", "lastSignIn": "2026-12-21T07:55:00Z" },
  "dob": "1988-06-12",
  "address": "…",
  "nok": { "name": "…", "relationship": "Sibling", "phone": "…", "email": "", "address": "" },
  "photo": "…",
  "can": { "edit": true, "suspend": true }
}
```

- `departments` is derived from the role (as `deptForRole` does), so the client never sends it. The default roles map straight to a department (Doctor → Consultation, Pharmacist → Pharmacy, and so on). A custom role goes to Administration if it has settings 3, otherwise to the module it has the highest level in.
- `account.status` is `Invited` until the person sets a password, then `Active`. It shows `Disabled` while they are suspended. `lastSignIn` is `null` until they first sign in.
- `dob`, `address`, `nok` and `photo` are left out when empty. Emails are stored in lower case.
- `can.edit` needs staff ≥ 2. Only a Global Admin can edit a Global Admin, so `can.edit` is false on a Global Admin's record for anyone else. `can.suspend` is `can.edit`, and false on your own record.

### 11.1 `GET /staff` · staff ≥ 1 · Built

Query: `q` (part of the name, staff ID or email), `roleId`, `department` (a name such as `Pharmacy`), `status` (`Active` | `Suspended`), `page`, `size` (default 20, at most 100). Sorted by name.

**200** `Page<Staff>`, without `nok`, `dob` and `address`. 400 "Choose a department from the list." · "Choose Active or Suspended."

### 11.2 `GET /staff/{id}` · staff ≥ 1 · Built

**200** `Staff` (Overview tab). 404 "Staff member not found." for anyone outside your hospital.

### 11.3 `POST /staff` · staff ≥ 2 · Built

The add-staff dialog (story HA-02). Step 1 covers personal details, contact and employment. Step 2 covers role and next of kin. The client sends one request at the end.

```json
{
  "name": "Dr. Kemi Ade",
  "title": "Medical Officer",
  "email": "kemi@hsh.ng",
  "phone": "0803…",
  "sex": "Female",
  "dob": "1988-06-12",
  "employedAt": "2021-03-01",
  "licence": "MDCN/12345",
  "address": "…",
  "photo": "data:image/jpeg;base64,…",
  "roleId": "H-001-doctor",
  "nok": { "name": "…", "relationship": "Sibling", "phone": "…", "email": "", "address": "" }
}
```

- The required fields are `name`, `title`, `email`, `phone`, `sex` (`Female` | `Male`), `employedAt` and `roleId`.
- `nok` is optional. When it is sent, its `name` and `phone` are required.
- `photo` follows the patient photo rules (§5): a JPG or PNG data URL under 2 MB.

**201** `Staff`, with `account.status` set to "Invited", and the message "Kemi Ade added. An invite was sent to kemi@hsh.ng." for the toast. An invite email goes out ("Your T-Medical account at {hospital}", link to `/accept-invite`).

| Status | Message |
|---|---|
| 400 | `data.email` "Check the email address." · `data.roleId` "Choose a role." · `data.employedAt` "Enter the employment date." |
| 400 | `data.name` "Enter the staff member’s name." · `data.title` "Enter a job title." · `data.phone` "Enter a phone number." · `data.sex` "Choose sex." · `data.dob` "Enter a date of birth in the past." · `data["nok.name"]` "Enter the next of kin’s name." · `data["nok.phone"]` "Enter the next of kin’s phone number." · `data.photo` "Use a JPG or PNG photo." · "Use a photo under 2 MB." |
| 409 | "Someone already uses that email." (checked across the whole platform, Super Admins included, because the email is the sign-in) |
| 403 | "Only a Global Admin can give someone the Global Admin role." |

**Tip:** to show "Someone already uses that email" on step 1 before submitting, call `GET /staff/email-available?email=…` (staff ≥ 2), which returns `{ "available": false }`. The check ignores case.

### 11.4 `PATCH /staff/{id}` · staff ≥ 2 · Built

Send only the fields that changed (the same fields as §11.3). A field sent as `null` is cleared; the required fields can't be cleared and answer 400 with the same messages as §11.3. Changing `roleId` updates `departments`.

**200** message "Staff details saved." and `Staff`. Audit: "Staff updated", with one change per field that really changed (Name, Title, Email, Phone, Sex, Date of birth, Employed, Licence, Address, Photo, Next of kin, Role).

| Status | Message |
|---|---|
| 403 | "Only a Global Admin can edit a Global Admin." · "Only a Global Admin can give someone the Global Admin role." |
| 409 | "You can’t change your own role." · "Someone already uses that email." |

Changing someone's email changes what they sign in with. Their current sessions keep working.

### 11.5 `PUT /staff/{id}/status` · staff ≥ 2 · Built

`{ "status": "Suspended" }` or `{ "status": "Active" }`.

- **Suspending** also disables sign-in, ends that person's sessions straight away (their next request answers 401), and removes their roster shifts from today on. Past shifts stay. The roster removal is audited as "Shifts removed".
- **Reactivating** sets the account back to Active, or to Invited if they never set a password.
- Sending the status they already have changes nothing.

| Status | Message |
|---|---|
| 400 | `data.status` "Choose Active or Suspended." |
| 403 | "Only a Global Admin can suspend or reactivate a Global Admin." |
| 409 | "You can’t suspend yourself." |

**200** `Staff`. Audit: "Staff suspended" or "Staff reactivated".

### 11.6 `GET /staff/{id}/work` · staff ≥ 1 · Built

The Work tab. Its content depends on what the person does, checked in this order (as `workFor` in the prototype's staff screen does):

**200**

```json
{
  "kind": "consultations",
  "title": "Consultations",
  "stats": [ { "label": "Seen today", "value": 6 }, { "label": "Waiting now", "value": 2 }, { "label": "Patients all time", "value": 310 } ],
  "rows": { "content": [ ], "page": 0, "size": 10, "totalElements": 310, "totalPages": 31, "last": false }
}
```

| `kind` | Who | `title` | `stats` | Row shape |
|---|---|---|---|---|
| `consultations` | consultation 3 in the Consultation department | "Consultations" | Seen today · Waiting now · Patients all time | `{ id, patient: PatientRef, at, diagnosis, status }`, the consultations booked with them (not those awaiting payment). `at` is when it was completed, or booked if not yet. |
| `dispensings` | pharmacy ≥ 2 | "Prescriptions dispensed" | Dispensed today · All time | `{ id, patient, drugs: string[], at, status }`, the prescriptions they handed drugs over on. `at` is their latest hand-over. |
| `labResults` | laboratory ≥ 2 | "Lab requests processed" | Results today · Requests all time | `{ id, patient, tests: string[], at, status }`, the requests they entered results on. `at` is their latest result. |
| `registrations` | everyone else | "Patients registered" | Registered today · Payments taken today · Collected today | `{ id, patient, at, status }`, the patients they registered, with the patient's status. |

- Rows are newest first. `id` is the consultation, RX, LB or patient ID, for the row link.
- A stat's `value` is a number, except "Collected today", which is money text such as "₦7,000". "Payments taken today" counts every successful transaction they recorded today, refunds included; "Collected today" adds up payments only.
- Query: `page`, `size` (default 10).

### 11.7 `GET /staff/{id}/shifts` · staff ≥ 1 · Built

Query: `from` and `to` as `YYYY-MM-DD` (by default, from 7 days ago to 13 days ahead, 21 days). At most 92 days.

**200**

```json
{ "hoursThisWeek": 40, "upcoming14Days": 9,
  "days": [ { "date": "2026-12-21", "shift": Shift }, { "date": "2026-12-22", "shift": null } ] }
```

- `Shift` is the shape in §12.1. `shift` is `null` on days off.
- `hoursThisWeek` adds up this Monday to Sunday. `upcoming14Days` counts shifts from today to 13 days ahead. Neither depends on `from` and `to`.
- 400 "Use a date like 2026-12-21." · "The end date can’t be before the start date." · "Choose at most 92 days." 404 "Staff member not found." for someone outside your hospital.

### 11.8 `GET /staff/{id}/activity` · staff ≥ 1 · Built

Query: `page`, `size` (default 20). **200** `Page<AuditEntry>` (§15) of actions this person took in this hospital, newest first, with `patientName` filled in.

---

## 12. Roster

**Built.** At most one shift per person per day. The rules follow `shiftInfo`, `setShift`, `copyWeek` and `rosterClashes` in `core.ts`.

`Shift` shape, used here and in §11.7:

```json
{ "start": "23:00", "end": "07:00", "band": "N", "bandLabel": "Night", "label": "11pm – 7am", "hours": 8.0, "overnight": true }
```

- `start` and `end` are `"HH:mm"`. An end at or before the start means the shift ends the next day (`overnight: true`), and it still belongs to the day it starts.
- `band` comes from the start time: `M` (Morning) from 05:00 to 11:59, `A` (Afternoon) from 12:00 to 18:59, `N` (Night) otherwise. It drives the colour, coverage counts and gap warnings.
- `label` is `fmtTime` in `core.ts` ("7am", "3:30pm") with an en dash. `hours` can have a fraction, such as `7.5`.

### 12.1 `GET /roster` · roster ≥ 1 · Built

Query: `week`, any date as `YYYY-MM-DD` (the server uses that week's Monday; by default, this week); `department` (optional), a department name as in §11, such as `Pharmacy`. An unknown department answers 400 "Choose a department from the list."

**200**

```json
{
  "week": "2026-12-21",
  "days": ["2026-12-21", "2026-12-22", "2026-12-23", "2026-12-24", "2026-12-25", "2026-12-26", "2026-12-27"],
  "staff": [ { "id": "HSH-ST004", "name": "Dr. Kemi Ade", "title": "Medical Officer", "departments": ["Consultation"], "photo": "…" } ],
  "shifts": { "2026-12-21": { "HSH-ST004": Shift } },
  "coverage": { "2026-12-21": { "M": 3, "A": 2, "N": 1 } },
  "warnings": [
    { "type": "rest", "date": "2026-12-22", "staffId": "HSH-ST004",
      "text": "Dr. Kemi Ade gets only 6 hours’ rest between Mon 21 Dec (3pm – 11pm) and Tue 22 Dec (5am – 1pm)" },
    { "type": "gap", "date": "2026-12-25", "text": "No pharmacy staff on an afternoon shift, Fri 25 Dec" }
  ],
  "presets": [ { "key": "M", "label": "Morning", "time": "7am – 3pm", "start": "07:00", "end": "15:00" },
               { "key": "A", "label": "Afternoon", "time": "3pm – 11pm", "start": "15:00", "end": "23:00" },
               { "key": "N", "label": "Night", "time": "11pm – 7am", "start": "23:00", "end": "07:00" } ]
}
```

- `staff` lists active staff only, sorted by name, narrowed by `department`. `shifts` and `coverage` cover the people in `staff`. Every day has a `shifts` entry (`{}` when empty) and all three bands in `coverage`.
- `warnings` are worked out on every read, over all active staff whatever the `department` filter:
  - **rest:** less than 8 hours between the end of one day's shift and the start of the next day's, for the same person. Sunday is checked against the next Monday. The text says "gets no rest" when the shifts overlap. `date` is the second day.
  - **gap:** nobody from Consultation, or from Pharmacy, on a Morning or an Afternoon shift, Monday to Saturday.

### 12.2 `PUT /roster/shifts` · roster ≥ 2 · Built

One call sets or removes several shifts. It covers the shift dialog together with its "also apply to" days.

```json
{
  "shifts": [
    { "date": "2026-12-21", "staffId": "HSH-ST004", "start": "08:00", "end": "16:00" },
    { "date": "2026-12-22", "staffId": "HSH-ST004", "start": "08:00", "end": "16:00" },
    { "date": "2026-12-23", "staffId": "HSH-ST004", "remove": true }
  ]
}
```

The whole set is checked first and applied together, or not at all. Setting the times a cell already has, or removing an empty cell, changes nothing. Each real change is audited ("Shift set" or "Shift removed", from and to the label, or "Off").

| Status | Message |
|---|---|
| 400 | "Choose a start and end time." · "The shift can’t start and end at the same time." · "A shift can be at most 16 hours." |
| 400 | "Add at least one shift." · "Send at most 200 shifts at a time." · "Choose a date and a staff member for each shift." · "Each person can have only one shift a day." · "Use a date like 2026-12-21." |
| 404 | "Staff member not found." |
| 409 | "Kemi Ade is suspended and can’t be rostered." (removing a suspended person's shift is allowed) |

**200** message "Roster updated." and the `GET /roster` response for the first date's week (all departments), warnings included, so the client can show them straight away.

Each person whose shifts changed gets one notification, unless they made the change themselves: "Your shift changed: Mon 21 Dec, 8am – 4pm", "Your shift changed: off on Wed 23 Dec", or "Your shifts changed on 3 days".

### 12.3 `POST /roster/copy-week` · roster ≥ 2 · Built

`{ "fromWeek": "2026-12-14", "toWeek": "2026-12-21", "overwrite": false }`. Any date picks its week.

- Without `overwrite`, only empty cells are filled.
- With `overwrite: true`, the target week becomes a copy of the source week: filled cells are replaced, and target shifts with no shift in the source are removed.
- Only active staff are copied. Changes are audited and notified as in §12.2, plus one "Roster week copied" entry.

400 "Choose the week to copy from and the week to copy to." · "Choose a different week to copy to."

**200** message "Copied 34 shifts." and the target week's roster, plus `"copied": 34` (the shifts set in the target week).

---

## 13. Hospital settings

The Settings screen's four tabs. Every change is written to the audit log (§15) with the action names given below.

### 13.1 `GET /settings/hospital` · settings ≥ 1 · Built

### 13.2 `PATCH /settings/hospital` · settings ≥ 2 · Built

Hospital information (story HA-05). The body and rules are the same as the platform's `PATCH /platform/hospitals/{id}` (§16.2): fields left out stay as they are, and an empty `website` or `logo` clears it.

**200** `{ id, code, name, reg, type, address, city, state, phone, email, website, beds, logo, currency }`: `Hospital` (§16.2) minus `status`, the admins, the dates and `stats`. Message "Hospital details saved."

```json
{ "name": "Hope Specialist Hospital", "beds": 40, "website": "" }
```

- 409 "The hospital code can’t change. It’s part of every patient ID." if `code` is sent with a different value.
- 409 "Only T-Medical support can change the currency." if `currency` is sent with a different value.
- 400 with field messages as in §16.2 ("Enter the hospital’s name.", "Beds can’t be negative.", "Use a logo under 2 MB." and so on).
- Audit: "Hospital details updated", with each changed field.

### 13.3 Fees · Built

Who may use it:

| Endpoint | Needs |
|---|---|
| `GET /settings/fees` | settings ≥ 1, finance ≥ 1, patients ≥ 2 or consultation ≥ 2 |
| `GET /settings/fees/lab-tests` | settings ≥ 1, finance ≥ 1, consultation ≥ 3 or laboratory ≥ 1 |
| Everything else | settings ≥ 2 |

| Method & path | Body | Returns |
|---|---|---|
| `GET /settings/fees` | – | `{ registration: number, consultTypes: ConsultType[], labTestCount: number }` |
| `PUT /settings/fees/registration` | `{ "amount": 2500 }` | `{ registration }` · "Registration fee saved." |
| `POST /settings/fees/consult-types` | `{ "name": "Specialist consultation", "fee": 15000, "description": "" }` | `ConsultType` (201) · "Consultation type added." |
| `PATCH /settings/fees/consult-types/{id}` | any of `name`, `fee`, `description` | `ConsultType` · "Consultation type saved." |
| `PUT /settings/fees/consult-types/{id}/archived` | `{ "archived": true }` or `false` to restore | `ConsultType` |
| `GET /settings/fees/lab-tests` | `q`, `archived` (default `false`), `page` (0), `size` (20, at most 100) | `Page<LabTestDef>`, sorted by name |
| `POST /settings/fees/lab-tests` | `{ "name": "Lipid profile", "price": 8000, "unit": "mmol/L", "range": "TC < 5.2" }` | `LabTestDef` (201) · "Lab test added." |
| `PATCH /settings/fees/lab-tests/{id}` | any of `name`, `price`, `unit`, `range` | `LabTestDef` · "Lab test saved." |
| `PUT /settings/fees/lab-tests/{id}/archived` | `{ "archived": true }` or `false` to restore | `LabTestDef` |

```json
// ConsultType
{ "id": "specialist", "name": "Specialist consultation", "fee": 15000, "description": "", "archived": false }
// LabTestDef
{ "id": "fbc", "name": "Full Blood Count", "price": 4500, "unit": "", "range": "", "archived": false }
```

- Money is whole naira.
- `consultTypes` includes archived types, in price-list order, so the Fees tab can show them greyed out. Booking dialogs should show only `archived: false`.
- `labTestCount` counts active tests.
- "Remove" in the UI **archives** the item. Archived items drop out of booking (§6) and ordering (§8), but old bills keep their names and prices. Booking an archived type returns 400 `{ "typeId": "Choose an active consultation type." }`.
- A price change affects new bills only: bills copy the price when they are made.
- New IDs are made from the name in lower case with spaces and symbols removed ("Thyroid Panel" → `thyroidpanel`), with a number added if that's taken. IDs never change, even if the name does.
- Names are unique per list whatever the case, archived items included, so a restore can never clash.
- `q` on lab tests matches the name or the ID.
- Doctors' test picker uses `GET /settings/fees/lab-tests?size=100`. The booking dialog's types come from `GET /settings/fees`.

Errors:

- 400 `{ "name": "Enter a name." }` · `{ "fee": "Enter a fee of at least ₦0." }` · `{ "amount": "Enter a fee of at least ₦0." }` · `{ "price": "Enter a price of at least ₦0." }` · "Use an amount up to ₦100,000,000." · `{ "archived": "Choose true or false." }`.
- 404 "Consultation type not found." · "Lab test not found."
- 409 "A consultation type called Specialist consultation already exists." · "A lab test called Lipid profile already exists." · "Keep at least one active consultation type."

Audit: "Fees updated" (registration) · "Consultation type added / updated / archived / restored" · "Lab test added / updated / archived / restored".

### 13.4 Roles · read with settings ≥ 1, write with settings ≥ 3 · Built

The Roles tab (story HA-06).

| Method & path | Body | Returns |
|---|---|---|
| `GET /settings/roles` | – | `(Role & { staffCount: number })[]`: Global Admin first, then by name |
| `POST /settings/roles` | `{ "name": "Triage nurse", "description": "", "perms": { "patients": 2, "consultation": 1 } }` | `Role` (201) · "Role created." |
| `PUT /settings/roles/{id}` | same body, all of it | `Role` · "Role saved." |
| `DELETE /settings/roles/{id}` | – | 200, with `data` absent · "Role deleted." |
| `GET /settings/modules` | – | `ModuleDef[]`, the same as `MODULES` in core.ts |

```json
// Role
{ "id": "H-001-RL001", "hospitalId": "H-001", "name": "Triage nurse", "description": "", "locked": false,
  "perms": { "patients": 2, "consultation": 1, "pharmacy": 0, "laboratory": 0, "finance": 0, "staff": 0, "roster": 0, "settings": 0 },
  "staffCount": 3 }
// ModuleDef
{ "key": "patients", "label": "Patients",
  "levels": ["No access", "View patients", "Register & book", "Edit patient records"],
  "checks": ["Can view patients", "Register patients and book visits", "Edit patient records"] }
```

- `perms` in responses always has all eight modules. In requests, modules left out mean 0.
- `staffCount` is only on the list (all staff with the role, suspended ones included).
- A change takes effect for affected staff on their next request, with no new sign-in needed. Their departments (§11) follow the role's new levels.
- PUT replaces the whole role: send `name`, `description` and every `perms` level you want kept.

Errors:

- 400 `{ "name": "Enter a name." }` · `{ "perms": "Unknown module: x." }` · `{ "perms.patients": "Choose a level from 0 to 3." }`.
- 404 "Role not found."
- 409 "The Global Admin role always has full access." (PUT on it) · "The Global Admin role can’t be deleted." · "Staff still have this role. Move them to another role first." · "A role called Triage nurse already exists." (whatever the case).

Audit: "Role created" (each module given a level, with its label) · "Role permissions changed" (each changed module, from label to label, plus name and description) · "Role deleted".

### 13.5 Users and accounts · settings ≥ 3 · Built

The Users tab (story HA-06).

| Method & path | Body | Returns / notes |
|---|---|---|
| `GET /settings/users` | `q` (name, ID or email), `status` (`Active` \| `Invited` \| `Disabled`), `page` (0), `size` (20, at most 100) | `Page<{ id, name, email, photo, role: {id, name}, account: {status, lastSignIn} }>`, by name |
| `PUT /settings/users/{id}/role` | `{ "roleId": "H-001-lab" }` | `Staff` (§11) · "Role changed." |
| `PUT /settings/users/{id}/account` | `{ "status": "Disabled" }` or `{ "status": "Active" }` | `Staff` (§11) |
| `POST /settings/users/{id}/invite` | – | Resends the invite. Message "Invite sent to kemi@hope.ng.", `data` absent. |
| `POST /settings/users/{id}/password-reset` | – | Emails a reset link. Message "Password reset link sent to kemi@hope.ng.", `data` absent. |

- `account.lastSignIn` is `null` until they first sign in.
- `account.status` is what the person sees: a suspended person shows as `Disabled` (§11.5), and `status=Disabled` finds them too.
- Account **Disabled** blocks sign-in and ends their sessions at once (their next request gets 401), but leaves staff status alone, so the person stays on the roster. Staff **Suspended** (§11.5) does both.
- Enabling puts the account back to `Active`, or `Invited` if they never set a password.
- Changing a role works as in §11.4 and moves their departments to match.

Errors:

- 400 `{ "roleId": "Choose a role." }` · `{ "status": "Choose Active or Disabled." }` · "Choose Active, Invited or Disabled." (list filter).
- 403 "Only a Global Admin can give someone the Global Admin role." · "Only a Global Admin can change a Global Admin’s role." · "Only a Global Admin can change a Global Admin’s account."
- 404 "Staff member not found."
- 409 "You can’t disable your own account." · "You can’t change your own role." · "This person has already accepted their invite. Send a password reset instead." · "This person hasn’t accepted their invite yet. Resend the invite instead." · "This person is suspended. Reactivate them first." · "This account is disabled. Enable it first." (the last two on invite and reset).

Audit: "Account disabled" · "Account enabled" · "Invite resent" · "Password reset sent" · "Staff updated" (role change, as §11.4).

---

## 14. Notifications

**Built.** Notifications are sent only by the server, as a side effect of the actions in the table below, in the same transaction. Each person sees only their own.

Notification shape:

```json
{
  "id": "NT-000231",
  "type": "lab",
  "text": "Results ready for Amaka Obi (LB-00009)",
  "link": { "type": "labTask", "id": "LB-00009" },
  "at": "2026-12-21T10:10:00Z",
  "read": false,
  "email": true
}
```

- `type` drives the icon and filter: `consult` | `pharmacy` | `lab` | `bill` | `roster` | `other`.
- `email: true` means the notification was also emailed, and the UI shows "also emailed". The email has the same text as its subject, and a link to the page in the web app.
- `link` uses the same targets as the dashboard (§4.1): `consultation`, `pharmacyTask`, `labTask` and `bill` with an `id`, or `{ "type": "inventory" }` for the drug inventory. It is left out when there is none.
- Only **active** staff of the hospital receive notifications. A notification for a team (such as "pharmacy ≥ 2") isn't sent to the person whose action caused it.

### 14.1 `GET /notifications` · signed in (staff and Super Admins) · Built

Query: `show` = `all` (default) | `unread`, `type`, `page`, `size` (default 20, for "Show more"). Newest first. Any other `show` or `type` answers 400.

**200** a page with two extra fields:

```json
{ "content": [ Notification ], "page": 0, "size": 20, "totalElements": 41, "totalPages": 3, "last": false,
  "unread": 3, "types": ["pharmacy", "lab", "bill"] }
```

`unread` counts all your unread notifications, whatever the filter. `types` lists the types you have any of, for the filter. The top-bar dropdown calls `?size=30`.

### 14.2 `GET /notifications/unread-count` · Built

**200** `{ "unread": 3 }`. Use this for the bell dot, polled every 60 s or on window focus.

### 14.3 `POST /notifications/{id}/read` · Built

No body. **200** `{ "unread": 2 }`, the count left. Reading one twice is fine. Someone else's notification answers 404 "Notification not found." Opening a notification's link should also mark it read.

### 14.4 `POST /notifications/read-all` · Built

No body. **200** `{ "unread": 0 }`.

**Who gets notified:**

| Event | Recipients | Text | Emailed |
|---|---|---|---|
| A consultation is paid | Its doctor, or everyone with consultation ≥ 3 if unassigned | "Amaka Obi is in the consultation queue" | No |
| A new prescription | Pharmacy ≥ 2 | "New prescription for Amaka Obi" | No |
| A prescription's bill is fully paid | Pharmacy ≥ 2 | "Prescription RX-00012 is paid and ready to dispense" | No |
| A substitution is proposed | The prescribing doctor | "Pharmacy asks to substitute … with … for Amaka Obi" | Yes |
| A substitution is decided | The pharmacist who proposed it | "Approved: substitute for Amaka Obi" | No |
| A drug drops to its reorder level | Pharmacy ≥ 3 | "Paracetamol 500 mg is low: 8 tablet left" | No |
| A new lab request | Laboratory ≥ 2 | "New lab request for Amaka Obi" | No |
| A lab request's bill is fully paid | Laboratory ≥ 2 | "Lab request LB-00009 is paid and ready to start" | No |
| A critical result is entered | The requesting doctor | "Critical result for Amaka Obi: Malaria Parasite Seen (+++)" | Yes |
| Lab results are complete | The requesting doctor | "Results ready for Amaka Obi (LB-00009)" | Yes |
| A refund is requested | Finance ≥ 3 | "Refund of ₦1,500 on BL-00040 needs approval" | Yes |
| A refund is approved or rejected | The person who requested it | "Refund of ₦1,500 on BL-00040 approved" | No |
| Your shifts are set, changed or removed (§12.2, §12.3) | That staff member, unless they did it | "Your shift changed: Mon 21 Dec, 8am – 4pm" | No |

Super Admins have nothing that notifies them yet, so their list is empty.

---

## 15. Audit log

`AuditEntry`:

```json
{
  "id": "AU-000981",
  "at": "2026-12-21T09:02:00Z",
  "by": { "id": "HSH-ST002", "name": "Ngozi Eze", "role": "Receptionist" },
  "hospitalId": "H-001",
  "action": "Payment recorded",
  "entity": "Bill",
  "entityId": "BL-00057",
  "patientId": "HSH-000042",
  "patientName": "Amaka Obi",
  "changes": [ { "field": "Amount", "from": null, "to": 5000 } ]
}
```

The audit log is append-only and never edited.

- `hospitalId` is `null` for platform-level actions. `by` is `{ "id": "system", "name": "System", "role": "" }` for actions the server takes on its own (a Paystack webhook, for example).
- `patientName` is filled in on `GET /audit`, `GET /platform/audit` and a staff member's activity (§11.8), and left out when there is no patient. `hospitalName` is only on `GET /platform/audit`.
- `changes` is `[]` when there is nothing to list.

### 15.1 `GET /audit` · settings ≥ 1 · Built

The hospital's own log, newest first.

| Query | Meaning |
|---|---|
| `q` | Part of the action, the person's name or ID, the record ID or the patient ID, whatever the case |
| `entity` | Exact record type, e.g. `Patient`, `Bill`, `Role`, `Staff`, `Fees` |
| `entityId` | Exact record ID |
| `patientId` | Everything recorded against one patient |
| `byId` | Everything one person did |
| `from`, `to` | Dates (`YYYY-MM-DD`), both included, in the hospital's time zone |
| `page`, `size` | Default 0 and 20; `size` at most 100 |

**200** `Page<AuditEntry>`.

- 400 "The end date is before the start date."
- There is no way to change or delete an entry: the API has no such endpoint.

---

## 16. Platform (Super Admin)

Everything under `/platform/*` requires a Super Admin token (`kind: "super"`).

Every Super Admin area is **Built**:

| Area | Sections |
|---|---|
| Dashboard | §16.1 |
| Hospitals and their detail tabs | §16.2, §16.3 |
| Patient record | §16.4 |
| Finance | §16.5 |
| Settings | §16.6 |
| Users and roles | §16.7, §16.8 |
| Activity log | §16.9 |

A Super Admin screen that still shows "Coming soon" with the app on the API needs its area added to `BUILT_AREAS` in `frontend/src/config/data-source.ts`, and its screen wired to these endpoints.

### 16.1 `GET /platform/dashboard` · dashboard ≥ 1 · Built

Story SA-01. The rules follow `AdminDashboard` in `admin.tsx`. Money is whole naira.

Query: `revenuePeriod` = `month` | `year` | `all`, default `month`. It only changes `revenueByHospital` (the donut).

**200**

```json
{
  "hospitals": { "registered": 12, "active": 9, "pending": 2, "suspended": 1, "activePercent": 75 },
  "pendingActivation": [ { "id": "H-012", "name": "Lekki Women’s Clinic" } ],
  "patients": { "total": 18402, "registeredToday": 37 },
  "revenueThisMonth": 412300,
  "commissionText": "2.5% of each payment, up to ₦5,000",
  "revenuePeriod": "month",
  "revenueByHospital": [ { "hospitalId": "H-001", "name": "Harmony Specialist Hospital", "code": "HSH", "value": 182000 } ],
  "topHospitals": [ /* Hospital list rows (§16.2), at most 6 */ ]
}
```

| Field | Meaning |
|---|---|
| `hospitals` | Every hospital by status. `registered` is the total. `activePercent` is active ÷ registered as a whole percent (0 when there are none) |
| `pendingActivation` | Hospitals waiting for activation, oldest first, for the warning callout. Empty when none |
| `patients` | Every patient on the platform, and how many were added today (hospital time) |
| `revenueThisMonth` | T-Medical's commission (`platformFee`) on successful transactions since the 1st of this month, all hospitals. Refunds carry a negative fee, so it is net |
| `commissionText` | The current commission, written as the tile shows it: "2.5% of each payment, up to ₦5,000", "2.5% of each payment" (no cap) or "₦150 per payment" (fixed) |
| `revenuePeriod` | The period used, echoed |
| `revenueByHospital` | Commission per hospital since the start of this month, this year or ever. Every hospital is listed, including those at 0, largest first. Pick donut colours on the client |
| `topHospitals` | The first 6 rows of `GET /platform/hospitals` in its order (by name), with `stats.staff`. This fills the "Hospitals" panel |

The commission on a transaction is fixed when it is recorded, so changing the commission in settings doesn't change past revenue.

Errors: 400 "Choose month, year or all." · 403 for Super Admins without dashboard access, and for hospital staff.

### 16.2 Hospitals · Built

Hospital shape (**Built**):

```json
{
  "id": "H-001",
  "code": "HSH",
  "name": "Harmony Specialist Hospital",
  "reg": "RC-123456",
  "type": "Specialist hospital",
  "address": "1 Hospital Road",
  "city": "Ikeja",
  "state": "Lagos",
  "phone": "+234 1 000 0000",
  "email": "info@hsh.ng",
  "website": "https://hsh.ng",
  "beds": 120,
  "logo": "data:image/png;base64,…",
  "currency": "NGN",
  "status": "Active",
  "createdAt": "2026-12-19T10:00:00Z",
  "activatedAt": "2026-12-19T10:05:00Z",
  "admins": [ { "name": "Tunde Bakare", "email": "tunde@hsh.ng", "phone": "+234 803 000 0000", "title": "Hospital Administrator", "accountStatus": "Active" } ],
  "adminName": "Tunde Bakare",
  "adminEmail": "tunde@hsh.ng",
  "adminPhone": "+234 803 000 0000",
  "stats": { "staff": 14, "patients": 1240, "consultationsCompleted": 3180, "collectedThisMonth": 4850000, "commissionThisMonth": 96500 }
}
```

- `adminName`, `adminEmail` and `adminPhone` mirror the first admin, for older screens.
- `admins[].accountStatus` is `Invited`, `Active` or `Disabled`. It is absent until activation creates the account (the UI shows "Not created"). It appears on `GET /{id}` and on writes, but not on the list.
- `stats` feeds the hospitals list's columns and the Details tab's figures. It is on the list, on `GET /{id}` and on writes:
  - `staff` counts **active** staff.
  - `patients` counts every patient, whatever their status.
  - `consultationsCompleted` counts completed consultations, all time.
  - `collectedThisMonth` is payments minus refunds since the 1st of this month, hospital time, in naira.
  - `commissionThisMonth` is the commission T-Medical kept on those, net of what refunds handed back ("Our revenue this month" in the list).
  - They match the Overview tab (§16.3).
- `type` is one of: General hospital, Specialist hospital, Clinic, Teaching hospital, Maternity. `currency` is NGN, GHS, KES or USD.

#### `GET /platform/hospitals` · hospitals ≥ 1 · Built

Query: `q` (name, code or city), `status` (`Pending` | `Active` | `Suspended`), `page`, `size`. Sorted by name. **200** `Page<Hospital>`.

#### `POST /platform/hospitals` · hospitals ≥ 2 · Built

The 2-step onboarding dialog (story SA-02), sent as one request.

```json
{
  "name": "Harmony Specialist Hospital",
  "code": "hsh",
  "type": "Specialist hospital",
  "reg": "RC-123456",
  "beds": 120,
  "email": "info@hsh.ng",
  "phone": "+234 1 000 0000",
  "website": "https://hsh.ng",
  "address": "1 Hospital Road",
  "city": "Ikeja",
  "state": "Lagos",
  "currency": "NGN",
  "logo": "data:image/png;base64,…",
  "admins": [ { "name": "Tunde Bakare", "email": "tunde@hsh.ng", "phone": "+234 803 000 0000", "title": "Hospital Administrator" } ]
}
```

The server upper-cases `code` and trims or lower-cases emails. `currency` defaults to NGN. `website` and `logo` are optional.

**201** `Hospital` with `status: "Pending"`. No accounts or emails are created yet.

| Status | Message |
|---|---|
| 400 | `data.name` "Enter the hospital’s name." · `data.code` "Enter a short code." / "Use 2 to 4 letters for the short code." · `data.type` "Choose the type of hospital." · `data.reg` "Enter the registration number." · `data.email` "Check the highlighted email address." · `data.phone` · `data.address` · `data.city` · `data.state` · `data.beds` "Beds can’t be negative." · `data.logo` "Use an image for the logo." / "Use a logo under 2 MB." · `data.admins` "Add at least one hospital admin." · `data["admins[0].name"]` "Enter the admin’s name." · `data["admins[0].email"]` |
| 400 | "Each admin needs a different email." |
| 409 | "The code HSH is already used by another hospital." |
| 409 | "tunde@hsh.ng already has a T-Medical account." |

#### `GET /platform/hospitals/{id}` · hospitals ≥ 1 · Built

**200** `Hospital`. 404 "Hospital not found."

#### `PATCH /platform/hospitals/{id}` · hospitals ≥ 2 · Built

The edit dialog (story SA-04). Send only the fields that changed, from the onboarding body minus `admins`. Send `"logo": ""` to remove the logo.

**200** `Hospital`. Audit: "Hospital updated", with field changes.

409 "The hospital code can’t change. It’s part of every patient ID."

#### `PUT /platform/hospitals/{id}/status` · hospitals ≥ 3 · Built

`{ "status": "Active" }` or `{ "status": "Suspended" }`.

- **First activation:** sets `activatedAt`, creates the hospital's default roles and fees, and creates one Global Admin account per `admins[]` contact. Each admin gets an invite email.
- **Suspending:** blocks sign-in for all of that hospital's staff on their next request.
- **Reactivating:** restores access. It creates nothing new.

| Status | Message |
|---|---|
| 400 | "A hospital can’t go back to Pending." |
| 409 | "Activate this hospital before suspending it." |
| 409 | "Someone else just changed this. Refresh and try again." (two people activating at once: only one succeeds) |

**200** `Hospital`. Audit: "Hospital activated" or "Hospital suspended".

### 16.3 Hospital detail tabs · Built

Story SA-03. The rules follow the `Tab*` screens in `admin.tsx`. Money is whole naira, and "this month" starts on the 1st in hospital time. Every endpoint returns 404 "Hospital not found." for an unknown `{id}`.

#### `GET /platform/hospitals/{id}/overview` · hospitals ≥ 1

The summary cards of every tab, in one call:

```json
{
  "details":      { "patients": 1830, "activeStaff": 14, "consultationsCompleted": 6120, "collectedThisMonth": 2450000 },
  "patients":     { "total": 1830, "active": 1790, "pendingPayment": 31, "suspended": 9 },
  "staff":        { "total": 16, "activeAccounts": 13, "doctors": 5, "invitedOrDisabled": 3 },
  "transactions": { "collectedThisMonth": 2450000, "collectedAllTime": 18200000, "commissionThisMonth": 36750, "refundsThisMonth": 15000, "commissionText": "2.5% of each payment, up to ₦5,000" },
  "activity":     { "eventsThisMonth": 4210, "lastActivityAt": "2026-12-21T09:02:00Z", "peopleActiveThisMonth": 12, "recordViewsByTMedical": 4 }
}
```

| Field | Meaning |
|---|---|
| `details.activeStaff` | Staff whose status is Active (the same figure as `stats.staff` on the hospital) |
| `details.consultationsCompleted` | Completed consultations, ever |
| `collectedThisMonth`, `collectedAllTime` | Successful payments minus successful refunds |
| `staff.activeAccounts` | Staff who can sign in. `invitedOrDisabled` is everyone else, suspended staff included |
| `staff.doctors` | Staff who can be booked as a doctor: in the Consultation department, with consultation access 3 |
| `transactions.commissionThisMonth` | T-Medical's commission (`platformFee`) this month, net of refunds |
| `transactions.refundsThisMonth` | Money refunded to patients this month |
| `transactions.commissionText` | As on the platform dashboard (§16.1) |
| `activity.eventsThisMonth` | Audit entries at this hospital this month |
| `activity.lastActivityAt` | The newest entry, or `null` when there are none |
| `activity.peopleActiveThisMonth` | Different people with entries this month, Super Admins included (onboarding and activation are logged at the hospital) |
| `activity.recordViewsByTMedical` | How many times Super Admins have opened a patient record here, ever (§16.4). Visits and bills opened inside a record don’t count |

#### Tabs

| Tab | Endpoint | Area | Query | Rows |
|---|---|---|---|---|
| Patients | `GET /platform/hospitals/{id}/patients` | patients ≥ 1 | `q` (name, ID or phone), `status` | `{ id, name, photo, sex, age, phone, registeredAt, status }` |
| Staff | `GET /platform/hospitals/{id}/staff` | hospitals ≥ 1 | `q` (name, ID or email) | `{ id, name, email, photo, title, role: {id, name}, departments, account: {status, lastSignIn} }` |
| Transactions | `GET /platform/hospitals/{id}/transactions` | finance ≥ 1 | `q` (transaction, bill, reference or patient name), `billId`, `method` | `Transaction & { patientName, platformFee }` |
| Activity | `GET /platform/hospitals/{id}/audit` | hospitals ≥ 1 | `q` (action, person or record ID) | `AuditEntry` (§15.1), with `patientName` |

- Every tab takes `page` and `size` (default 20, at most 100) and returns `Page<…>`.
- Patients and Staff are sorted by name. Transactions and Activity are newest first.
- Patients rows are list facts only, with no clinical data. `registeredAt` falls back to when the record was made while the registration fee is unpaid.
- Transactions lists **successful** transactions only, as the tab does.
- `platformFee` is negative on refunds, because the commission is returned:
  - A refund hands back the same share of the bill's commission as the share of the bill's money it returns. For example, refunding ₦500 of a ₦5,000 bill that earned ₦125 hands back ₦13.
  - Only commission charged as a percentage comes back. A flat fee is charged per payment and is never returned.
  - "The bill's money" is what it holds before the refund: payments minus earlier refunds. "The bill's commission" is its percentage commission minus what earlier refunds handed back. So refunding the rest of a bill hands back the rest of its commission, and no more.
  - Each payment records how its commission was worked out, so the commission settings at the time of the refund play no part. Changing the rate, the cap, or between percentage and flat fee (§16.6) doesn't change what an earlier payment hands back.
  - With commission on online payments only, cash payments carry no commission, so the share comes only from what was taken on the online payments.
- `lastSignIn` is `null` for someone who has never signed in.

#### Patients tab

`GET /platform/hospitals/{id}` carries only the patient **count** (`stats.patients`). The tab needs two calls of its own:

| Part of the tab | Call |
|---|---|
| The four cards (Total patients, Active, Pending payment, Suspended) | `GET /platform/hospitals/{id}/overview`, reading `data.patients`: `{ total, active, pendingPayment, suspended }` |
| The table | `GET /platform/hospitals/{id}/patients?q=&status=&page=0&size=10` |

For the table:

- `q` matches the name, patient ID or phone. Phone matching ignores spaces, so `08033000002` finds `0803 300 0002`.
- `status` is `Active`, `Pending payment` or `Suspended`. Leave it out for all statuses. Any other value is a 400.
- Send `size=10` for the tab's 10 rows a page. Search and filter on the server: the page holds only one page of patients, so filtering in the browser misses the rest.
- Each row is `{ id, name, photo, sex, age, phone, registeredAt, status }`, sorted by name:
  - `age` is in whole years and ready to show. There is no `dob`.
  - `registeredAt` already falls back to when the record was made, so the column needs no `createdAt` fallback.
  - `photo` is left out when the patient has none. Show initials.
- Clicking a row opens the patient record, `GET /platform/patients/{id}` (§16.4). That opening is logged.

With the sample data (README "Sample data"), H-001 returns 6 patients: 5 Active and 1 Pending payment (Musa Danjuma).

### 16.4 Patient record · patients ≥ 1 · Built

The read-only patient record (story SA-05). It follows the profile in `patients.tsx` opened with `readOnly`. Nothing under `/platform/patients` changes anything: there are only GETs.

#### `GET /platform/patients/{id}`

**200**

```json
{
  "patient": { /* Patient (§5) */ },
  "hospital": { "id": "H-001", "name": "Harmony Specialist Hospital", "code": "HSH" },
  "history": [ /* HistoryEvent (§5.6) */ ],
  "consultations": [ /* ConsultationRow (§6.1) */ ],
  "prescriptions": [ /* PharmacyTaskRow (§7.1) */ ],
  "labRequests": [ /* LabTaskRow (§8.1), with results */ ],
  "bills": [ /* BillRow (§9.1) */ ]
}
```

- `history` holds **every** kind of event (Super Admins see all sections), newest first.
- `consultations` lists all of the patient's consultations, newest booking first, with `diagnosis` filled in.
- `prescriptions` and `labRequests` list all of the patient's prescriptions and lab requests, newest first. `labRequests` has `results` filled in, as on the profile (§5.9). Each row's `consultationId` links it to its visit, so the visits table's Prescription and Tests columns ("2 items", "1 test", or "None") come from these lists.
- `bills` lists all of the patient's bills, newest first.
- None of the lists is paged.
- Every `can` flag is `false`, so the UI shows no buttons.

Every call writes "Viewed patient record (Super Admin)" (entity `Patient`) into the **hospital's** audit log, with the patient attached. It shows on the patient's activity (§5.11), on the hospital's Activity tab and in the platform audit log under `kind=views` (§16.9). The UI shows "Opening a record is logged."

#### `GET /platform/patients/{id}/consultations/{consultationId}`

The visit popup. **200** the full `Consultation` (§6), notes included. Every `can` flag is `false`, and `draft` is left out. It writes "Viewed consultation (Super Admin)".

#### `GET /platform/patients/{id}/bills/{billId}`

The bill popup. **200** the full `Bill` (§9), with its transactions. Every `can` flag is `false`, so an unpaid bill shows no pay button. It writes "Viewed bill (Super Admin)".

#### `GET /platform/patients/{id}/prescriptions/{taskId}`

The visit popup's Prescription section. **200** the full `PharmacyTask` (§7.3): its items with dose, frequency, duration and what was dispensed, any substitutions, its dispensings and bill totals. Every `can` flag is `false`. It writes "Viewed prescription (Super Admin)" (entity `Prescription`).

#### `GET /platform/patients/{id}/lab-requests/{taskId}`

The visit popup's Laboratory section. **200** the full `LabTask` (§8.3): its tests with results, flags, comments and earlier results, and the clinical note. A result file's `url` is a signed link, as in §8.8. Every `can` flag is `false`. It writes "Viewed lab request (Super Admin)" (entity `Lab request`).

Use `pharmacyTaskId` and `labTaskId` from the consultation (§6) to call these when the visit popup opens.

Errors: 404 "Patient not found.", "Consultation not found.", "Bill not found.", "Prescription not found." or "Lab request not found.". The last four are also returned when the item belongs to another patient. 403 for Super Admins without patients access, and for hospital staff.

### 16.5 Platform finance · finance ≥ 1 · Built

What T-Medical earns (story SA-06). It follows the Finance screen in `admin.tsx`. All money is whole naira. "Revenue" here means T-Medical's commission on each successful transaction, net of the commission handed back on refunds (§16.3). Months and years follow the hospital calendar (Africa/Lagos).

#### `GET /platform/finance`

**200**

```json
{
  "commissionLong": "T-Medical earns 2.5% of every payment hospitals receive, capped at ₦5,000 per payment.",
  "kpis": { "month": 162, "year": 162, "allTime": 162, "hospitalCollectionsThisMonth": 6500 },
  "byHospital": [
    {
      "hospital": { "id": "H-001", "name": "Harmony Specialist Hospital", "code": "HSH", "logo": "data:image/png;base64,…", "status": "Active" },
      "collectedThisMonth": 6500, "month": 162, "year": 162, "allTime": 162
    }
  ],
  "topThisYear": [ { "hospitalId": "H-001", "code": "HSH", "name": "Harmony Specialist Hospital", "value": 162 } ]
}
```

| Field | Meaning |
|---|---|
| `commissionLong` | The sentence under the title, built from the current commission settings (§16.6). Fixed commission reads "T-Medical earns a flat ₦150 on every payment hospitals receive."; "Online payments only" says "every online payment". |
| `kpis.month` / `year` / `allTime` | T-Medical's commission this month, this year and ever, all hospitals |
| `kpis.hospitalCollectionsThisMonth` | What patients paid hospitals this month: payments minus refunds, all methods |
| `byHospital` | One row per hospital, every status, ordered by name. `logo` is left out when the hospital has none. `collectedThisMonth` is that hospital's payments minus refunds this month |
| `topThisYear` | Every hospital, highest commission this year first. The chart shows the first few; `value` is `year` |

The KPIs are the sums of the rows.

#### `GET /platform/finance/series?granularity=daily|weekly|monthly`

The "Our revenue over time" chart. `granularity` defaults to `monthly`.

**200** `{ "granularity": "monthly", "points": [ { "label": "Dec", "tip": "Dec 2026", "from": "2026-12-01", "to": "2026-12-31", "value": 162 } ] }`

The buckets are the same as the hospital finance chart (§10.2): 30 days, 12 weeks (Monday to Sunday, labelled by Monday, tip "Week of 21 Dec 2026") or 12 months, oldest first. `from` and `to` are both included. `value` is commission, net of refunds, all hospitals.

**400** "Choose daily, weekly or monthly."

#### `GET /platform/finance/export?from=&to=` (finance ≥ 2)

CSV (`text/csv;charset=UTF-8`, with a BOM so Excel reads ₦). `from` and `to` are optional ISO dates, both included. One row per successful transaction, newest first.

Columns: Transaction, Date (`yyyy-MM-dd HH:mm`, Lagos time), Hospital, Service, Type, Method, Amount (NGN), Commission (NGN). Refund rows have a negative amount and a negative commission.

The file is named `tmedical-commission.csv`, or `tmedical-commission-<from>-to-<to>.csv` with dates. Exports hold up to 10,000 rows; past that, **400** "Narrow the dates: an export can hold up to 10,000 rows."

Errors: 403 for Super Admins without finance access (finance ≥ 2 for the export), and for hospital staff.

### 16.6 Platform settings · Built

The "Platform info" tab (story SA-07). It follows `PlatformInfo` in `admin.tsx` and `savePlatform` in `core.ts`. There is one set of settings for the whole platform.

#### `GET /platform/settings` · settings ≥ 1

**200** `Platform`

```json
{
  "name": "T-Medical",
  "legalName": "T-Medical Technologies Ltd",
  "rcNumber": "RC 1849203",
  "supportEmail": "support@tmedical.ng",
  "supportPhone": "0700 863 3425",
  "website": "https://tmedical.ng",
  "address": "12B Admiralty Way, Lekki Phase 1, Lagos",
  "currency": "NGN",
  "timezone": "Africa/Lagos",
  "commission": { "type": "percent", "rate": 2.5, "cap": 5000, "fixed": 150, "appliesTo": "All hospital payments", "settlement": "Weekly" },
  "defaultRegFee": 2000,
  "defaultGeneral": 5000
}
```

- Every field is always present.
- `commission.rate` is a percentage. `cap` 0 means no cap.
- Both `rate` and `fixed` are kept, whichever `type` is in use, so switching back restores the last value.
- `defaultRegFee` and `defaultGeneral` are whole naira.

#### `PATCH /platform/settings` · settings ≥ 2

Body: any of `name`, `legalName`, `rcNumber`, `supportEmail`, `supportPhone`, `website`, `address`, `currency`, `timezone`, `defaultRegFee`, `defaultGeneral`. Fields left out stay as they are.

**200** `Platform`

| Field | Rule | Error (in `data`, with message "Check the highlighted fields.") |
|---|---|---|
| `name` | Can't be empty | "Enter the platform name." |
| `supportEmail` | Empty, or an email address. Stored lower-case | "Check the support email address." |
| `currency` | `NGN`, `GHS`, `KES` or `USD` | "Choose NGN, GHS, KES or USD." |
| `timezone` | `Africa/Lagos`, `Africa/Accra` or `Africa/Nairobi` | "Choose Africa/Lagos, Africa/Accra or Africa/Nairobi." |
| `defaultRegFee`, `defaultGeneral` | 0 or more | "The default … fee can’t be negative." |

- Text is trimmed. Other text fields may be empty.
- Sending `commission` here is refused with **400** "Save the commission on its own, with PUT /platform/settings/commission."
- The defaults apply to **new hospitals**:
  - When a hospital is activated for the first time, its price list starts with `defaultRegFee` as the registration fee and `defaultGeneral` as the General consultation fee (§13.4).
  - When onboarding (§16.2) leaves `currency` out, the hospital gets `currency`.
  - Hospitals that already exist keep their own fees and currency.
- `timezone` is stored and shown. Dates and reports still follow Africa/Lagos for now.
- A save that changes something writes "Platform info updated" to the platform audit log (§16.9, `where=platform`), with each changed field.

#### `PUT /platform/settings/commission` · settings ≥ 3

The whole commission, in one go.

```json
{ "type": "percent", "rate": 1.5, "cap": 2000, "fixed": 150, "appliesTo": "All hospital payments", "settlement": "Weekly" }
```

**200** `Platform`

- `type`, `appliesTo` and `settlement` are required. An unknown value gets **400**.
  - `type` is `percent` or `fixed`.
  - `appliesTo` is `All hospital payments` or `Online payments only`.
  - `settlement` is `Daily`, `Weekly` or `Monthly`.
- **With `percent`:**
  - `rate` must be above 0 and at most 100, with at most two decimal places.
  - `cap` must be 0 or more. Left out means 0 (no cap).
  - `fixed` may be left out, and keeps its saved value.
- **With `fixed`:**
  - `fixed` must be above ₦0.
  - `rate` may be left out, and keeps its saved value.
- A new commission applies to **new transactions only**. Past `platformFee` values never change.
- A refund hands back commission by what the bill's payments were charged, not by the commission in force when the refund is made (§16.3).
- A change writes "Commission settings changed" to the platform audit log, with the old and new commission.

Errors (as `message`):
- 400 "Enter a rate between 0 and 100%."
- 400 "Use at most two decimal places for the rate."
- 400 "The cap can’t be negative. Leave it empty for no cap."
- 400 "Enter the fee per payment."

All three endpoints: 403 for Super Admins without enough settings access, and for hospital staff.

### 16.7 Platform users · settings ≥ 1 to view, ≥ 3 to change · Built

The Users tab (story SA-08): people at T-Medical who can sign in to this admin. It follows `PlatformUsers` in `admin.tsx` and `savePlatformUser` in `core.ts`.

**`SuperAdmin`**

```json
{
  "id": "SA-005", "name": "Kemi Adeleke", "email": "kemi@tmedical.ng", "phone": "0803 123 4567",
  "role": { "id": "PR-02", "name": "Operations", "locked": false },
  "status": "Invited", "lastSignIn": "2026-12-27T09:12:00Z", "createdAt": "2026-12-20T10:00:00Z"
}
```

- `status` is `Active`, `Invited` or `Disabled`.
- `lastSignIn` is left out until they first sign in. The UI shows "Never".

| Method & path | Body | Returns |
|---|---|---|
| `GET /platform/users?q=&status=&page=&size=` | – | `Page<SuperAdmin>`, ordered by name. `q` searches name and email. `status` is one of the three above. `size` defaults to 20, at most 100 |
| `POST /platform/users` | `{ "name": "Kemi Adeleke", "email": "kemi@tmedical.ng", "phone": "", "roleId": "PR-02" }` | **201** `SuperAdmin`, status `Invited`. An invite is emailed ("You’ve been invited to T-Medical admin"). They set a password with `POST /auth/accept-invite` (§3.5) |
| `PATCH /platform/users/{id}` | any of `name`, `phone`, `roleId` | `SuperAdmin` |
| `PUT /platform/users/{id}/status` | `{ "status": "Disabled" }` or `{ "status": "Active" }` | `SuperAdmin` |
| `POST /platform/users/{id}/invite` | – | `message` "Invite sent to kemi@tmedical.ng." |
| `POST /platform/users/{id}/password-reset` | – | `message` "Password reset link sent to kemi@tmedical.ng." |

**Rules**

- The email is stored lower-case. It must not be in use by anyone, Super Admin or hospital staff.
- The email can't change, because it is what they sign in with.
- A new role applies on the person's next request.
- Disabling someone signs them out everywhere at once. Enabling them brings back `Active`, or `Invited` if they never set a password.
- You can't hand out more access than you have:
  - You can't give someone a role with a higher level in any area than your own.
  - You can't change, disable or enable someone whose role has more access than yours.
- The platform must keep at least one active Super Admin on the locked full-access role (PR-01). Disabling the last one, or moving them to another role, is refused.
- Invite and password reset follow §13.5:
  - Resend the invite only to someone who hasn't set a password.
  - Send a password reset only to someone who has.
  - Neither goes to a disabled account.
- Each change writes to the platform audit log (§16.9, `where=platform`), entity `Platform user`:
  - "Platform user invited", with the role
  - "Platform user updated", with each change
  - "Platform user disabled" or "Platform user enabled"
  - "Invite resent"
  - "Password reset sent"

**Errors**

| Status | Message |
|---|---|
| 400 (in `data`, with "Check the highlighted fields.") | `name` "Enter their name." · `email` "Enter their email address." or "Check the highlighted email address." · `roleId` "Choose a role." (also for an unknown role) · `status` "Choose Active or Disabled." |
| 403 | "You can’t give more access than you have yourself." · "You can’t change someone who has more access than you." |
| 404 | "Platform user not found." |
| 409 | "Someone already uses that email." · "The email can’t change. It’s what they sign in with." · "You can’t change your own role." · "You can’t disable your own account." · "Keep at least one active Super Admin with full access." · "This person has already accepted their invite. Send a password reset instead." · "This person hasn’t accepted their invite yet. Resend the invite instead." · "This account is disabled. Enable it first." |

### 16.8 Platform roles · settings ≥ 1 to view, ≥ 3 to change · Built

The Roles tab. It follows `PlatformRoles` in `admin.tsx` and `savePlatformRole` in `core.ts`.

**`PlatformRole`**

```json
{
  "id": "PR-05", "name": "Auditor", "description": "Reads money.", "locked": false,
  "perms": { "dashboard": 1, "hospitals": 0, "patients": 0, "finance": 1, "settings": 0 },
  "userCount": 2
}
```

- `perms` always lists all five areas, 0 for no access.
- The highest level of each area, as `PLATFORM_AREAS` in `core.ts` lists them:
  - `dashboard`: 1
  - `hospitals`: 3
  - `patients`: 1
  - `finance`: 3
  - `settings`: 3
- `userCount` is how many Super Admins hold the role. It is on the list only.

| Method & path | Body | Returns |
|---|---|---|
| `GET /platform/roles` | – | `PlatformRole[]`: the locked role first, then by name |
| `POST /platform/roles` | `{ "name": "Auditor", "description": "", "perms": { "dashboard": 1, "finance": 1 } }` | **201** `PlatformRole`. IDs continue after the seeded PR-01 to PR-04 |
| `PUT /platform/roles/{id}` | same body: the whole role | `PlatformRole` |
| `DELETE /platform/roles/{id}` | – | `message` "Role deleted." |

**Rules**

- `name` is trimmed, up to 60 characters, and unique, ignoring case. `description` is up to 300 characters.
- Areas left out of `perms` get 0.
- You can't give a role more access in any area than you have. When editing, that covers both the role's current access and its new access.
- PR-01 (Super Admin) is locked: it can't be edited or deleted.
- A role someone holds can't be deleted.
- Changes to a role apply to everyone holding it on their next request.
- The checklist ticks cascade (story SA-08): ticking a higher level ticks the lower ones. That logic lives in the UI. The server only stores a level per area.
- Each change writes "Platform role created", "Platform role changed" (with each change) or "Platform role deleted" to the platform audit log, entity `Platform role`.

**Errors**

| Status | Message |
|---|---|
| 400 (in `data`) | `name` "Enter a name." or "Use a shorter name." · `description` "Use a shorter description." · `perms.<area>` "Choose a level from 0 to N." · `perms` "Unknown area: …." |
| 403 | "You can’t give more access than you have yourself." |
| 404 | "Role not found." |
| 409 | "A role called … already exists." · "This role can’t be changed." · "This role can’t be deleted." · "People still have this role. Move them to another role first." |

### 16.9 `GET /platform/audit` · settings ≥ 1 · Built

The Audit Logs tab: every hospital's entries and the platform's own, newest first.

| Query | Meaning |
|---|---|
| `q` | As §15.1 |
| `where` | `platform` for platform-level entries only, or a hospital ID. Leave out for everywhere. |
| `kind` | `super` for actions by Super Admins (anywhere), `views` for Super Admins viewing a patient record ("Viewed patient record (Super Admin)", §16.4). Leave out for all. |
| `from`, `to` | As §15.1 |
| `page`, `size` | As §15.1 |

**200** `Page<AuditEntry & { hospitalName?: string }>`. The "Where" column shows `hospitalName`, or "T-Medical platform" when `hospitalId` is `null`.

- 400 "Choose super or views." · "The end date is before the start date."
- Hospital staff get 403 here, and Super Admins get 403 on `GET /audit`.

---

## 17. Cache invalidation map

After a mutation succeeds, invalidate these TanStack Query keys (from `src/lib/query/query-keys.ts`):

| Mutation | Invalidate |
|---|---|
| Sign in, sign out, or role change affecting yourself | everything (`queryClient.clear()` on sign-out) |
| Register, edit or suspend a patient | `patients.all`, `bills.all`, `dashboard.all` |
| Book, start, save or complete a consultation | `consultations.all`, `bills.all`, `pharmacyTasks.all`, `labTasks.all`, `patients.detail(id)`, `dashboard.all` |
| Any payment, verify, refund or bill cancellation | `bills.all`, `transactions.all`, `finance.all`, `patients.all`, `consultations.all`, `pharmacyTasks.all`, `labTasks.all`, `dashboard.all` |
| Pharmacy task actions | `pharmacyTasks.all`, `bills.all`, `drugs.all`, `dashboard.all` |
| Drug save or restock | `drugs.all`, `dashboard.all` |
| Lab actions | `labTasks.all`, `bills.all`, `patients.all`, `consultations.counts`, `dashboard.all` |
| Staff, account, role or fee changes | `staff.all`, `settings.all` |
| Roster changes | `roster.all`, `staff.shifts`, `dashboard.all` |
| Notification read | `notifications.all` |
| Any platform mutation | `platform.all` |

Every mutation also writes audit rows, so invalidate `audit.all` while an audit screen is open.

---

## 18. Changelog

| Version | Date | Change |
|---|---|---|
| 1.23 | 29 Dec 2026 | Docs only, no API change. §16 now lists every Super Admin area and its sections: all are Built, finance (§16.5) and settings (§16.6) included. §16.3 gains a "Patients tab" note: the list comes from `GET /platform/hospitals/{id}/patients` and the cards from `/overview`, not from `GET /platform/hospitals/{id}`, which carries only the count. |
| 1.22 | 28 Dec 2026 | Built: sign-in limits. `POST /auth/login` and `POST /auth/forgot-password` can now answer 429 with a `Retry-After` header (§1.3, §3.1, §3.7). `/auth/forgot-password` is no longer "always 200". Emails that fail to send are now retried for about 21 hours (§1.10). |
| 1.21 | 28 Dec 2026 | Built: the requests left in the backend handoff. Completing a visit now emails the patient each new bill (§6.7 step 4), so nothing in §6 is "not built yet". `GET /pharmacy/drugs/summary` gains `stockValue` (§7.10). Hospital `stats` gains `patients`, `consultationsCompleted`, `collectedThisMonth` and `commissionThisMonth`, on the list and on each hospital (§16.2). `Content-Disposition` is exposed to the page through CORS (§1.1). |
| 1.20 | 27 Dec 2026 | Added: prescription and lab details on the Super Admin patient record (§16.4). The record now has `prescriptions` and `labRequests` lists, and two new read-only endpoints, `GET /platform/patients/{id}/prescriptions/{taskId}` and `GET /platform/patients/{id}/lab-requests/{taskId}`, each logged in the hospital's audit log. |
| 1.19 | 27 Dec 2026 | Fixed: the commission a refund hands back (`platformFee`, §16.3) no longer depends on the commission settings at the time of the refund. Before, after a switch from a percentage to a flat fee, refunding an earlier payment handed nothing back, and a higher rate handed back more than that payment had earned. Now each payment records how its commission was worked out, and a refund hands back the same share of the bill’s percentage commission as the share of its money it returns. Changed: a partial refund of a payment that hit the cap now hands back its share of the capped fee (₦100,000 of ₦400,000 hands back ₦1,250, not ₦2,500). Past refunds are not rewritten. |
| 1.18 | 27 Dec 2026 | Built: platform users (§16.7) and roles (§16.8). Changed: viewing both now needs settings ≥ 1 (changing still needs 3). Added: `role.locked`, `createdAt` and when `lastSignIn` is left out; the search, status filter and order; the rule that nobody hands out more access than they have; disabling signs people out; the toast messages for invite and reset; role IDs, per-area maximum levels, `userCount` on the list only, the delete message; every error; the audit entries. |
| 1.17 | 27 Dec 2026 | Built: platform settings (§16.6). Added: `defaultRegFee`, `defaultGeneral` and the default currency now apply to new hospitals; validation for every field; `commission` refused on PATCH; which commission fields are kept; audit entries. Changed: the commission errors now match the prototype ("Enter a rate between 0 and 100%.", "Enter the fee per payment."). |
| 1.16 | 27 Dec 2026 | Built: platform finance (§16.5). Added: `hospitalId` on `topThisYear`, `granularity` on the series, optional `from`/`to` on the export, the export file name and row limit, the field meanings and the 400 for an unknown granularity. |
| 1.15 | 27 Dec 2026 | Built: platform patient record (§16.4). Added: the visit and bill popups (`/platform/patients/{id}/consultations/{consultationId}`, `/bills/{billId}`), each logged as its own view; `hospital` on the record; every history kind shown; lists not paged; every `can` flag false; and the 404s. Changed: `recordViewsByTMedical` (§16.3) counts record openings only. |
| 1.14 | 27 Dec 2026 | Fixed: the commission returned on a refund (`platformFee`, §16.3) now follows how the bill was paid. Before, every refund was treated as a cash payment, so with commission on online payments only, refunding an online payment returned none. A refund also never returns more commission than the bill holds. With the current setting (all payments) figures are unchanged. No change to any request or response. |
| 1.13 | 27 Dec 2026 | Built: platform hospital detail tabs (§16.3). Added: what each overview figure counts, `role` on staff rows as `{id, name}`, `page` and `size`, the search fields of each tab, successful transactions only, the `registeredAt` fallback, `lastActivityAt` null when empty, and the 404. |
| 1.12 | 27 Dec 2026 | Built: platform dashboard (§16.1). Added: `revenuePeriod` echoed, the default (`month`), what each figure counts, the commission text formats, every hospital listed in `revenueByHospital`, and the 400 message. Fixed: `GET /staff/{id}/shifts` (§11.7) and the default week of the roster (§12) now take "today" in hospital time; for the first hour after midnight they were a day behind. No change to the request or response. |
| 1.11 | 26 Dec 2026 | Built: finance reports (§10.1, §10.2). Added: `patientId` and `patientName` on `refundsAwaiting`, `granularity` echoed on the series, the defaults (`month`, `monthly`), only successful transactions counting, how `outstanding` and the online percent are worked out, `byService` always listing all four services, label and tip formats, and the 400 messages. |
| 1.10 | 26 Dec 2026 | Built: the dashboard (§4.1). Changed from the planned shape: `queue` rows are the full `ConsultationRow` (§6.1), on-duty `label` is the roster label ("8am – 4pm") and `staff` carries `photo`, and "Results ready" covers the last 3 days as in §6.2. Added: how each tile value and `sub` are counted, "Ready to dispense" including Partially Fulfilled, the attention order and wording, `link.id` left out for inventory and transactions, `greetingName` rules, active staff only on duty, and 403 for Super Admins. |
| 1.9 | 26 Dec 2026 | Built: the audit log (§15.1) and the platform audit log (§16.9). Added: what each query does, dates in the hospital's time zone with both ends included, `size` at most 100, the system actor, `patientName` on both logs and on staff activity (§11.8), `hospitalName` on the platform log, the 400 messages, and which side gets 403. |
| 1.8 | 26 Dec 2026 | Built: hospital settings (§13.1–13.5). Added: the settings response shape, currency locked to support (409), exact toast messages, who may read fees (also consultation ≥ 2 and laboratory ≥ 1), sample `ConsultType`, `LabTestDef`, `Role` and `ModuleDef`, how new fee IDs are made, names unique whatever the case, `consultTypes` including archived ones, role PUT replacing the whole role, `perms` always listing all modules, departments following role changes, re-enabled accounts going back to Invited if no password was set, and every 400/403/404/409 message. New rules: you can't change your own role from the Users tab, only a Global Admin can change a Global Admin's account, and invite or reset is refused while suspended or disabled. |
| 1.7 | 26 Dec 2026 | Built: staff management (§11.1–11.6, §11.8). Suspending now removes roster shifts from today on, as §11.5 always said. Added: how departments come from custom roles, `account.status` Disabled while suspended, the add-staff toast message, the full list of 400 messages, the optional `nok`, the email check ignoring case, null clearing optional fields on PATCH, the exact Work tab titles, stats and row meanings, and paging defaults. New rules: only a Global Admin can edit, suspend or reactivate a Global Admin (403, so no one can take over an admin account by changing its email), you can't change your own role (409), and `can.edit` reflects both. |
| 1.6 | 26 Dec 2026 | Built: the roster (§12.1–12.3), a staff member's shifts (§11.7), and roster notifications (§14). Fixed to match `core.ts`: the presets are 7am–3pm, 3pm–11pm and 11pm–7am, bands come from the start time, shift labels read "7am – 3pm", and the warning texts are the prototype's. Added: the `Shift` shape with `bandLabel`, `time` on presets, any date choosing its week, the department filter's 400, the extra 400 and 404 messages, what `overwrite` does in copy-week, and the date limits on §11.7. Not built yet: removing future shifts when someone is suspended (§11.5) arrives with staff management. |
| 1.5 | 26 Dec 2026 | Built: notifications (§14.1–14.4), and every sender in the table at the end of §14 except roster shifts. Notification texts follow the prototype's `notify` calls. Added: the full list of who is told what (with consultation-queue, paid-and-ready and low-stock rows that the prototype sends), `show` and `type` validation, `unread` in the read responses, the inventory link, and that team notifications skip the person who acted. Clarified in place: substitution, low-stock, critical-result, results-ready and refund notifications (§7.5–7.7, §8.5, §8.7, §9.6), and step 4 of completing a consultation (§6.7). Not built yet: emailing the patient each bill, and roster notifications. |
| 1.4 | 26 Dec 2026 | Built: laboratory (§8.1–8.8) and the profile's lab section (§5.9). Completing a consultation with tests now creates the LB task and its bill (§6.7), so the 501 is gone, and `labTask` is in the response. `resultsReady` in the consultation counts is live (§6.2). Timeline gains `lab-request` and `lab-result` events. A cancelled Laboratory bill cancels its request (§9.7). Added: `readyToStart` on tasks and in counts, a `can` object, `cancelledAt`, field-keyed 400s, file IDs and the way to keep a file on a correction, `GET /lab/files/{id}` for signed links, and the "Choose a test from the price list." error. Clarified: the lab status order (`labStatus` in `core.ts`), what happens to money when a test can't be done, and that a part-paid bill can become fully paid when a test is struck out. Not built yet, marked in place: the critical-result and results-ready notifications. |
| 1.3 | 21 Dec 2026 | Built: pharmacy (§7.1–7.12) and the profile's Prescriptions section (§5.8). Completing a consultation with a prescription now creates the RX task and its bill, with the allergy check (§6.7). Lab tests still answer 501, with a new message. Timeline gains `prescription` and `dispensing` events. Fixed: the pharmacy status order now matches `pharmStatus` in `core.ts`. Added: `view=open` (default) and `history`, `open` in counts, a `can` object on tasks, `GET /pharmacy/drugs/{id}`, `inStock=true`, field-keyed 400s, the category, unit and stock messages for drugs, and a 403 for a doctor answering another doctor's substitution. Changed: cancelling a paid prescription now raises the refund request itself (§7.8), and the message says so. Not built yet, marked in place: substitution and low-stock notifications. |
| 1.2 | 21 Dec 2026 | Clarified in §3: roles come only from the signed-in account. There is no role switcher, so the prototype's switcher is a demo tool to leave out. Build the UI from `/auth/me` and `can`. Built: consultations (§6.1–6.8) and the patient's Visits table (§5.7). The history timeline now has `consultation` events. Fixed: "who sees what" now matches `seesAllConsults` in `core.ts` (Global Admin, consultation below 3, or settings 3), and hidden consultations return 404. Added: the `Cancelled` status and `cancelledAt` (a cancelled bill cancels a consultation not yet seen); field-keyed 400s for booking and completing; the amendment, draft and repeat-start rules. Not built yet, marked in place: creating pharmacy and lab tasks when completing (501 for now), `resultsReady`, and doctor notifications. |
| 1.1 | 21 Dec 2026 | Built: patients (§5.1–5.6, 5.10, 5.11) and bills, payments, refunds, transactions and Paystack (§9). Fixed: consult type and lab test IDs are lower-case codes (`general`, `fbc`), not `CT-`/`LT-` numbers. Added messages: photo type, nested field errors, refund approval when less is left, "Registration bills can’t be cancelled…", 502/503 for Paystack, export row limit, date-range errors. Clarified: PATCH can't clear required fields, reactivating an unpaid patient, the webhook signature, credit after a double payment. Not built yet, marked in place: refund notifications, and the consultation, pharmacy and lab side effects of paying or cancelling a bill. |
| 1.0 | 21 Dec 2026 | First full contract. Built: auth (§3) and platform hospitals (§16.2). Compared with the frontend draft (`frontend/docs/api-contract.md`), this version makes these changes: list rows embed `patient`, `doctor` and `totals`; tab `view` and `/counts` endpoints were added; patient suspend was added; restock takes `batch`; rejecting a refund needs `note`; fees are edited item by item, with lab test search, paging and archiving; the roster takes bulk `PUT /roster/shifts`; staff tabs `work`, `shifts` and `activity` were added; the platform hospital `overview` endpoint covers all tab cards; online payments use initialize → verify with idempotent retry; notifications gained `type` and an unread count; hospital admins carry `accountStatus`; `stats.staff` counts active staff only. |
