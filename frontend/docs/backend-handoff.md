# Backend handoff: start here

**Author:** Adedara Samuel
**Audience:** the engineer building the Spring Boot backend (`../backend`), and anyone picking up the frontend.

The frontend implements the full T-Medical design (every screen, dialog and rule) and runs **without a
backend** today. This document explains how the app is put together, where the business rules live, and
how to swap the demo store for real API calls.

## 0. Integration status (December 2026)

The backend contract in [`../../backend/docs/api-contract.md`](../../backend/docs/api-contract.md) (v1.3) is now
the source of truth for the API. Where it and this folder's `api-contract.md` disagree, the backend's
contract wins.

`NEXT_PUBLIC_DATA_SOURCE` picks the data source (`src/config/data-source.ts`):

- `api` (default): the real backend. A module appears in the menu only once the backend serves it; its
  screens show "coming soon" until then.
- `demo`: the in-browser demo store described below, with every module and no backend needed.

| Area                                                                                   | On the API                                                                |
| -------------------------------------------------------------------------------------- | ------------------------------------------------------------------------- |
| Sign in, sign out, refresh, invite, forgot/reset password (§3)                         | Yes                                                                       |
| Super Admin: hospitals list, onboard, edit, activate / suspend (§16.2)                 | Yes                                                                       |
| Patients: list, register, profile, edit, suspend, history, bills, activity (§5)        | Yes                                                                       |
| Booking a consultation (§6.3, §6.8)                                                    | Yes                                                                       |
| Bills, payments (offline + Paystack), refunds, cancel, receipts, CSV export (§9)       | Yes                                                                       |
| Hospital dashboard                                                                     | Light version from the counts endpoints until `GET /dashboard` (§4) ships |
| Consultation: queue, counts, start, draft save, complete with prescription, amend (§6) | Yes. Lab requests are hidden: `complete` with tests answers 501           |
| Pharmacy: tasks, counts, bill quantity, substitutions, dispense, cancel (§7.1–7.8)     | Yes                                                                       |
| Pharmacy inventory: list, summary, add, edit, receive stock (§7.9–7.12)                | Yes                                                                       |
| Sidebar badges (Consultation queue, Pharmacy ready)                                    | Yes, from the counts endpoints, refreshed once a minute                   |
| Lab, finance overview, staff, roster, settings, notifications, audit, platform tabs    | Waiting for the backend                                                   |

Screens for the API live next to the demo ones: `screens/*-api.tsx`, `tm/api-payment.tsx`,
`hooks/queries/use-*.ts` and `services/*.service.ts`.

**Requests for the backend** (found while integrating):

1. **Expose `Content-Disposition` in CORS** (`Access-Control-Expose-Headers`). Browsers hide that header from
   the page otherwise, so CSV downloads can't use the server's file name. The frontend builds the same name
   for now (`services/bills.service.ts`).
2. **Consider serving the API on the app's origin** (or behind the same domain in production). Cross-origin
   calls pay a CORS preflight round trip per new URL. `Access-Control-Max-Age: 3600` is already set, but
   browsers cache preflights per URL, so every new search or page pays one. On a slow mobile network that is
   roughly 150 to 300 ms per request.
3. **Lab requests from a consultation (§6.7 step 3, §8).** `complete` with `tests` answers 501, so the form
   hides its Investigations step and sends `tests: []`. Once the lab module ships, the form needs the lab
   test list (with prices) from a fees endpoint, and `labTests` in `apiSource` (`screens/consultation-api.tsx`)
   switches the step back on. `resultsReady` in `/consultations/counts` is still always empty.
4. **Notifications (§14).** A proposed substitution reaches the doctor only through `can.decide` on the
   prescription page. Nothing tells them to look. The same goes for low stock and new prescriptions.
5. **The doctor's drug picker is capped at 100** (`GET /pharmacy/drugs?size=100&inStock=true`, as §7.9
   says). A hospital with more than 100 drugs in stock needs a search endpoint for the picker, or a higher
   cap.
6. **Stock value.** The prototype's inventory header shows the value of stock on hand. `/pharmacy/drugs/summary`
   has no such field, so the API screen leaves that chip out. Add `stockValue` (non-expired qty × price) if it's
   wanted.
7. **Doctors to test with.** `/consultations/doctors` lists staff with consultation 3 in the Consultation
   department. The dev seed has none, and staff management (§11) isn't built, so the only way to see a
   consultation is as a Global Admin. A seeded doctor account would let us test the doctor-only rules (own
   queue, substitution approval).

**Performance budget.** The app is tested as a new user on a low-end phone: production build, cold cache,
CPU slowed 6×, slow 4G (150 ms latency, 1.6 Mbps), 360 px screen. Keep list endpoints paged and small, and
keep the count endpoints cheap, because the dashboard calls them on every visit.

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
