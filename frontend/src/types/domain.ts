/**
 * T-Medical domain model.
 *
 * These are the shapes the UI works with. They are also the contract the
 * backend must return (field names, enums and nesting): see
 * docs/domain-model.md for the table-by-table description and
 * docs/api-contract.md for the endpoints that read and write them.
 *
 * Conventions
 * - Every timestamp is an ISO-8601 string in UTC (e.g. "2026-12-19T09:30:00.000Z").
 * - Calendar dates (date of birth, expiry, roster days) are "YYYY-MM-DD".
 * - Money is a whole number of Naira (NGN). No kobo, no floats.
 *
 * Author: Adedara Samuel
 */

/* ------------------------------------------------------------------ */
/* Shared                                                              */
/* ------------------------------------------------------------------ */

export type ISODate = string;
export type ISODateTime = string;

/** Who did something. Snapshotted at the time, so renames don't rewrite history. */
export interface ActorRef {
  id: string;
  name: string;
  role: string;
}

/** One field that changed, as stored in the audit trail and amendments. */
export interface FieldChange {
  field: string;
  from: unknown;
  to: unknown;
}

export type PermissionLevel = 0 | 1 | 2 | 3;

/* ------------------------------------------------------------------ */
/* Session                                                             */
/* ------------------------------------------------------------------ */

export type SessionKind = "super" | "staff";

export interface Session {
  kind: SessionKind;
  id: string;
}

/* ------------------------------------------------------------------ */
/* Platform (T-Medical itself)                                         */
/* ------------------------------------------------------------------ */

export type CommissionType = "percent" | "fixed";
export type CommissionScope = "All hospital payments" | "Online payments only";
export type SettlementCycle = "Daily" | "Weekly" | "Monthly";

export interface Commission {
  type: CommissionType;
  /** Percentage of each payment when type is "percent". */
  rate: number;
  /** Highest fee on a single payment (0 = no cap). Percent only. */
  cap: number;
  /** Flat fee per payment when type is "fixed". */
  fixed: number;
  appliesTo: CommissionScope;
  settlement: SettlementCycle;
}

export interface Platform {
  name: string;
  legalName: string;
  rcNumber: string;
  supportEmail: string;
  supportPhone: string;
  website: string;
  address: string;
  currency: string;
  timezone: string;
  commission: Commission;
  defaultRegFee?: number;
  defaultGeneral?: number;
}

export type PlatformArea = "dashboard" | "hospitals" | "patients" | "finance" | "settings";

export interface PlatformRole {
  id: string;
  name: string;
  description?: string;
  locked?: boolean;
  perms: Partial<Record<PlatformArea, number>>;
}

export type AccountStatus = "Active" | "Invited" | "Disabled";

export interface SuperAdmin {
  id: string;
  name: string;
  email: string;
  phone: string;
  roleId: string;
  status: AccountStatus;
  lastSignIn: ISODateTime | null;
  createdAt: ISODateTime;
  photo?: string;
}

/* ------------------------------------------------------------------ */
/* Hospitals                                                           */
/* ------------------------------------------------------------------ */

export type HospitalStatus = "Pending" | "Active" | "Suspended";

export interface HospitalAdminContact {
  name: string;
  email: string;
  phone?: string;
  title?: string;
}

export interface Hospital {
  id: string;
  /** Three-letter code used in patient and staff ids (e.g. HSH-000123). */
  code: string;
  name: string;
  reg: string;
  type: string;
  address: string;
  city: string;
  state: string;
  phone: string;
  email: string;
  website: string;
  beds: number;
  logo?: string;
  currency: string;
  status: HospitalStatus;
  createdAt: ISODateTime;
  activatedAt?: ISODateTime;
  admins: HospitalAdminContact[];
  adminName: string;
  adminEmail: string;
  adminPhone: string;
}

/* ------------------------------------------------------------------ */
/* Roles and staff                                                     */
/* ------------------------------------------------------------------ */

export type ModuleKey =
  | "patients"
  | "consultation"
  | "pharmacy"
  | "laboratory"
  | "finance"
  | "staff"
  | "roster"
  | "settings";

export interface ModuleDef {
  key: ModuleKey;
  label: string;
  /** Label for each level 0..3. */
  levels: string[];
  /** Checklist wording for levels 1..3. */
  checks: string[];
}

export interface Role {
  id: string;
  hospitalId: string;
  name: string;
  description?: string;
  /** The Global Admin role: full access, cannot be edited or deleted. */
  locked?: boolean;
  perms: Partial<Record<ModuleKey, number>>;
}

export type Department =
  "Administration" | "Counter / Reception" | "Consultation" | "Pharmacy" | "Laboratory" | "Finance";

export type StaffStatus = "Active" | "Suspended";

export interface NextOfKin {
  name: string;
  relationship: string;
  phone: string;
  email?: string;
  address?: string;
}

export interface Staff {
  id: string;
  hospitalId: string;
  name: string;
  title: string;
  roleId: string;
  departments: Department[];
  sex: string;
  licence: string;
  email: string;
  phone: string;
  employedAt: ISODate;
  status: StaffStatus;
  account: { status: AccountStatus; lastSignIn: ISODateTime | null };
  dob?: ISODate;
  address?: string;
  nok?: NextOfKin;
  photo?: string;
}

/* ------------------------------------------------------------------ */
/* Fees and catalogue                                                  */
/* ------------------------------------------------------------------ */

export interface ConsultType {
  id: string;
  name: string;
  fee: number;
  description?: string;
  /** Removed from the price list; kept so old bills still resolve. */
  archived?: boolean;
}

export interface LabTestDef {
  id: string;
  name: string;
  price: number;
  unit: string;
  range: string;
  archived?: boolean;
}

export interface Fees {
  registration: number;
  consultTypes: ConsultType[];
  labTests: LabTestDef[];
}

export interface Drug {
  id: string;
  hospitalId: string;
  name: string;
  category: string;
  unit: string;
  price: number;
  qty: number;
  reorder: number;
  expiry: ISODate;
}

export type StockStatus = "Expired" | "Out of stock" | "Low stock" | "Expiring soon" | "In stock";

/* ------------------------------------------------------------------ */
/* Patients                                                            */
/* ------------------------------------------------------------------ */

export type PatientStatus = "Pending payment" | "Active" | "Suspended";

export interface Hmo {
  provider: string;
  number: string;
}

export interface Patient {
  id: string;
  hospitalId: string;
  status: PatientStatus;
  name: string;
  sex: string;
  dob: ISODate;
  phone: string;
  email: string;
  address: string;
  nok?: NextOfKin | null;
  blood?: string;
  genotype?: string;
  allergies?: string[];
  /** Existing conditions, e.g. ["Hypertension"]. */
  conditions?: string[];
  /** Current medications, free text per entry. */
  medications?: string[];
  hmo?: Hmo | null;
  photo?: string;
  /** Money kept on account after a cancelled, already-paid service. */
  credit?: number;
  createdAt: ISODateTime;
  createdBy: ActorRef;
  registeredAt?: ISODateTime;
  registrationBillId?: string;
  suspendedReason?: string;
}

/* ------------------------------------------------------------------ */
/* Consultations                                                       */
/* ------------------------------------------------------------------ */

export type ConsultationStatus = "Awaiting payment" | "Waiting" | "In progress" | "Completed";

export interface Vitals {
  bp?: string;
  temp?: string | number;
  pulse?: string | number;
  weight?: string | number;
  [key: string]: string | number | undefined;
}

export interface PrescriptionInput {
  drugId: string;
  qty: number;
  dose: string;
  freq: string;
  duration: string;
}

export interface ConsultationDraft {
  rx: PrescriptionInput[];
  tests: string[];
  labNote: string;
  step: number;
  savedAt: ISODateTime;
}

export interface Amendment {
  at: ISODateTime;
  by: ActorRef;
  changes: FieldChange[];
}

/** The clinical fields a doctor writes. Changes after completion become amendments. */
export interface ClinicalNotes {
  vitals?: Vitals;
  complaint?: string;
  history?: string;
  exam?: string;
  diagnosis?: string;
  notes?: string;
  followUp?: string;
}

export interface Consultation extends ClinicalNotes {
  id: string;
  hospitalId: string;
  patientId: string;
  typeId: string;
  doctorId: string | null;
  status: ConsultationStatus;
  bookedAt: ISODateTime;
  bookedBy: ActorRef;
  queuedAt?: ISODateTime;
  startedAt?: ISODateTime;
  completedAt?: ISODateTime;
  billId?: string;
  vitals: Vitals;
  amendments: Amendment[];
  draft?: ConsultationDraft;
  outcome?: string[];
  pharmacyTaskId?: string;
  labTaskId?: string;
}

/* ------------------------------------------------------------------ */
/* Pharmacy                                                            */
/* ------------------------------------------------------------------ */

export type PharmacyTaskStatus =
  "Pending" | "Processing" | "Partially Fulfilled" | "Completed" | "Awaiting doctor" | "Cancelled";

export interface Substitution {
  drugId: string;
  name: string;
  reason: string;
  status: "Pending" | "Approved" | "Rejected";
  by: ActorRef;
  at: ISODateTime;
  decidedBy?: ActorRef;
  decidedAt?: ISODateTime;
}

export interface PrescriptionItem {
  drugId: string;
  name: string;
  dose: string;
  freq: string;
  duration: string;
  /** Prescribed quantity. Never changes. */
  qty: number;
  /** Quantity billed (may be lower if the patient already has some). */
  billQty: number;
  dispensed: number;
  sub: Substitution | null;
}

export interface Dispensing {
  at: ISODateTime;
  by: ActorRef;
  lines: { name: string; qty: number }[];
}

export interface Cancellation {
  by: ActorRef;
  at: ISODateTime;
  reason: string;
  resolution?: "refund" | "credit";
}

export interface PharmacyTask {
  id: string;
  hospitalId: string;
  patientId: string;
  consultationId: string;
  doctorId: string;
  status: PharmacyTaskStatus;
  createdAt: ISODateTime;
  completedAt?: ISODateTime;
  items: PrescriptionItem[];
  dispensings: Dispensing[];
  billId?: string;
  cancelled?: Cancellation;
}

/* ------------------------------------------------------------------ */
/* Laboratory                                                          */
/* ------------------------------------------------------------------ */

export type LabTaskStatus = "Pending" | "Processing" | "Completed" | "Cancelled";
export type ResultFlag = "Normal" | "High" | "Low" | "Abnormal" | "Critical";

export interface LabResult {
  value: string;
  flag: ResultFlag | string;
  comment?: string;
  file?: { name: string; size?: number; dataUrl?: string } | null;
  by: ActorRef;
  at: ISODateTime;
}

export interface LabTestOrder {
  testId: string;
  name: string;
  price: number;
  unit: string;
  range: string;
  status: "Pending" | "Done" | "Cancelled";
  result: LabResult | null;
  previous: (LabResult & { replacedAt: ISODateTime; replacedBy: ActorRef; reason: string })[];
  cancelled?: Cancellation;
}

export interface LabTask {
  id: string;
  hospitalId: string;
  patientId: string;
  consultationId: string;
  doctorId: string;
  status: LabTaskStatus;
  createdAt: ISODateTime;
  paidAt: ISODateTime | null;
  startedAt?: ISODateTime;
  startedBy?: ActorRef;
  completedAt?: ISODateTime;
  completedBy?: ActorRef;
  clinicalNote: string;
  tests: LabTestOrder[];
  billId?: string;
}

/* ------------------------------------------------------------------ */
/* Billing                                                             */
/* ------------------------------------------------------------------ */

export type BillService = "Registration" | "Consultation" | "Pharmacy" | "Laboratory";
export type BillStatus =
  "Cancelled" | "Refunded" | "Fully Paid" | "Partially Paid" | "Failed" | "Unpaid";

export interface BillLine {
  desc: string;
  qty: number;
  unit: number;
  amount: number;
  drugId?: string;
  testId?: string;
}

export interface BillAdjustment {
  at: ISODateTime;
  by: ActorRef;
  line: string;
  from: number | null;
  to: number;
  reason: string;
}

export interface RefundRequest {
  amount: number;
  reason: string;
  status: "Requested" | "Approved" | "Rejected";
  requestedBy: ActorRef;
  at: ISODateTime;
  decidedBy?: ActorRef;
  decidedAt?: ISODateTime;
  note?: string;
}

export interface Bill {
  id: string;
  hospitalId: string;
  patientId: string;
  service: BillService;
  ref: { type: "patient" | "consultation" | "pharmacy" | "lab"; id: string };
  lines: BillLine[];
  createdAt: ISODateTime;
  createdBy: ActorRef;
  adjustments: BillAdjustment[];
  cancelled: Cancellation | null;
  refund: RefundRequest | null;
}

export interface BillTotals {
  total: number;
  paid: number;
  refunded: number;
  net: number;
  balance: number;
  status: BillStatus;
  credit: number;
}

export type PaymentMethod = "Online" | "Cash" | "Bank transfer" | "POS";

export interface Transaction {
  id: string;
  billId: string;
  hospitalId: string;
  patientId: string;
  service: BillService;
  type: "Payment" | "Refund";
  amount: number;
  method: PaymentMethod;
  reference: string;
  status: "Successful" | "Failed";
  at: ISODateTime;
  recordedBy: ActorRef;
  /** T-Medical's commission on this transaction (negative on refunds). */
  platformFee: number;
}

/* ------------------------------------------------------------------ */
/* Roster                                                              */
/* ------------------------------------------------------------------ */

export interface Shift {
  /** "HH:mm". An end before the start means the shift ends the next day. */
  start: string;
  end: string;
}

export type ShiftBand = "M" | "A" | "N";

export interface ShiftInfo extends Shift {
  mins: number;
  hours: number;
  overnight: boolean;
  band: ShiftBand;
  bandLabel: string;
  label: string;
}

/** roster[hospitalId][YYYY-MM-DD][staffId] = shift */
export type Roster = Record<string, Record<ISODate, Record<string, Shift | string>>>;

export interface RosterWarning {
  type: "rest" | "gap";
  date: ISODate;
  staffId?: string;
  text: string;
}

/* ------------------------------------------------------------------ */
/* Notifications, email outbox and audit                               */
/* ------------------------------------------------------------------ */

export interface Notification {
  id: string;
  hospitalId: string | null;
  to: string;
  text: string;
  /** In-app link: a route path such as "/pharmacy/tasks/RX-00012". */
  link: string;
  at: ISODateTime;
  read: boolean;
  email: boolean;
}

export interface OutboxEmail {
  id: string;
  to: string;
  subject: string;
  at: ISODateTime;
}

export interface AuditEntry {
  id: string;
  at: ISODateTime;
  by: ActorRef;
  hospitalId: string | null;
  action: string;
  entity: string;
  entityId: string;
  patientId: string | null;
  changes: FieldChange[];
}

/* ------------------------------------------------------------------ */
/* Patient history                                                     */
/* ------------------------------------------------------------------ */

export type HistoryKind =
  "registration" | "consultation" | "prescription" | "dispensing" | "lab-request" | "lab-result";

export interface HistoryEvent {
  at: ISODateTime;
  kind: HistoryKind;
  title: string;
  by?: Partial<ActorRef>;
  ref?: Consultation | PharmacyTask | LabTask;
}

/* ------------------------------------------------------------------ */
/* Whole client state (demo store)                                     */
/* ------------------------------------------------------------------ */

export interface TMState {
  seq: Record<string, number>;
  session: Session | null;
  hospitals: Hospital[];
  superAdmins: SuperAdmin[];
  staff: Staff[];
  roles: Role[];
  fees: Record<string, Fees>;
  drugs: Drug[];
  patients: Patient[];
  consultations: Consultation[];
  pharmacyTasks: PharmacyTask[];
  labTasks: LabTask[];
  bills: Bill[];
  transactions: Transaction[];
  roster: Roster;
  notifications: Notification[];
  emails: OutboxEmail[];
  audit: AuditEntry[];
  platformRoles: PlatformRole[];
  platform: Platform;
}

/**
 * The signed-in person, resolved from the session. With the API, `perms` (and `hospital` for staff)
 * come from `GET /auth/me`; in the demo store they are derived from the role.
 */
export type Me =
  | (SuperAdmin & { kind: "super"; role: string; perms?: Partial<Record<PlatformArea, number>> })
  | (Staff & {
      kind: "staff";
      role: string;
      perms?: Partial<Record<ModuleKey, number>>;
      hospital?: { name: string; code: string; logo?: string };
    });
