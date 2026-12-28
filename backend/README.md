# T-Medicals — Backend

Spring Boot 4.2 REST API (Java 21).

## Prerequisites

- JDK 21
- Docker (for the local SQL Server), or an existing SQL Server instance

Maven is not required — use the bundled wrapper (`mvnw` / `mvnw.cmd`).

## Getting started

```bash
cp .env.example .env            # fill in DB_PASSWORD, JWT_SECRET and BOOTSTRAP_ADMIN_EMAIL
docker compose up -d            # SQL Server on :1433 (creates the tmedicals database) and Mailpit on :1025 / :8025
set -a; . ./.env; set +a        # Spring Boot does not read .env itself
./mvnw spring-boot:run          # starts the API on :8080
```

Your IDE can load `.env` instead (IntelliJ: EnvFile plugin; VS Code: `envFile` in launch.json). If those ports are taken,
change `DB_PORT`, `MAIL_PORT`, `MAILPIT_UI_PORT` and `SERVER_PORT` in `.env`, and the port in `DB_URL`.

### First sign-in

There is no default password. On first start, if there are no platform admins, the API emails an invitation to
`BOOTSTRAP_ADMIN_EMAIL`. Locally it lands in Mailpit at http://localhost:8025. The link opens
`$FRONTEND_URL/accept-invite?token=…`. Until the frontend has that page, post the token and a password yourself:

```bash
curl -X POST localhost:8080/api/v1/auth/accept-invite -H 'Content-Type: application/json' \
  -d '{"token":"<token from the email>","password":"<at least 8 characters>"}'
```

Lost the email? `POST /auth/forgot-password` with the address sends a new invitation.

### Sample data

To try every screen without setting a hospital up by hand, start with `DEV_SEED=true` on an empty database:

```bash
DEV_SEED=true ./mvnw spring-boot:run
```

This only works in the dev profile. It creates one active hospital, **Harmony Specialist Hospital** (`H-001`), through
the real services, so the bills, commission, audit entries and notifications are all real. Every account below
signs in with the password `tmedical-dev` (or `DEV_SEED_PASSWORD`, at least 8 characters):

| Email | Who | Role |
|---|---|---|
| `superadmin@tmedical.test` | Tolu Bakare | Super Admin (platform) |
| `admin@harmony.test` | Adaeze Okafor | Global Admin |
| `emeka@harmony.test` | Dr. Emeka Nwosu | Doctor |
| `funke@harmony.test` | Dr. Funke Adeyemi | Doctor |
| `grace@harmony.test` | Grace Eze | Receptionist |
| `bola@harmony.test` | Bola Akinwale | Pharmacist |
| `ngozi@harmony.test` | Ngozi Okeke | Lab Scientist |
| `ibrahim@harmony.test` | Ibrahim Musa | Accountant |

What's in it:

- **Drugs:** six, including one low on stock, one out of stock and one expiring within 30 days.
- **Patients:** six. Musa Danjuma hasn't paid his registration fee yet.
- **Amaka Obi:** seen, her prescription dispensed and her malaria and blood count results back with the doctor. A
  ₦1,000 refund on her consultation is waiting for approval.
- **Chinedu Okonkwo:** seen. His prescription is waiting for payment, and his blood sugar test is paid and ready
  for the lab.
- **Halima Bello:** with Dr. Emeka now, with notes saved as a draft.
- **Segun Adebayo:** paid and waiting in the queue. **Ifeoma Nnaji:** booked, not paid yet.
- **Roster:** shifts for everyone for the 7 days from the day it ran.

It runs once: when `admin@harmony.test` exists, it does nothing, so restarts are safe. To start again, point the app
at a new, empty database. The `.test` addresses can't receive mail, so its emails go nowhere. Never switch it on
outside local development: the password is the same for everyone and written here.

## What's built

| Area | Endpoints |
|---|---|
| Auth | `POST /auth/login`, `/refresh`, `/logout`, `/accept-invite`, `/forgot-password`, `/reset-password`, `GET /auth/me` |
| Platform: hospitals | `GET`/`POST /platform/hospitals`, `GET`/`PATCH /platform/hospitals/{id}`, `PUT /platform/hospitals/{id}/status` |
| Patients | `GET`/`POST /patients`, `GET`/`PATCH /patients/{id}`, `PUT /patients/{id}/status`, `GET /patients/{id}/history`, `/bills`, `/activity` |
| Bills | `GET /bills`, `/bills/export`, `/bills/{id}`, `POST /bills/{id}/payments`, `/refund`, `/refund/decision`, `/cancel` |
| Transactions | `GET /transactions`, `/transactions/export`, `/transactions/{id}/receipt` |
| Online payments | `POST /payments/online/initialize`, `/payments/online/verify`, `/payments/paystack/webhook` (Paystack) |
| Consultations | `GET`/`POST /consultations`, `GET /consultations/counts`, `/doctors`, `GET`/`PATCH /consultations/{id}`, `POST /consultations/{id}/start`, `/complete`, `GET /patients/{id}/consultations` |
| Pharmacy | `GET /pharmacy/tasks`, `/counts`, `/{id}`, `PUT …/items/{i}/bill-quantity`, `POST …/items/{i}/substitution`, `…/substitution/decision`, `…/dispense`, `…/cancel`, `GET /patients/{id}/prescriptions` |
| Drugs | `GET`/`POST /pharmacy/drugs`, `GET /pharmacy/drugs/summary`, `GET`/`PUT /pharmacy/drugs/{id}`, `POST /pharmacy/drugs/{id}/restock` |
| Laboratory | `GET /lab/tasks`, `/counts`, `/{id}`, `POST …/start`, `PUT …/tests/{i}/result`, `POST …/tests/{i}/cancel`, `POST …/complete`, `GET /lab/files/{id}` (signed link), `GET /patients/{id}/lab-tasks` |
| Notifications | `GET /notifications`, `/unread-count`, `POST /notifications/{id}/read`, `/read-all` (sent by the server from billing, consultations, pharmacy, lab and the roster) |
| Roster | `GET /roster`, `PUT /roster/shifts`, `POST /roster/copy-week`, `GET /staff/{id}/shifts` |
| Staff | `GET /staff`, `/email-available`, `/{id}`, `POST /staff`, `PATCH /staff/{id}`, `PUT /staff/{id}/status`, `GET /staff/{id}/work`, `/activity` |
| Dashboard | `GET /dashboard` (tiles, queue, attention, recent activity and who is on duty, by role) |
| Platform users and roles | `/platform/users` (list, invite, edit, status, invite, password reset), `/platform/roles` (list, create, edit, delete) |
| Platform settings | `GET`/`PATCH /platform/settings`, `PUT /platform/settings/commission` |
| Platform finance | `GET /platform/finance`, `/series`, `/export` |
| Platform patient record | `GET /platform/patients/{id}`, `/consultations/{id}`, `/prescriptions/{id}`, `/lab-requests/{id}`, `/bills/{id}` |
| Platform hospital tabs | `GET /platform/hospitals/{id}/overview`, `/patients`, `/staff`, `/transactions`, `/audit` |
| Platform dashboard | `GET /platform/dashboard` |
| Finance reports | `GET /finance/summary`, `GET /finance/series` |
| Settings | `GET`/`PATCH /settings/hospital`; `GET /settings/fees`, `PUT …/registration`, consult types and lab tests (`POST`, `PATCH /{id}`, `PUT /{id}/archived`, `GET …/lab-tests`); `GET`/`POST /settings/roles`, `PUT`/`DELETE /settings/roles/{id}`, `GET /settings/modules`; `GET /settings/users`, `PUT …/{id}/role`, `…/{id}/account`, `POST …/{id}/invite`, `…/{id}/password-reset` |
| Audit log | `GET /audit` (hospital), `GET /platform/audit` (Super Admin) |

Activating a hospital the first time creates its default roles and price list, plus an invited Global Admin account for
each admin contact. Registering a patient raises their registration bill; paying it in full makes them Active.
Booking a consultation raises its bill; paying it puts the patient in the doctor's queue, and cancelling it
cancels the visit. Completing with a prescription raises the pharmacy task and its bill; drugs are dispensed
once it is fully paid. Completing with lab tests raises the lab request and its bill; the lab starts once it
is fully paid, records results (with optional image or PDF files) and sends them back to the doctor.
Sign-in and forgot-password are rate limited (429 with `Retry-After`; contract §3.1, §3.7). Emails that fail to send
are retried for about 21 hours, and a nightly job deletes ended sessions and used or expired links. Tests switch the
background jobs off with `app.jobs.enabled=false` and call them directly.
Online payments need `PAYSTACK_SECRET_KEY` and `PAYSTACK_PUBLIC_KEY` (see `.env.example`); without them the rest of
billing works and online payments answer 503. `docs/api-contract.md` marks every endpoint Built or Planned.

## Commands

| Command | What it does |
|---|---|
| `./mvnw spring-boot:run` | Run locally (dev profile) |
| `./mvnw test` | Run tests (H2, no DB needed). They also pass on SQL Server, with Flyway on |
| `./mvnw verify` | Compile + test |
| `./mvnw package` | Build `target/t-medicals-backend.jar` |
| `docker build -t t-medicals-backend .` | Build production image |

### Continuous integration

`.github/workflows/backend.yml` runs `./mvnw test` on pull requests and pushes to `main` that touch `backend/`, as two checks:

- **Tests (H2):** the in-memory run, as above.
- **Tests (SQL Server 2022):** the same tests against a fresh SQL Server database with the Flyway migrations on and Hibernate set to `validate`, as in production.

Both are required checks on `main`: a pull request can't be merged until they pass. A pull request that doesn't touch the backend skips them, which counts as passing. When one fails, its test reports are kept on the run for 7 days.

## Useful URLs (dev)

- API base: `http://localhost:8080/api/v1`
- Swagger UI: `http://localhost:8080/swagger-ui.html`
- Health: `http://localhost:8080/actuator/health`

## Documentation

- [API contract](docs/api-contract.md): every endpoint, request and response, for the frontend. Rebuild the shareable page with `python3 scripts/build_contract_page.py docs/api-contract.md docs/api-contract.html`.
- [Architecture & conventions](docs/architecture.md)
- [Migrations](src/main/resources/db/migration/README.md)
