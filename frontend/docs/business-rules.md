# Business rules

**Author:** Adedara Samuel

These are the rules the backend must enforce. The frontend implements the same rules in
[`src/lib/tm/core.ts`](../src/lib/tm/core.ts) (the function names are given in brackets), so you can read the code for
the exact behaviour. Error texts in quotes are the messages the UI shows. Return them as they are.

---

## 1. Tenancy

- T-Medical (the **platform**) onboards **hospitals**. Each hospital is an isolated workspace.
- **Staff** belong to exactly one hospital and only ever see that hospital's data.
- **Super Admins** (T-Medical staff) see every hospital, but **patient records are read-only for them and every
  view is logged** (`logPatientView`, audit action "Viewed patient record (Super Admin)").
- Staff of a **Suspended** hospital cannot sign in. Suspending deletes nothing.

## 2. Permissions (hospital)

A **role** holds a level 0–3 for each module. Level N includes everything below it.

| Module         | 1             | 2                       | 3                              |
| -------------- | ------------- | ----------------------- | ------------------------------ |
| `patients`     | View patients | Register & book         | Edit patient records           |
| `consultation` | View queue    | Book & manage queue     | Conduct consultations          |
| `pharmacy`     | View          | Process & dispense      | Manage stock & prices          |
| `laboratory`   | View          | Process & enter results | Manage tests                   |
| `finance`      | View          | Record payments         | Approve refunds & adjust bills |
| `staff`        | View          | Add & edit staff        | Manage staff                   |
| `roster`       | View          | Edit shifts             | Manage roster                  |
| `settings`     | View          | Edit details & fees     | Manage users & roles           |

- Failure message: "Your role can’t {what}. Ask your hospital admin for access." (HTTP 403).
- **Default roles** are created when a hospital is activated (`defaultRoles`): Global Admin (all 3, `locked`),
  Receptionist, Doctor, Pharmacist, Lab Scientist and Accountant. Their exact levels are in `core.ts`.
- The **Global Admin** role is locked: it can't be edited ("The Global Admin role always has full access.") or deleted.
- A role can't be deleted while staff hold it ("Staff still have this role. Move them to another role first.").
- **Consultation visibility** (`seesAllConsults`, `consultVisible`): a doctor (consultation 3) sees their own consultations
  plus unassigned ones that aren't completed. The Global Admin, anyone with settings 3, and anyone with consultation below 3
  (front desk) see all of them.

## 3. Permissions (platform)

Platform roles hold a level per area: `dashboard` (1 View), `hospitals` (1 View, 2 Onboard & edit,
3 Activate & suspend), `patients` (1 View, logged), `finance` (1 View, 2 Export, 3 Manage), and `settings`
(1 View, 2 Edit platform info, 3 Manage users, roles & commission). Only Super Admins may call `/platform/*`
("Only T-Medical admins can do this."). Nobody can disable their own account ("You can’t disable your own account.").

## 4. Patients

- **Registration** (`registerPatient`, patients 2): the patient is created as **Pending payment** with ID
  `{HOSPITALCODE}-{seq:6}` (per-hospital sequence), and a **Registration bill** for the hospital's registration fee is created.
- When the registration bill is **fully paid**, the patient becomes **Active** and `registeredAt` is set.
- Only **Active** patients can be booked ("Finish this patient’s registration payment first.").
- **Editing** needs patients 3. Every changed field goes to the audit log with its old and new values.
- **Credit:** money kept on the patient's account when a paid lab test is cancelled with resolution "credit".

## 5. Bills and payments

- Every chargeable service creates a **bill** with lines `{desc, qty, unit, amount = round(qty × unit)}`.
  Services: Registration, Consultation, Pharmacy and Laboratory.
- **Bill status is never stored.** It is always derived (`totals`):
  - `total = Σ line.amount`, `paid = Σ successful payments`, `refunded = Σ successful refunds`, `net = paid − refunded`,
    `balance = max(0, total − net)`, `credit = max(0, net − total)`.
  - Status is decided by the first rule that matches:
    1. Cancelled.
    2. Refunded: `refunded ≥ paid > 0`.
    3. Fully Paid: `net ≥ total > 0`, or both are 0.
    4. Partially Paid: `net > 0`.
    5. Failed: any failed transaction.
    6. Otherwise Unpaid.
- **Recording a payment** (`recordPayment`):
  - Cash, Bank transfer and POS need finance 2. Online needs no staff permission, but it must be verified with the provider.
  - Rejected when:
    - the bill is cancelled: "This bill was cancelled."
    - there is no balance: "This bill is already paid."
    - the amount is not above 0: "Enter the amount received."
    - the amount is above the balance: "That’s more than the ₦{balance} still owed."
  - **Registration and Consultation must be paid in full.** Pharmacy and Laboratory may be paid in parts
    (`PARTIAL_OK`). The error is "{Service} bills must be paid in full."
  - Bank transfer and POS require a reference. Online requires the provider reference, which the server verifies.
  - Each transaction stores `platformFee` (see §10) **at the time it is written**.
- **When a bill becomes Fully Paid** (`onPaid`):
  - Registration: the patient becomes Active.
  - Consultation: the consultation goes Awaiting payment → **Waiting** (`queuedAt`), and the assigned doctor is notified
    (or everyone with consultation 3 if no doctor is assigned).
  - Pharmacy: the task goes Pending → **Processing**, and pharmacy 2+ users are notified.
  - Laboratory: `paidAt` is set, and laboratory 2+ users are notified.
- **Refunds:**
  - Request (finance 2): the amount must be ≤ net paid ("You can refund at most ₦{net}."). It notifies finance 3.
  - Decide (finance 3): approving writes a new **Refund transaction** (method Cash) with a negative `platformFee`.
    Rejecting just records the decision. Both store who decided, when, and an optional note.
- **Cancel a bill** (finance 3, reason required): only when nothing is paid ("This bill has payments. Refund them
  instead of cancelling.").
- **Adjustments:** a changed line amount is appended to `bill.adjustments` with a reason. Lines are never silently edited.

## 6. Consultations

Status flow: **Awaiting payment → Waiting → In progress → Completed**.

- **Book** (consultation 2 or patients 2): pick a consultation type (its fee becomes the bill) and optionally a doctor.
- **Start** (consultation 3): rejected while Awaiting payment. The doctor becomes the assigned doctor.
- **Save** (consultation 3): saves the clinical fields (`vitals, complaint, history, exam, diagnosis, notes, followUp`) and a
  **draft** of orders (prescriptions, tests, lab note, wizard step) so the doctor can resume.
- **Complete** (consultation 3): a **diagnosis is required** ("Add a diagnosis or assessment before finishing.").
  - Prescriptions create a **Pharmacy task** (`RX-…`) with a Pharmacy bill (drug price × qty) and notify the pharmacy.
  - Tests create a **Lab task** (`LB-…`) with a Laboratory bill (test prices) and notify the lab.
  - `outcome` records which referrals were made.
- **After completion, notes are never overwritten.** Each later change is stored as an **amendment**
  `{at, by, changes[]}` and audited as "Consultation amended".

## 7. Pharmacy

Task status (`pharmStatus`), decided by the first rule that matches:

1. Cancelled.
2. Awaiting doctor: any substitution is pending.
3. Completed: every item has `dispensed ≥ billQty`.
4. Partially Fulfilled: anything has been dispensed.
5. Processing: the bill is paid.
6. Otherwise Pending.

- **Adjust bill quantity** (pharmacy 2, reason required): when the patient already has some of the drug.
  - `billQty` must be between `dispensed` and the prescribed `qty`. The prescription itself never changes.
  - The change can't push the bill below what has been paid ("… Request a refund instead.").
- **Substitute** (pharmacy 2): only while the bill has no payments. It emails and notifies the prescribing doctor.
  - The doctor (consultation 3) approves or rejects.
  - Approving swaps the drug on the item and the bill line, and records a bill adjustment.
- **Dispense** (pharmacy 2):
  - Only when the bill is **fully paid** ("Drugs can only be dispensed after the bill is fully paid.").
  - Not while a substitution is pending.
  - Each quantity must be ≤ the amount left to dispense and ≤ stock.
  - Stock is reduced. A drug at or below its reorder level notifies pharmacy 3.
- **Cancel** (pharmacy 2, reason): only if nothing has been dispensed.
  - If anything is paid, a refund request is raised for the net amount.
  - Otherwise the bill is cancelled.
- **Drugs** (pharmacy 3): add or edit `{name, category, unit, price, qty, reorder, expiry}`. Restocking adds to the quantity and may set a new expiry.
  - Stock status (`stockStatus`), decided by the first rule that matches:
    1. Expired.
    2. Out of stock: qty ≤ 0.
    3. Low stock: qty ≤ reorder.
    4. Expiring soon: within 90 days.
    5. Otherwise In stock.

## 8. Laboratory

Task status (`labStatus`):

- Cancelled when the task is cancelled, or when every test is cancelled.
- Completed when all live tests are Done **and** the task was completed.
- Processing once started.
- Otherwise Pending.

- **Start** (laboratory 2): only when the bill is fully paid.
- **Enter result** (laboratory 2): `{value, flag, comment, file?}`, and only after start.
  - **Correcting** a recorded result requires a reason. The old result is kept in `previous[]`.
- **Cancel a test** (laboratory 2, reason, resolution `refund` | `credit`): the bill line goes to 0.
  - If more was paid than the new total, the excess is either refund-requested (notifies finance 3) or added to the patient's **credit**.
- **Complete** (laboratory 2): every test must be Done or Cancelled. This emails and notifies the requesting doctor
  ("Results ready for …").

## 9. Staff, accounts, roster, settings

- **Staff** (staff 2): IDs are `{CODE}-ST{seq:3}`. A new staff member's account is **Invited** (an email with a set-password link).
  - The department follows the role (`deptForRole`) unless it is set explicitly.
  - **Suspending** a staff member sets the account to **Disabled**.
  - Reactivating restores **Active** if they have signed in before, otherwise **Invited**.
- **Accounts** (settings 3): enable or disable (not your own), resend the invite (while Invited), or send a password reset.
- **Roster** (roster 2): shifts are `{start, end}` per person per day, stored as `HH:mm`.
  - An end before the start means the shift runs overnight.
  - Start ≠ end, and at most 16 hours.
  - "Copy last week" replaces the target week with the previous week's shifts.
  - **Warnings** (`rosterClashes`) are computed, never stored:
    - less than 8 hours' rest between consecutive shifts;
    - no Consultation or Pharmacy staff on a Morning or Afternoon band (Mon–Sat).
  - Bands come from the start hour: 05–11 is Morning, 12–18 is Afternoon, otherwise Night.
- **Fees** (settings 2): the registration fee, consultation types `{name, fee, description}` and lab tests
  `{name, price, unit, range}`. Removing a type or test **archives** it, so old bills still resolve.
- **Hospital details** (settings 2, or a Super Admin): the code can never change (it is part of the patient IDs).

## 10. Platform: hospitals and commission

- **Onboard** (Super Admin): the hospital details plus at least one admin ("Add at least one hospital admin.").
  - The code is 2–4 letters, uppercase and unique.
  - Admin emails must be unique within the request.
  - The hospital starts as **Pending**.
- **Activate** (first time): creates the default roles and fees, plus one **Global Admin** staff account per admin
  (Invited, with an email sent), and sets `activatedAt`. Suspend and Reactivate only flip the status.
- **Commission** (`platformFee`), worked out when each transaction is written:
  - If `appliesTo = "Online payments only"` and the method isn't Online, the fee is 0.
  - **Percent:** `round(amount × rate / 100)`, capped at `cap` if `cap > 0`. On a refund it is the same figure, negated.
  - **Fixed:** `min(amount, fixed)` on payments, 0 on refunds.
  - A commission change applies to **new** transactions only.

## 11. Notifications and audit

- **Notifications** go to one or more staff (or "everyone active in this hospital with module ≥ level").
  - Each has `text`, an in-app `link` (route path), `read`, and `email`. Notifications marked `email` are also emailed.
  - The UI derives the type (Consultation, Pharmacy, Laboratory, Finance, Roster, General) from the link.
- **Audit entry** `{at, by (snapshot), hospitalId|null, action, entity, entityId, patientId?, changes[]}`.
  Write one for every create, update or status change listed above, for sign-in and account changes, and for every Super Admin view
  of a patient record. Audit rows are append-only.
