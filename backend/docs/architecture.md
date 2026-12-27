# Backend architecture

Spring Boot 4.2 · Java 21 · SQL Server · Flyway · Spring Security (JWT) · springdoc OpenAPI

## Package layout

```
com.turontechnologies.tmedicals
├── TMedicalsBackendApplication.java
├── config/          Framework configuration (security, CORS, OpenAPI, JPA auditing, AppProperties)
├── common/          Code shared by every module — no business logic
│   ├── api/         ApiResponse<T>, PageResponse<T>
│   ├── entity/      BaseEntity (UUID id) and StringIdEntity (readable id such as H-001), both audited and versioned
│   ├── id/          IdGenerator: database sequences and per-hospital counters for readable ids
│   ├── persistence/ Labelled enums, stored and sent as the frontend's labels ("Pending payment")
│   └── exception/   ApiException hierarchy + GlobalExceptionHandler
├── security/        JWT service, auth filter, CurrentUser (who is signed in, permission checks)
└── modules/         One package per business domain (package-by-feature)
    └── <feature>/
        ├── controller/
        ├── service/
        ├── repository/
        ├── entity/
        ├── dto/
        └── mapper/
```

## Rules

1. **Controllers are thin.** Validate input (`@Valid`), call one service method, wrap the result in `ApiResponse`.
2. **Services own business logic and transactions** (`@Transactional` on service methods, `readOnly = true` for queries).
3. **Never expose entities.** Controllers accept and return DTOs (Java `record`s).
4. **Errors are thrown, not returned.** Throw an `ApiException` subclass; `GlobalExceptionHandler` builds the response.
5. **Modules talk through services**, never through another module's repository.
   Where a module needs to react to another (a paid registration bill makes the patient Active), the first publishes
   an event such as `BillFullyPaid` inside its transaction and the other listens with `@EventListener`, so both
   changes commit or roll back together and neither module depends on the other's internals.
   Billing publishes `BillFullyPaid` and `BillCancelled`; patients, consultations, pharmacy and laboratory listen. Modules
   that change a bill they raised (pharmacy re-pricing a line, swapping a drug, calling a prescription off) use
   `BillingService.adjustLine`, `replaceLine`, `strikeTestLine` and `serviceCancelled`, which join the caller's
   transaction. Patient credit from a cancelled lab test goes through `PatientCredit`. Lab result files are
   stored in `lab_file` and served through HMAC-signed links that expire after 15 minutes.
   Modules send notifications through `Notifier.toStaff` and `toTeam`, in their own transaction; emailed ones
   go through the mail outbox, so nothing is sent if the change rolls back.
   The roster stores one `roster_shift` row per person per day as "HH:mm" times; bands, labels and the
   rest and gap warnings are worked out on each read, so they never go stale.
   A staff member's Work tab comes from a `StaffWorkSource` in each module (consultations, pharmacy, lab,
   billing), so the staff module never reads another module's tables. Pharmacy, lab and registration work
   is found through the audit log by who acted (index `ix_audit_actor`). Suspending publishes
   `StaffSuspended`, and the roster removes that person's shifts in the same transaction. Where the patients
   module shows another module's data (the history timeline), that module provides a `PatientHistorySource` bean.
   Settings live with the data they change: hospital details in the hospital module (shared with the platform
   edit through `HospitalDetails`), fees in the fees module and roles and accounts in the staff module. Role
   permissions are read from the database on every request, so a role change needs no new sign-in. Disabling
   an account ends its sessions; it doesn't suspend the person, so they stay on the roster.
   The dashboard is put together from a `DashboardSource` in each module (patients, consultations, pharmacy,
   lab, billing, roster). Each adds its own tiles and attention items after checking the caller's levels, so
   the dashboard module reads no other module's tables.
   The platform dashboard (`PlatformDashboardService`) gathers its figures through each module's services:
   hospital counts and rows from `PlatformHospitalService`, patient counts from `PatientLookup`, and commission
   from `PlatformRevenue` in billing.
   The platform hospital tabs (`PlatformHospitalTabs`) work the same way: each module has a small read service for
   Super Admins (`PlatformPatients`, `PlatformStaff`, `ConsultationStats`, `PlatformTransactions`,
   `PlatformActivity`) that takes the hospital id and leaves the access check to the caller.
   The platform patient record (`PlatformPatientRecords`) reuses each module's own views in a read-only form:
   `PatientService.readOnly`, `ConsultationService.readOnly…`, `PharmacyTaskService.readOnly…`, `LabTaskService.readOnly…`
   and `BillingService.readOnly…` pass no caller, which
   shows every clinical field and sets every `can` flag to false. Each opening is logged in the hospital's audit log.
   Platform finance (`PlatformFinanceService`) reads commission through `PlatformRevenue` in billing. The chart
   buckets (`common/time/ChartBuckets`) and the CSV export rules (`common/csv/Exports`) are shared with the
   hospital finance report.
   Platform settings (`PlatformSettingsService`) hold one row. Onboarding reads the default currency from it, and
   `FeesService.createDefaults` the starting registration and General consultation fees.
   Platform users and roles (`PlatformUserService`, `PlatformRoleService`) follow the hospital ones in the staff
   module. On top of those rules, nobody may give a role or a person more access than they have themselves.
   Each payment stores its `commission_type` next to `platform_fee`. Refunds hand back a share of the bill's
   percentage commission (`CommissionService.refund`) and never read the current settings.
   Finance reports live in the billing module (`FinanceReportService`): totals come from grouped queries on
   successful transactions, and each chart point is its own small query, so day edges follow the hospital's
   time zone on any database.
   The audit log is searched through `AuditQuery` (criteria queries) rather than a specification executor on
   the repository, which would bring a delete method with it: audit rows can only be added and read.
6. **Schema changes go through Flyway** (`src/main/resources/db/migration`). Hibernate only validates.
7. **Configuration goes in `AppProperties`**, bound from `app.*` in `application.yml`. Secrets only via env vars.
8. **All routes are under `/api/v1`.**

## Security model

- Access tokens are short-lived JWTs (`sub`, `kind`, `hid`, `sid`). Refresh tokens are opaque, single-use, and stored
  only as a hash. Replaying an old one ends the session.
- Each request loads the user again from the database. Signing out, disabling an account, suspending a hospital or
  changing a role takes effect at once.
- Services check permissions with `CurrentUser.require(Module, level, "what")` and take the hospital id only from
  `CurrentUser.hospitalId()`, never from the request. `/platform/**` also needs a platform admin in the filter chain.
- Each change writes its audit entry (`AuditService`) in the same transaction. Emails (`MailService`) are queued in
  the transaction and sent only after it commits.

## Response contract

Every endpoint returns:

```json
{ "success": true, "message": null, "data": { ... }, "timestamp": "2026-01-01T00:00:00Z" }
```

Validation errors return `400` with `data` = `{ "field": "message" }`. Paginated endpoints return `PageResponse` inside `data`.

## Profiles

| Profile | Use | Notes |
|---|---|---|
| `dev` (default) | local | SQL logging, Swagger on |
| `prod` | deployed | Swagger off, no stack traces |
| `test` | `mvnw test` | H2 in SQL Server mode, Flyway off |

## Ops endpoints

- `GET /actuator/health` — liveness/readiness
- `GET /swagger-ui.html` — API docs (dev only)

## Money

- Amounts are whole naira in `BIGINT` columns (`long` in Java). Paystack wants kobo; only `HttpPaystackClient`
  multiplies by 100.
- A bill's status and balance are never stored. `Bill` keeps running sums (`paid_amount`, `refunded_amount`) that
  change only together with a new `payment_transaction` row, via `PaymentRecorder`; `BillTotals.of` derives the rest
  and `BillSpecs.status` repeats the same rules in SQL for list filters.
- Every change to a bill's money first takes a row lock on the bill (`BillRepository.lock…`), so concurrent cashiers
  can't overpay. Online checkouts lock their `online_payment` row, so verify, retries and the webhook record a
  payment once.
- Transactions are never edited or deleted. Mistakes are put right with a refund.
