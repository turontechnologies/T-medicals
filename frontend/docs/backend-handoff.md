# Backend handoff: start here

**Author:** Adedara Samuel
**Audience:** the engineer building the Spring Boot backend (`../backend`), and anyone picking up the frontend.

The frontend implements the full T-Medical design (every screen, dialog and rule) and runs **without a
backend** today. This document explains how the app is put together, where the business rules live, and
how to swap the demo store for real API calls.

## 0. Integration status (December 2026)

The backend contract in [`../../backend/docs/api-contract.md`](../../backend/docs/api-contract.md) (v1.23) is now
the source of truth for the API. Where it and this folder's `api-contract.md` disagree, the backend's
contract wins.

`NEXT_PUBLIC_DATA_SOURCE` picks the data source (`src/config/data-source.ts`):

- `api` (default): the real backend. A module appears in the menu only once the backend serves it; its
  screens show "coming soon" until then.
- `demo`: the in-browser demo store described below, with every module and no backend needed.

| Area                                                                                                  | On the API                                                              |
| ----------------------------------------------------------------------------------------------------- | ----------------------------------------------------------------------- |
| Sign in, sign out, refresh, invite, forgot/reset password (§3)                                        | Yes                                                                     |
| Super Admin: hospitals list, onboard, edit, activate / suspend (§16.2)                                | Yes                                                                     |
| Patients: list, register, profile, edit, suspend, history, bills, activity (§5)                       | Yes                                                                     |
| Booking a consultation (§6.3, §6.8)                                                                   | Yes                                                                     |
| Bills, payments (offline + Paystack), refunds, cancel, receipts, CSV export (§9)                      | Yes                                                                     |
| Hospital dashboard                                                                                    | On the API: one call to `GET /dashboard` (§4.1), refreshed every minute |
| Consultation: queue, counts, start, draft save, complete with prescription and lab tests, amend (§6)  | Yes                                                                     |
| Pharmacy: tasks, counts, bill quantity, substitutions, dispense, cancel (§7.1–7.8)                    | Yes                                                                     |
| Pharmacy inventory: list, summary, add, edit, receive stock (§7.9–7.12)                               | Yes                                                                     |
| Laboratory: list, counts, start, results with files, corrections, cancel a test, complete (§8)        | Yes                                                                     |
| Sidebar badges (Consultation queue, Pharmacy ready, Lab ready + processing)                           | Yes, from the counts endpoints, refreshed once a minute                 |
| Staff records: list, filters, add (with email check), edit, suspend, work, shifts, activity (§11)     | Yes                                                                     |
| Roster: week grid, warnings, cover, presets, set/remove shifts, copy last week (§12)                  | Yes. Public holidays are shown and managed on the device (request 5)    |
| Settings: hospital info, fees, consultation types, lab tests, users, roles (§13)                      | Yes                                                                     |
| Super Admin: dashboard (`GET /platform/dashboard`, refreshed every minute) (§16.1)                    | Yes                                                                     |
| Super Admin: hospital tabs (details, patients, staff, transactions, activity) (§16.3–16.4)            | Yes, server paging and search on every tab                              |
| Super Admin: patient record with visits, prescriptions, lab requests and bills (§16.5)                | Yes. Each view is audited by the server                                 |
| Super Admin: platform finance, charts, CSV export (§16.6)                                             | Yes                                                                     |
| Super Admin: platform info, commission, users, roles, audit log (§16.7–16.9)                          | Yes                                                                     |
| Finance overview: period figures, money collected chart, revenue by service, recent activity (§10)    | Yes, refreshed every minute                                             |
| Notifications: page, filters, Show more, mark read, top-bar bell with unread count (§14)              | Yes. The bell polls `/notifications/unread-count` every minute          |
| Pharmacy inventory stock value chip (§7.10 `stockValue`)                                              | Yes                                                                     |
| New accounts: hospital onboard → activate → admin invite → accept → sign in; staff and platform users | Yes, tested end to end with Mailpit (31 Dec 2026)                       |
| Hospital audit log (`GET /audit`, §15.1)                                                              | Not used: the design has no hospital-wide audit screen (see below)      |

Screens for the API live next to the demo ones: `screens/*-api.tsx`, `tm/api-payment.tsx`,
`hooks/queries/use-*.ts` and `services/*.service.ts`.

**Requests for the backend** (found while integrating):

1. **Consider serving the API on the app's origin** (or behind the same domain in production). Cross-origin
   calls pay a CORS preflight round trip per new URL. `Access-Control-Max-Age: 3600` is already set, but
   browsers cache preflights per URL, so every new search or page pays one. On a slow mobile network that is
   roughly 150 to 300 ms per request.
2. **The doctor's pickers are capped at 100** (`GET /pharmacy/drugs?size=100&inStock=true` and
   `GET /settings/fees/lab-tests?size=100`, as §7.9 and §13.3 say). A hospital with more than 100 drugs in
   stock or 100 lab tests needs a search-as-you-type picker, or a higher cap.
3. **Staff sex: the design and the API disagree.** The design's add-staff dialog makes Sex optional ("Prefer
   not to say"), but `POST /staff` requires `Female` or `Male` (`StaffInput.sex`, "Choose sex."). The
   frontend follows the API and marks Sex required. If "Prefer not to say" should stay, accept an empty or
   absent `sex` on create.
4. **Your own staff profile.** In the design anyone opens their own profile from the top-bar menu, but
   `GET /staff/{id}` needs staff ≥ 1 even for your own record (§11.2). The menu item is hidden for people
   without staff access until `GET /staff/{me}` (and its shifts) is allowed for the signed-in person.
5. **Public holidays need an endpoint.** The roster marks Nigerian public holidays (fixed dates, Easter, and
   the expected Eid and Maulud dates in `src/lib/tm/holidays.ts`), and lets a roster editor stop observing
   one, move an expected date once it is announced, or add a hospital day off. Today those choices are kept
   in the browser (`localStorage`, key `tm.holidays.<hospital code>`), so other devices don't see them.
   Proposed: `GET /roster/holidays?year=2027` →
   `[{ date, name, kind: "national"|"custom", expected, observed }]` (roster ≥ 1), and
   `PUT /roster/holidays/{date}` `{ name, observed }` and `DELETE /roster/holidays/{date}` (roster ≥ 2).
   Optionally a `holiday` field on each day of `GET /roster`, so the warnings can say "no one on nights on a
   holiday". Filling cover already uses `PUT /roster/shifts` and needs nothing new.
6. **`GET /settings/hospital` has no `status`.** The design's Account section shows the hospital's status;
   it is left out until the field is sent.
7. **Consultation types have no usage count.** The design's fees table has a "Booked so far" column; add
   `bookedCount` to each type in `GET /settings/fees`, or the column stays hidden.
8. **`GET /settings/users` can't filter by role.** The frontend filters the first 100 users on the device.
   Add `roleId` (and `q`) so large hospitals page correctly.
9. ~~**Suspended hospitals.**~~ **Done.** Tested 31 Dec 2026: staff of a suspended hospital get 403 "Your
   hospital's T-Medical workspace isn't active…" at sign-in, and their open sessions get 401 on the next
   request and on refresh. Reactivating restores sign-in.
10. **`GET /platform/audit?kind=views` also returns bill views.** The contract describes this filter as
    patient-record views, but "Viewed bill" entries come back too. Either narrow the filter or update the
    contract so the frontend can label it correctly.
11. **Patient bills have no payment count.** The design's Super Admin patient Bills tab has a "Payments"
    column; `BillRow` in `GET /platform/patients/{id}` has no count, so the column is left out. Add
    `paymentCount` to show it.
12. **Super Admins never get notifications.** §14 says nothing notifies them yet, so their bell is always
    empty. Suggested events: a hospital onboarded and waiting for activation (hospitals ≥ 3), a hospital
    admin accepting their invite, and a refund over a set amount on any hospital (finance ≥ 3). The
    frontend needs no change: the bell and page already show whatever `GET /notifications` returns. Use
    `link: { "type": "hospital", "id": "H-003" }` for hospital events, and the frontend will add that target.
13. **Invite links point at `FRONTEND_URL`.** In development it is `http://localhost:3000`. Set it per
    environment (staging, production), or new users' invite and reset emails will open the wrong site.

**Built but not used by any screen:** `GET /audit` (§15.1). The design shows audit entries only inside a
patient's and a staff member's "Activity log" tabs, which use `/patients/{id}/activity` (§5.11) and
`/staff/{id}/activity` (§11.8). If a hospital-wide audit screen is wanted, it needs a design first; the
endpoint is ready.

Super Admin choices the frontend made (no backend change needed): `defaultRegFee` and `defaultGeneral`
from `GET /platform/settings` aren't shown, because the design has no fields for them; they are kept
unchanged on save. The users table adds "Resend invite" (invited users) and "Reset password" (active users
other than you), which use `POST /platform/users/{id}/invite` and `/password-reset` but aren't in the design.

Done by the backend in v1.21: `Content-Disposition` exposed through CORS, `stockValue` on the drug summary,
lab requests from a consultation, and seeded doctor and staff accounts (`DEV_SEED=true`, see the backend
README). Both frontend follow-ups are done: the CSV file name comes from the header, and the inventory shows the stock value chip.
**Performance budget.** The app is tested as a new user on a low-end phone: production build, cold cache,
CPU slowed 6×, slow 4G (150 ms latency, 1.6 Mbps), 360 px screen. Keep list endpoints paged and small, and
keep the count endpoints cheap, because the sidebar calls them every minute.

## 1. Read these in order

| #   | Document                                       | What it gives you                                                    |
| --- | ---------------------------------------------- | -------------------------------------------------------------------- |
| 1   | This file                                      | How the frontend works and the plan for wiring the API               |
| 2   | [domain-model.md](domain-model.md)             | Every entity, field, enum and suggested SQL Server table             |
| 3   | [business-rules.md](business-rules.md)         | The rules the server must enforce (money, status flows, perms)       |
| 4   | [api-contract.md](api-contract.md)             | One endpoint per user action, with body, permission and side effects |
| 5   | [screens-and-routes.md](screens-and-routes.md) | Each screen, its route, who sees it, and the data it needs           |
| 6   | [architecture.md](architecture.md)             | Folder layout, data flow, UI conventions                             |

The TypeScript types in [`src/types/domain.ts`](../src/types/domain.ts) are the source of truth for field
names. If a doc and the type disagree, the type wins. Please tell the frontend owner so the doc gets fixed.

## 2. How the frontend works today

```
Screen component ──► core.ts action (e.g. C.recordPayment) ──► in-memory state ──► sessionStorage
        ▲                                                             │
        └──────────── useTM() re-renders on every save() ◄────────────┘
```

- **`src/lib/tm/core.ts`** is the whole backend in miniature. Each exported function (`registerPatient`,
  `recordPayment`, `dispense`, `setHospitalStatus` …) does exactly what the server endpoint must do:
  it checks the permission, validates, changes the data, writes the audit entry and sends notifications.
  **Read it alongside `business-rules.md`.** Every rule has a short comment.
- **`src/lib/tm/seed.ts`** builds realistic demo data: 4 hospitals, staff, patients, bills, roster and audit.
  It is a good source of example payloads.
- **`src/types/domain.ts`** holds the entity shapes.
- **`src/lib/tm/use-tm.ts`** provides `useTM()` (subscribe to the store) and `act(fn, successMessage)`, which runs an
  action, shows a success toast, and shows `error.message` as a red toast if the action throws.

Errors thrown in `core.ts` are written for the end user (e.g. "Pharmacy bills may be paid in parts …").
**The backend should return the same messages** in `ApiResponse.message` with HTTP 400/403/409, because the UI
shows them as they are.

### Demo sign-in

`pnpm dev`, then open `/login`. Any password works.

| Email                               | Role                    |
| ----------------------------------- | ----------------------- |
| `tunde.bakare@harmonyspecialist.ng` | Global Admin (hospital) |
| `grace.eze@harmonyspecialist.ng`    | Receptionist            |
| `ifeoma.nwosu@harmonyspecialist.ng` | Doctor                  |
| `bisi.lawal@harmonyspecialist.ng`   | Pharmacist              |
| `yusuf.bello@harmonyspecialist.ng`  | Lab Scientist           |
| `ngozi.okafor@harmonyspecialist.ng` | Accountant              |
| `temitope@tmedical.ng`              | T-Medical Super Admin   |

Use **Switch role (preview)** under your name in the sidebar to change role without signing out.
Demo data lives in `sessionStorage`. Close the tab (or clear site data) to start again from the seed.

## 3. Plan for wiring the real API

The screens call `core.ts` functions synchronously. Move them to the API one domain at a time.
Both can run side by side, so no big-bang switch is needed.

1. **Auth first.** Implement `/auth/login`, `/auth/me` and `/auth/refresh` (JWT). The login screen
   (`components/tm/login-screen.tsx`) calls `C.signIn(kind, id)`. Replace it with `authService.login` and
   store the token in `store/auth.store.ts` (already set up). `GET /auth/me` must return the `Me` shape from
   `domain.ts`, including the role's `perms`, so the sidebar and permission checks keep working.
2. **Per domain**, following `architecture.md` → "Data flow":
   - Add `services/<domain>.service.ts` using `endpoints.<domain>` (already listed in
     [`src/lib/api/endpoints.ts`](../src/lib/api/endpoints.ts)).
   - Add `hooks/queries/use-<domain>.ts` using `queryKeys.<domain>` (already in
     [`src/lib/query/query-keys.ts`](../src/lib/query/query-keys.ts)).
   - In the screen, replace the `C.xxx()` read with the hook and the `act(() => C.xxx())` call with
     `mutation.mutate()`. On success, invalidate the keys listed in api-contract.md → "Invalidation map".
3. **Derived values stay derived.** Bill status, totals, pharmacy and lab task status, stock status and roster
   warnings are computed (`totals()`, `pharmStatus()`, `labStatus()`, `stockStatus()`, `rosterClashes()`).
   The server should compute them the same way and **return them in responses** (e.g. a `totals` object on
   each bill), so the client never re-derives money.
4. **Delete `core.ts` and `seed.ts`** once nothing imports them.

## 4. Non-negotiables for the server

- **Tenant isolation.** Every hospital-scoped query filters by the caller's `hospitalId`, which is taken from the JWT and never
  from the request. Staff must never read another hospital's data.
- **Permissions are enforced server-side** with the same module and level matrix (business-rules.md §2). The UI
  hides buttons, but that is a convenience, not security.
- **Money is whole Naira (`BIGINT`/`DECIMAL(18,0)`), never floats.** Commission (`platformFee`) is fixed on the
  transaction when it is written. Later commission changes never touch past transactions.
- **Nothing clinical or financial is ever deleted or overwritten.** Completed consultation notes become signed
  amendments, corrected lab results keep the previous value, bills are cancelled rather than deleted, and refunds are new transactions.
- **Audit everything** listed in business-rules.md §9, including **every Super Admin view of a patient record**.
- **Online payments** are recorded only after the server verifies the reference with the provider
  (Paystack _verify transaction_). Never trust the client's "paid" callback.
- **IDs:** patients are `{HOSPITALCODE}-{6 digits}` (e.g. `HSH-000123`), staff are `{CODE}-ST{3 digits}`, and
  other entities use a prefix plus a sequence (`BL-00057`, `TX-00012`, `CN-…`, `RX-…`, `LB-…`). Sequences are per hospital
  for patients and staff and global otherwise. Generate them in the database (a sequence or counter table)
  so they never collide.

## 5. Where the UI-only pieces are

You do not need these for the backend, but they help you find things:

| Concern                          | File                                               |
| -------------------------------- | -------------------------------------------------- |
| Routes and URL helpers           | `src/config/routes.ts`                             |
| Sidebar and permission gating    | `src/lib/tm/nav.ts`, `components/tm/app-shell.tsx` |
| Dialogs, toasts, confirm         | `components/tm/overlay.tsx`                        |
| Payment checkout (Paystack)      | `components/tm/payment.tsx`                        |
| Select / DatePicker / TimePicker | `components/tm/fields.tsx` (shadcn)                |
| Loading splash and skeletons     | `components/tm/loading.tsx`                        |
| Design tokens and component CSS  | `src/styles/tmedical.css`                          |
