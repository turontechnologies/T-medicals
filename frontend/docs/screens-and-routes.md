# Screens and routes

**Author:** Adedara Samuel

Every screen in the T-Medical design, where it lives, who can open it, and what data it needs.
Route helpers are in [`src/config/routes.ts`](../src/config/routes.ts), and pages in `src/app/(app)/…` are thin wrappers
around the screen components in `src/components/screens/`.

**Access**

- Hospital staff use the root routes, and Super Admins use `/admin/*`.
  Opening the other area redirects to your home (`components/tm/app-shell.tsx`).
- `/notifications` is open to everyone.
- Inside the hospital area, each menu item appears only if the role has **level ≥ 1** on that module (`lib/tm/nav.ts`).
  Each screen also checks its own permission (`<Screen perm>`).

## Hospital workspace

| Route                   | Screen (file)                                 | Module                      | What it shows / does                                                                                                                             | Main data                                        |
| ----------------------- | --------------------------------------------- | --------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------ | ------------------------------------------------ |
| `/login`                | `LoginScreen` (tm/login-screen)               | –                           | Email + password sign-in                                                                                                                         | `POST /auth/login`                               |
| `/dashboard`            | `DashboardScreen` (dashboard)                 | any                         | Role-aware home: greeting, KPIs, queue, pending tasks, collections chart, low stock, on shift today                                              | `/dashboard/summary`                             |
| `/patients`             | `PatientsScreen` (patients)                   | patients 1                  | Search and filter patients, KPIs, register a patient (wizard, then pay the registration fee)                                                     | `/patients`                                      |
| `/patients/[id]`        | `PatientScreen` → `PatientProfile` (patients) | patients 1                  | Profile header, tabs (Overview, Medical history, Bills & payments, Activity), book consultation, edit, suspend                                   | `/patients/{id}`, `/history`, `/bills`, `/audit` |
| `/consultation`         | `ConsultationQueueScreen` (consultation)      | consultation 1              | Queue (Waiting, In progress, Awaiting payment, Completed), doctor filter, book                                                                   | `/consultations`                                 |
| `/consultation/[id]`    | `ConsultScreen` (consultation)                | consultation 1 (3 to write) | Step wizard: vitals, complaint and history, exam, diagnosis, orders (prescription and lab tests), review and finish; amendments after completion | `/consultations/{id}`                            |
| `/pharmacy`             | `PharmacyTasksScreen` (pharmacy)              | pharmacy 1                  | Prescription tasks by status, with KPIs                                                                                                          | `/pharmacy/tasks`                                |
| `/pharmacy/tasks/[id]`  | `PharmacyTaskScreen` (pharmacy)               | pharmacy 1                  | Items, bill quantity adjust, substitution, dispense, cancel, take payment                                                                        | `/pharmacy/tasks/{id}`                           |
| `/pharmacy/inventory`   | `InventoryScreen` (pharmacy)                  | pharmacy 1 (3 to edit)      | Drug list with stock status, add or edit drug, restock                                                                                           | `/pharmacy/drugs`                                |
| `/laboratory`           | `LaboratoryScreen` (laboratory)               | laboratory 1                | Tabs: Processing, Completed, History, Pending payment                                                                                            | `/lab/tasks`                                     |
| `/laboratory/[id]`      | `LabTaskScreen` (laboratory)                  | laboratory 1                | Start, enter or correct results (with file), cancel test (refund or credit), complete                                                            | `/lab/tasks/{id}`                                |
| `/finance`              | `FinanceScreen` (finance)                     | finance 1                   | Period presets, KPIs, revenue area chart, service donut, recent transactions                                                                     | `/finance/summary`                               |
| `/finance/transactions` | `TransactionsScreen` (finance)                | finance 1                   | Tabs Bills / Transactions with filters and CSV export                                                                                            | `/bills`, `/transactions`                        |
| `/finance/bills/[id]`   | `BillScreen` (finance)                        | finance 1                   | Lines, adjustments, payments, take payment, refund request or decision, cancel, print receipt                                                    | `/bills/{id}`                                    |
| `/staff`                | `StaffScreen` (staff)                         | staff 1                     | Staff table, add staff (2-step wizard)                                                                                                           | `/staff`                                         |
| `/staff/[id]`           | `StaffMemberScreen` (staff)                   | staff 1                     | Tabs Overview, Work, Shifts, Activity; edit, suspend or reactivate                                                                               | `/staff/{id}`                                    |
| `/roster`               | `RosterScreen` (roster)                       | roster 1 (2 to edit)        | Week grid, shift dialog (time pickers, presets, apply to several days), copy last week, warnings, cover row                                      | `/roster`, `/roster/warnings`                    |
| `/settings`             | `SettingsScreen` (settings)                   | settings 1                  | Tabs: Hospital details (logo), Fees (registration, consultation types, lab tests), Users (accounts), Roles (permission checklist)                | `/settings/*`, `/staff`                          |
| `/notifications`        | `NotificationsScreen` (notifications)         | everyone                    | All or Unread, type filter, grouped by day, Open, Mark as read, Mark all read, Show more                                                         | `/notifications/me`                              |

## Platform (Super Admin)

| Route                   | Screen (admin.tsx)     | What it shows / does                                                                                                                                        | Main data                                          |
| ----------------------- | ---------------------- | ----------------------------------------------------------------------------------------------------------------------------------------------------------- | -------------------------------------------------- |
| `/admin`                | `AdminDashboardScreen` | Greeting, pending-activation callout, 4 stat tiles, hospitals table, revenue-by-hospital donut (month, year or all)                                         | `/platform/dashboard`                              |
| `/admin/hospitals`      | `HospitalsScreen`      | Search and status filter, hospitals table, **Onboard hospital** (2 steps: details, then admins)                                                             | `/platform/hospitals`                              |
| `/admin/hospitals/[id]` | `HospitalScreen`       | Header with Edit, Activate, Suspend or Reactivate; tabs Details (KPIs, facts, logo, admins), Patients, Staff, Transactions (with commission), Activity Logs | `/platform/hospitals/{id}` + tab endpoints         |
| `/admin/patients/[id]`  | `AdminPatientScreen`   | The patient profile, **read-only**. Each open is logged. "Back" returns to the hospital's Patients tab                                                      | `/platform/patients/{id}`                          |
| `/admin/finance`        | `AdminFinanceScreen`   | KPIs, commission chart (daily, weekly or monthly), top hospitals bar chart, by-hospital table, CSV export                                                   | `/platform/finance*`                               |
| `/admin/settings`       | `AdminSettingsScreen`  | Tabs: Platform info and **Commission**, Users, Roles, Audit Logs (filter by where and by kind)                                                              | `/platform/settings`, `/users`, `/roles`, `/audit` |

## Shared UI building blocks

| Component                                                                 | File               | Notes                                                                              |
| ------------------------------------------------------------------------- | ------------------ | ---------------------------------------------------------------------------------- |
| `Screen`                                                                  | tm/screen.tsx      | Title, permission gate ("no access" state)                                         |
| `DataTable`                                                               | tm/data-table.tsx  | Paging, page size (shadcn Select), clickable rows, empty state                     |
| `Select`, `DatePicker`, `TimePicker`                                      | tm/fields.tsx      | shadcn (Base UI). Never use native `<select>` or `<input type="date">`             |
| `openDialog`, `Modal`, `confirm`, `ask`, `toast`                          | tm/overlay.tsx     | Centred native `<dialog>`. Popups inside a dialog portal into it (`usePortalHost`) |
| `openPay` / checkout                                                      | tm/payment.tsx     | Cash, transfer, POS and Online (Paystack)                                          |
| `AreaChart`, `BarChart`, `Donut`                                          | tm/charts.tsx      | SVG, theme-aware                                                                   |
| `AppSplash`, `PageSkeleton`, `TableSkeleton`                              | tm/loading.tsx     | Splash while the session loads; skeletons for route loading                        |
| `Tabs`, `PageHeader`, `Panel`, `auditColumns`, `billColumns`, `txColumns` | screens/common.tsx |                                                                                    |
