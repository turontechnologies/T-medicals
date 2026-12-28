# Backend production readiness

What has to be true before the T-Medicals backend serves real hospitals. Status as of 28 Dec 2026, against `main` at
`3dccb44` plus the sign-in limits, email retries and cleanup (contract v1.22).

- **Done**: in the code already; nothing to do but keep it that way.
- **Fix**: a gap in the code, to build before launch.
- **Decide**: needs a choice from the product owner; the backend work follows from it.
- **Set up**: work in the hosting environment, not in the code.

## 1. Already in the code

| | Item | Where |
|---|---|---|
| Done | Production image: two-stage Docker build, runs as a non-root user, `prod` profile on by default | `Dockerfile` |
| Done | No default for any secret: the app won't start without `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` and `JWT_SECRET` | `application.yml` |
| Done | JWT secret must be at least 32 characters, checked at startup | `AppProperties` |
| Done | Flyway owns the schema (V1–V12); Hibernate only validates it, so a missing migration stops startup instead of changing tables | `application.yml` |
| Done | The prod profile turns off Swagger and the OpenAPI docs and logs at INFO; error replies never include stack traces or exception messages | `application-prod.yml`, `application.yml` |
| Done | Health checks for a load balancer: `/actuator/health/liveness` and `/actuator/health/readiness`. Only `health` and `info` are exposed, and a mail outage doesn't fail the health check | `application.yml` |
| Done | CORS allows only the origins in `CORS_ALLOWED_ORIGINS`, and exposes `Content-Disposition` for CSV downloads | `SecurityConfig` |
| Done | Passwords are hashed. Refresh tokens are stored as SHA-256 only, and signing out or suspending someone ends their sessions | auth module |
| Done | Paystack webhooks are checked against the `x-paystack-signature` HMAC. Verify, a retry and the webhook record a payment at most once | `OnlinePaymentController`, `OnlinePaymentService` |
| Done | Online payments switch off cleanly (503) when the Paystack keys are blank | billing module |
| Done | Emails are written to an outbox in the same transaction and sent after commit, so a slow mail server never blocks a request | mail module |
| Done | **Sign-in limits:** 5 failures per email or 20 per network address in 15 minutes, and 3 reset requests per email or 10 per address an hour, then 429 with `Retry-After`. Counts are in the database, so they hold across restarts and instances | `SignInLimiter` |
| Done | **Email retries:** a failed or never-sent email is retried 1, 5, 30, 120, 360 and 720 minutes after each failure, then given up on with an `ERROR` log. The body is kept only until then, encrypted with AES-256-GCM. Each attempt is claimed in the database, so several instances never send it twice | `MailDispatcher`, `OutboxCipher` |
| Done | **Nightly cleanup** at 03:30 Lagos time deletes sessions, invite and reset links, and limit counts a day after they stop mattering | `AuthCleanup` |
| Done | Sample data and its shared password load only in the dev profile with `DEV_SEED=true` | `DevDataSeeder` |
| Done | The tests run on H2 and on SQL Server 2022 with the migrations for every backend PR, and `main` requires them | `.github/workflows/backend.yml` |

## 2. Code gaps to fix before launch

None left. The three found on 28 Dec 2026 (unlimited sign-in attempts, emails never retried, sessions and links never
cleaned up) are built and listed in section 1. The background jobs claim their work in the database, so running more
than one instance needs no extra locking.

## 3. Decisions for the product owner

| | Decision | What it affects |
|---|---|---|
| Decide | **Where the backend runs.** Any host that runs a Docker image works, for example a managed container service or a VM | The deploy workflow, how secrets are stored, and how logs and metrics are collected |
| Decide | **Where SQL Server runs.** A managed service (for example Azure SQL) or a self-managed SQL Server 2022 | Backups, restores and patching. A managed service handles most of this |
| Decide | **Hosting region and patient data protection.** The database holds patient medical records | Whether the region and the provider's terms meet the Nigeria Data Protection Act and the hospitals' own requirements. Get this confirmed by whoever handles compliance |
| Decide | **Mail provider and sender address.** For example a transactional email service with SMTP access, sending from a domain you control | `MAIL_*` settings, and the SPF, DKIM and DMARC records the provider asks for, so emails don't land in spam |
| Decide | **Domains.** For example `api.<domain>` for the backend and the frontend's own domain | `CORS_ALLOWED_ORIGINS`, `FRONTEND_URL` (links in emails) and the Paystack webhook URL |
| Decide | **The first Super Admin's name and email.** | `BOOTSTRAP_ADMIN_NAME` and `BOOTSTRAP_ADMIN_EMAIL` |
| Decide | **Paystack live account.** Business verification must be complete before live keys work | `PAYSTACK_SECRET_KEY`, `PAYSTACK_PUBLIC_KEY` |

## 4. Production settings

Set these in the host's secret store, never in a file in the repository. Everything else can keep its default.

| Setting | Value in production |
|---|---|
| `SPRING_PROFILES_ACTIVE` | `prod` (the image sets it already) |
| `DB_URL` | The production JDBC URL with `encrypt=true`. Remove `trustServerCertificate=true` unless the server's certificate can't be verified |
| `DB_USERNAME`, `DB_PASSWORD` | A login for this app only, not `sa`. It needs to create tables for the migrations, and read and write data |
| `DB_POOL_SIZE` | 10 to start. Multiplied by the number of instances, it must stay under the database's connection limit |
| `JWT_SECRET` | New and random: `openssl rand -base64 48`. Changing it later signs everyone out, and emails still waiting to be retried are given up on |
| `CORS_ALLOWED_ORIGINS` | The frontend's production origin, for example `https://app.<domain>` |
| `FRONTEND_URL` | The same frontend origin, so links in emails open the live app |
| `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD` | From the mail provider |
| `MAIL_SMTP_AUTH`, `MAIL_STARTTLS` | `true` |
| `MAIL_FROM` | An address on the verified sending domain |
| `BOOTSTRAP_ADMIN_NAME`, `BOOTSTRAP_ADMIN_EMAIL` | The first Super Admin. Used only while there are none |
| `PAYSTACK_SECRET_KEY`, `PAYSTACK_PUBLIC_KEY` | Live keys (`sk_live_…`, `pk_live_…`). Test keys on staging |
| `FORWARD_HEADERS_STRATEGY` | `native` when the app sits behind a load balancer or proxy that sets `X-Forwarded-For`, so the per-address sign-in limits see the caller's address. Leave it unset (`none`) only if clients reach the app directly |
| `DEV_SEED` | Leave unset. It has no effect outside the dev profile anyway |

## 5. Hosting set-up

| | Item |
|---|---|
| Set up | HTTPS in front of the backend (load balancer or reverse proxy), with HTTP redirected to HTTPS |
| Set up | A deploy workflow: build the Docker image when `main` changes, push it to a registry, deploy it. Use a staging environment first, with its own database and Paystack test keys |
| Set up | Readiness and liveness probes on `/actuator/health/readiness` and `/actuator/health/liveness`, port 8080 |
| Set up | Enough memory for the JVM. The image uses 75% of the container's memory; 1 GB per instance is a sensible start |
| Set up | Database backups: daily full backups plus point-in-time restore, kept for at least 30 days. **Restore one to a test database before launch** to prove it works |
| Set up | Logs: collect the app's output in one place and keep it searchable. Alert on `ERROR` lines, especially `Gave up on email`. `Could not send email` warnings mean the mail server is failing and retries are under way |
| Set up | Uptime monitoring on the health endpoint, alerting someone who can act |
| Set up | In the Paystack dashboard, set the webhook URL to `https://<api domain>/api/v1/payments/paystack/webhook` |

## 6. Before the first hospital

1. Deploy to staging with the production settings, except test Paystack keys.
2. Check that the first Super Admin invite arrives, and that its link opens the live frontend.
3. Onboard a test hospital and run one full visit: register, pay, consult, prescribe, dispense, order a test, enter
   results, refund.
4. Sign in with a wrong password six times and check the sixth gets 429, so the limits see real addresses through
   the proxy (`FORWARD_HEADERS_STRATEGY`). Then sign in from another network to check you weren't blocked by address.
5. Pay one bill online with a Paystack test card. Check that both the verify step and the webhook mark it paid, and
   that the payment is recorded once.
6. Check that an email to a real inbox arrives and isn't marked as spam.
7. Restore last night's backup to a scratch database.
8. Switch to live Paystack keys, deploy to production, and onboard the first real hospital.

## 7. Worth doing soon after launch

- **Uploaded files are stored in the database:** lab result files as `VARBINARY(MAX)`, and photos and logos as text.
  That's simpler to back up, but the database grows with every upload. If it grows fast, move files to object storage
  and keep only a reference in the database.
- **Metrics:** expose Micrometer metrics (request rates, latency, database pool use) to whatever the host provides.
- **Dependency updates:** turn on Dependabot or Renovate for `backend/pom.xml` and the GitHub Actions, so security
  fixes arrive as PRs and run through the required checks.
