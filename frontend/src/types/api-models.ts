/**
 * Response and request shapes of the T-Medical API (backend/docs/api-contract.md, v1.3).
 * Entities reuse `domain.ts`; this file adds what the API puts around them:
 * embedded refs (patient, doctor), derived totals, `can` flags, list rows and counts.
 *
 * Author: Adedara Samuel
 */
import type {
  AccountStatus,
  ActorRef,
  Bill,
  BillLine,
  BillService,
  BillStatus,
  BillTotals,
  Consultation,
  ConsultationDraft,
  Drug,
  HistoryEvent,
  Hmo,
  Hospital,
  HospitalAdminContact,
  HospitalStatus,
  LabResult,
  LabTask,
  LabTestDef,
  LabTestOrder,
  ModuleKey,
  NextOfKin,
  Patient,
  PaymentMethod,
  PharmacyTask,
  Platform,
  PlatformArea,
  PrescriptionInput,
  PrescriptionItem,
  Staff,
  StockStatus,
  SuperAdmin,
  Transaction,
  Vitals,
} from "./domain";

import type { PageResponse } from "./api";
export type { PageResponse as Page } from "./api";

/* ---------------- Shared refs (§2) ---------------- */

export interface PatientRef {
  id: string;
  name: string;
  sex: string;
  dob: string;
  age: number;
  phone: string;
  photo?: string;
  allergies: string[];
}

export interface StaffRef {
  id: string;
  name: string;
  title: string;
  photo?: string;
}

/** A link the server sends instead of a URL; map it with `refHref` (lib/api/refs.ts). */
export interface RecordRef {
  type:
    | "patient"
    | "consultation"
    | "pharmacyTask"
    | "labTask"
    | "bill"
    | "inventory"
    | "transactions"
    | "roster"
    | "staff";
  id?: string;
}

/* ---------------- Auth (§3) ---------------- */

export interface StaffMe extends Omit<Staff, "account"> {
  kind: "staff";
  role: string;
  perms: Partial<Record<ModuleKey, number>>;
  account: { status: AccountStatus; lastSignIn: string | null };
  hospital: { name: string; code: string; logo?: string };
}

export interface SuperMe extends SuperAdmin {
  kind: "super";
  role: string;
  perms: Partial<Record<PlatformArea, number>>;
}

export type ApiMe = StaffMe | SuperMe;

export interface LoginResult {
  accessToken: string;
  refreshToken: string;
  me: ApiMe;
}

/* ---------------- Patients (§5) ---------------- */

export interface ApiPatient extends Patient {
  age: number;
  lastVisitAt?: string;
}

export interface PatientRow {
  id: string;
  name: string;
  sex: string;
  dob: string;
  phone: string;
  photo?: string;
  status: Patient["status"];
  registrationBillId?: string;
  age: number;
  hmo: Hmo | null;
  lastVisitAt?: string;
  allergies: string[];
  registrationBalance: number;
}

export interface PatientInputBody {
  name?: string;
  sex?: string;
  dob?: string;
  phone?: string;
  email?: string;
  address?: string;
  photo?: string | null;
  blood?: string | null;
  genotype?: string | null;
  allergies?: string[];
  conditions?: string[];
  medications?: string[];
  hmo?: Hmo | null;
  nok?: Partial<NextOfKin> | null;
}

export interface PatientCan {
  edit: boolean;
  suspend: boolean;
  notes: boolean;
  prescriptions: boolean;
  lab: boolean;
  bills: boolean;
  activity: boolean;
  book: boolean;
}

export interface PatientDetail {
  patient: ApiPatient;
  can: PatientCan;
}

export type ApiHistoryEvent = Omit<HistoryEvent, "ref"> & { ref?: RecordRef };

/* ---------------- Bills and payments (§9) ---------------- */

export interface BillCan {
  pay: boolean;
  payOffline: boolean;
  requestRefund: boolean;
  decideRefund: boolean;
  cancel: boolean;
}

export interface ApiTransaction extends Omit<Transaction, "platformFee"> {
  patientName?: string;
  platformFee?: number;
}

export interface ApiBill extends Bill {
  patient: { id: string; name: string; photo?: string };
  totals: BillTotals;
  partialAllowed: boolean;
  transactions: ApiTransaction[];
  can: BillCan;
}

export interface BillRow {
  id: string;
  service: BillService;
  createdAt: string;
  patientId: string;
  patient: { id: string; name: string; photo?: string };
  totals: BillTotals;
  refundStatus?: "Requested" | "Approved" | "Rejected";
}

export interface Receipt {
  hospital: { name: string; address: string; phone: string; logo?: string };
  transactionId: string;
  billId: string;
  at: string;
  patient: { id: string; name: string };
  service: BillService;
  lines: BillLine[];
  amount: number;
  method: PaymentMethod;
  reference: string;
  balanceAfter: number;
  recordedBy: { name: string };
}

export interface PaymentResult {
  bill: ApiBill;
  transaction: ApiTransaction;
  receipt: Receipt;
}

export interface OnlineInit {
  reference: string;
  accessCode: string;
  publicKey: string;
  amount: number;
  email: string;
  label: string;
  merchant: string;
}

export interface BillFilters {
  q?: string;
  service?: BillService | "";
  status?: BillStatus | "Refund requested" | "";
  from?: string;
  to?: string;
  page?: number;
  size?: number;
}

export interface TransactionFilters {
  q?: string;
  billId?: string;
  method?: PaymentMethod | "";
  service?: BillService | "";
  type?: "Payment" | "Refund" | "";
  from?: string;
  to?: string;
  page?: number;
  size?: number;
}

/* ---------------- Consultations (§6) ---------------- */

export type ApiConsultationStatus = Consultation["status"] | "Cancelled";

export interface ApiConsultation extends Omit<Consultation, "status" | "draft"> {
  status: ApiConsultationStatus;
  patient: PatientRef;
  type: { id: string; name: string; fee: number };
  doctor: StaffRef | null;
  cancelledAt: string | null;
  bill?: BillTotals;
  draft?: ConsultationDraft;
  can: { start: boolean; continue: boolean; amend: boolean; pay: boolean };
}

export interface ConsultationRow {
  id: string;
  status: ApiConsultationStatus;
  bookedAt: string;
  queuedAt?: string;
  startedAt?: string;
  completedAt?: string;
  outcome?: string[];
  billId?: string;
  diagnosis?: string;
  patient: PatientRef;
  doctor: StaffRef | null;
  type: { id: string; name: string };
  balance: number;
  can: { start: boolean; continue: boolean; pay: boolean };
}

export type ConsultationView = "queue" | "awaiting-payment" | "completed-today" | "all";

export interface ConsultationCounts {
  queue: number;
  awaitingPayment: number;
  completedToday: number;
  resultsReady: { labTaskId: string; patient: { id: string; name: string } }[];
}

export interface ConsultationPatch {
  vitals?: Vitals;
  complaint?: string;
  history?: string;
  exam?: string;
  diagnosis?: string;
  notes?: string;
  followUp?: string;
  draft?: { rx: PrescriptionInput[]; tests: string[]; labNote: string; step: number };
}

export interface CompleteBody {
  notes: Omit<ConsultationPatch, "draft">;
  prescription: PrescriptionInput[];
  tests: string[];
  labNote?: string;
}

/* ---------------- Pharmacy (§7) ---------------- */

export interface ApiPrescriptionItem extends PrescriptionItem {
  stock: number;
  unit: string;
}

export interface ApiPharmacyTask extends Omit<PharmacyTask, "items" | "cancelled"> {
  patient: PatientRef;
  doctor: StaffRef;
  items: ApiPrescriptionItem[];
  bill: BillTotals;
  cancelled: { by: ActorRef; at: string; reason: string } | null;
  can: {
    adjust: boolean;
    substitute: boolean;
    decide: boolean;
    dispense: boolean;
    cancel: boolean;
  };
}

export interface PharmacyTaskRow {
  id: string;
  status: PharmacyTask["status"];
  createdAt: string;
  completedAt?: string;
  consultationId: string;
  billId?: string;
  patient: PatientRef;
  doctor: StaffRef;
  drugs: string[];
  billTotal: number;
  billStatus: BillStatus;
}

export type PharmacyView =
  "open" | "pending" | "ready" | "awaiting-doctor" | "completed-today" | "history";

export interface PharmacyCounts {
  open: number;
  pending: number;
  ready: number;
  awaitingDoctor: number;
  completedToday: number;
}

export type ApiDrug = Drug & { stockStatus: StockStatus };

export interface DrugSummary {
  total: number;
  lowStock: number;
  outOfStock: number;
  expiringSoon: number;
  expired: number;
  /** Stock on hand at today's prices, expired drugs left out (naira). */
  stockValue: number;
  categories: string[];
}

export interface DrugBody {
  name: string;
  category: string;
  unit: string;
  price: number;
  qty?: number;
  reorder: number;
  expiry: string;
}

/* ---------------- Staff (§11), roles (§13.4), shifts (§12), audit (§15) ---------------- */

export type StaffStatus = "Active" | "Suspended";

export interface ApiNextOfKin {
  name: string;
  relationship: string;
  phone: string;
  email: string;
  address: string;
}

export interface ApiStaff {
  id: string;
  hospitalId: string;
  name: string;
  title: string;
  roleId: string;
  role: { id: string; name: string };
  departments: string[];
  sex: string;
  licence: string;
  email: string;
  phone: string;
  employedAt: string;
  status: StaffStatus;
  account: { status: AccountStatus; lastSignIn: string | null };
  /** Left out when empty, and never on list rows. */
  dob?: string;
  address?: string;
  nok?: ApiNextOfKin;
  photo?: string;
  can: { edit: boolean; suspend: boolean };
}

/** POST /staff body; PATCH sends only the changed fields (`null` clears an optional one). */
export interface StaffBody {
  name?: string;
  title?: string;
  email?: string;
  phone?: string;
  sex?: string;
  dob?: string | null;
  employedAt?: string;
  licence?: string | null;
  address?: string | null;
  photo?: string | null;
  roleId?: string;
  nok?: ApiNextOfKin | null;
}

export interface ApiShift {
  start: string;
  end: string;
  band: "M" | "A" | "N";
  bandLabel: string;
  label: string;
  hours: number;
  overnight: boolean;
}

export interface StaffShifts {
  hoursThisWeek: number;
  upcoming14Days: number;
  days: { date: string; shift: ApiShift | null }[];
}

export type StaffWorkKind = "consultations" | "dispensings" | "labResults" | "registrations";

export interface StaffWorkRow {
  id: string;
  patient: PatientRef;
  at: string;
  status: string;
  diagnosis?: string;
  drugs?: string[];
  tests?: string[];
}

export interface StaffWork {
  kind: StaffWorkKind;
  title: string;
  /** `value` is a number, except "Collected today", which is money text. */
  stats: { label: string; value: number | string }[];
  rows: PageResponse<StaffWorkRow>;
}

/** AuditEntry as the API sends it (§15): `patientName` filled in, `patientId` left out when none. */
export interface ApiAuditEntry {
  id: string;
  at: string;
  by: { id: string; name: string; role: string };
  hospitalId: string | null;
  action: string;
  entity: string;
  entityId: string;
  patientId?: string;
  patientName?: string;
  hospitalName?: string;
  changes: { field: string; from: unknown; to: unknown }[];
}

export type PermLevels = Record<
  | "patients"
  | "consultation"
  | "pharmacy"
  | "laboratory"
  | "finance"
  | "staff"
  | "roster"
  | "settings",
  number
>;

export interface ApiRole {
  id: string;
  hospitalId: string;
  name: string;
  description: string;
  locked: boolean;
  perms: PermLevels;
  /** Only on the list. */
  staffCount?: number;
}
/* ---------------- Roster (§12) ---------------- */

export interface RosterWarning {
  type: "rest" | "gap";
  date: string;
  /** Only on `rest` warnings. */
  staffId?: string;
  text: string;
}

export interface RosterPreset {
  key: "M" | "A" | "N";
  label: string;
  time: string;
  start: string;
  end: string;
}

export interface RosterView {
  /** The Monday. */
  week: string;
  days: string[];
  /** Active staff only, sorted by name. */
  staff: { id: string; name: string; title: string; departments: string[]; photo?: string }[];
  /** Every day has an entry, `{}` when empty. */
  shifts: Record<string, Record<string, ApiShift>>;
  coverage: Record<string, Record<"M" | "A" | "N", number>>;
  warnings: RosterWarning[];
  presets: RosterPreset[];
  /** Only on the copy-week response. */
  copied?: number;
}

export type ShiftChange =
  | { date: string; staffId: string; start: string; end: string }
  | { date: string; staffId: string; remove: true };
/* ---------------- Hospital settings (§13) ---------------- */

/** GET/PATCH /settings/hospital: the hospital minus status, admins, dates and stats. */
export type HospitalSettings = Pick<
  Hospital,
  | "id"
  | "code"
  | "name"
  | "reg"
  | "type"
  | "address"
  | "city"
  | "state"
  | "phone"
  | "email"
  | "website"
  | "beds"
  | "logo"
  | "currency"
>;

export interface ApiConsultType {
  id: string;
  name: string;
  fee: number;
  description: string;
  archived: boolean;
}

export interface FeesSummary {
  registration: number;
  /** Archived types included, in price-list order; booking shows only active ones. */
  consultTypes: ApiConsultType[];
  labTestCount: number;
}

export interface ApiModuleDef {
  key: keyof PermLevels;
  label: string;
  levels: string[];
  checks: string[];
}

export interface RoleBody {
  name: string;
  description: string;
  perms: Partial<PermLevels>;
}

export interface SettingsUser {
  id: string;
  name: string;
  email: string;
  photo?: string;
  role: { id: string; name: string };
  account: { status: AccountStatus; lastSignIn: string | null };
}
/* ---------------- Dashboard (§4.1) ---------------- */

export type DashboardTileKey = "registered" | "queue" | "seen" | "dispense" | "lab" | "collected";

export interface DashboardTile {
  key: DashboardTileKey;
  label: string;
  value: number;
  sub: string;
  href: string;
  /** Only on the money tile: `value` is whole naira. */
  money?: boolean;
}

export interface DashboardAttention {
  tone: "violet" | "success" | "warning" | "danger";
  text: string;
  link: RecordRef;
}

export interface DashboardActivity {
  id: string;
  at: string;
  action: string;
  entity: string;
  entityId: string;
  by: { id: string; name: string; role: string };
  patient?: { id: string; name: string };
}

export interface DashboardDutyPerson {
  staff: StaffRef;
  start: string;
  end: string;
  label: string;
}

export interface Dashboard {
  greetingName: string;
  hospitalName: string;
  /** Only the parts the caller's role can see (§4.1). */
  tiles: DashboardTile[];
  /** Left out below consultation 1. At most 6 rows. */
  queue?: ConsultationRow[] | null;
  attention: DashboardAttention[];
  recentActivity: DashboardActivity[];
  onDuty: {
    count: number;
    bands: { band: "M" | "A" | "N"; label: string; people: DashboardDutyPerson[] }[];
  };
}
/* ---------------- Laboratory (§8) ---------------- */

/** A result file: `url` is a signed link (15 minutes, no token). Prefix it with the API host. */
export interface ApiLabFile {
  id: string;
  name: string;
  size: number;
  contentType: string;
  url: string;
}

export type ApiLabResult = Omit<LabResult, "file"> & { file: ApiLabFile | null };

export interface ApiLabTest extends Omit<LabTestOrder, "result" | "previous"> {
  result: ApiLabResult | null;
  previous: (ApiLabResult & { replacedAt: string; replacedBy: ActorRef; reason: string })[];
}

export interface ApiLabTask extends Omit<LabTask, "tests"> {
  patient: PatientRef;
  doctor: StaffRef;
  readyToStart: boolean;
  cancelledAt?: string;
  tests: ApiLabTest[];
  bill: BillTotals;
  can: { start: boolean; enterResults: boolean; cancelTests: boolean; complete: boolean };
}

export interface LabTaskRow {
  id: string;
  status: LabTask["status"];
  createdAt: string;
  paidAt: string | null;
  completedAt?: string;
  consultationId: string;
  billId?: string;
  readyToStart: boolean;
  patient: PatientRef;
  doctor: StaffRef;
  tests: string[];
  billTotal: number;
  billStatus: BillStatus;
}

export type LabView = "pending" | "processing" | "completed-today" | "history";

export interface LabCounts {
  pending: number;
  readyToStart: number;
  processing: number;
  completedToday: number;
  history: number;
}

export type ResultFlagValue = "Normal" | "High" | "Low" | "Abnormal" | "Critical";

/** PUT /lab/tasks/{id}/tests/{i}/result. `file`: a new upload, the kept file's id, or null. */
export interface LabResultBody {
  value: string;
  flag: ResultFlagValue;
  comment?: string;
  file?: { name: string; dataUrl: string } | { id: string } | null;
  reason?: string;
}

export type ApiLabTestDef = LabTestDef;
/* ---------------- Platform hospitals (§16.2) ---------------- */

export interface ApiHospitalAdmin extends HospitalAdminContact {
  accountStatus?: AccountStatus;
}

export interface ApiHospital extends Omit<Hospital, "admins"> {
  admins: ApiHospitalAdmin[];
  stats?: {
    staff: number;
    patients?: number;
    consultationsCompleted?: number;
    collectedThisMonth?: number;
    commissionThisMonth?: number;
  };
}

export interface HospitalBody {
  name?: string;
  code?: string;
  type?: string;
  reg?: string;
  beds?: number;
  email?: string;
  phone?: string;
  website?: string;
  address?: string;
  city?: string;
  state?: string;
  currency?: string;
  logo?: string;
  admins?: HospitalAdminContact[];
}

/* ---------------- Platform: Super Admin (§16) ---------------- */

/** §16.1 */
export interface PlatformDashboard {
  hospitals: {
    registered: number;
    active: number;
    pending: number;
    suspended: number;
    activePercent: number;
  };
  pendingActivation: { id: string; name: string }[];
  patients: { total: number; registeredToday: number };
  revenueThisMonth: number;
  commissionText: string;
  revenuePeriod: "month" | "year" | "all";
  revenueByHospital: { hospitalId: string; name: string; code: string; value: number }[];
  topHospitals: ApiHospital[];
}

/** §16.3 */
export interface HospitalOverview {
  details: {
    patients: number;
    activeStaff: number;
    consultationsCompleted: number;
    collectedThisMonth: number;
  };
  patients: { total: number; active: number; pendingPayment: number; suspended: number };
  staff: { total: number; activeAccounts: number; doctors: number; invitedOrDisabled: number };
  transactions: {
    collectedThisMonth: number;
    collectedAllTime: number;
    commissionThisMonth: number;
    refundsThisMonth: number;
    commissionText: string;
  };
  activity: {
    eventsThisMonth: number;
    lastActivityAt: string | null;
    peopleActiveThisMonth: number;
    recordViewsByTMedical: number;
  };
}

export interface PlatformPatientRow {
  id: string;
  name: string;
  photo?: string;
  sex: string;
  age: number;
  phone: string;
  registeredAt: string;
  status: "Active" | "Pending payment" | "Suspended";
}

export interface PlatformStaffRow {
  id: string;
  name: string;
  email: string;
  photo?: string;
  title: string;
  role: { id: string; name: string };
  departments: string[];
  account: { status: AccountStatus; lastSignIn: string | null };
}

export type PlatformAuditEntry = ApiAuditEntry & { hospitalName?: string; patientName?: string };

/** §16.4: the read-only record. Every `can` flag on the popups is false. */
export interface PlatformPatientRecord {
  patient: ApiPatient;
  hospital: { id: string; name: string; code: string };
  history: ApiHistoryEvent[];
  consultations: ConsultationRow[];
  prescriptions: PharmacyTaskRow[];
  labRequests: LabTaskRow[];
  bills: BillRow[];
}

/** §16.5 */
export interface PlatformFinance {
  commissionLong: string;
  kpis: { month: number; year: number; allTime: number; hospitalCollectionsThisMonth: number };
  byHospital: {
    hospital: { id: string; name: string; code: string; logo?: string; status: HospitalStatus };
    collectedThisMonth: number;
    month: number;
    year: number;
    allTime: number;
  }[];
  topThisYear: { hospitalId: string; code: string; name: string; value: number }[];
}

export type FinanceGranularity = "daily" | "weekly" | "monthly";

export interface PlatformSeries {
  granularity: FinanceGranularity;
  points: { label: string; tip: string; from: string; to: string; value: number }[];
}

/** §16.6 */
export type PlatformSettings = Required<Platform>;
export type PlatformSettingsPatch = Partial<Omit<Platform, "commission">>;

/** §16.7 */
export interface ApiSuperAdmin {
  id: string;
  name: string;
  email: string;
  phone: string;
  role: { id: string; name: string; locked: boolean };
  status: AccountStatus;
  lastSignIn?: string;
  createdAt: string;
}

export interface PlatformUserBody {
  name?: string;
  email?: string;
  phone?: string;
  roleId?: string;
}

/** §16.8 */
export interface ApiPlatformRole {
  id: string;
  name: string;
  description: string;
  locked: boolean;
  perms: Record<PlatformArea, number>;
  userCount?: number;
}

export interface PlatformAuditFilters {
  q?: string;
  where?: string;
  kind?: "super" | "views" | "";
  from?: string;
  to?: string;
  page?: number;
  size?: number;
}

/* ---------------- Finance reports (§10) ---------------- */

export type FinancePeriod = "today" | "week" | "month" | "year" | "custom";

export interface FinanceSummary {
  from: string;
  to: string;
  kpis: {
    collected: { amount: number; count: number };
    online: { amount: number; percent: number };
    offline: { amount: number };
    refunded: { amount: number; count: number };
    outstanding: { amount: number; bills: number };
  };
  byService: { service: BillService; amount: number }[];
  recent: ApiTransaction[];
  /** Only for finance ≥ 3. */
  refundsAwaiting?: { billId: string; amount: number; patientId: string; patientName: string }[];
}

/** §10.2: same shape as the platform series (§16.5). */
export type FinanceSeries = PlatformSeries;

/* ---------------- Notifications (§14) ---------------- */

export type NotificationType = "consult" | "pharmacy" | "lab" | "bill" | "roster" | "other";

export interface ApiNotification {
  id: string;
  type: NotificationType;
  text: string;
  link?: RecordRef;
  at: string;
  read: boolean;
  email: boolean;
}

export interface NotificationPage extends PageResponse<ApiNotification> {
  unread: number;
  types: NotificationType[];
}

export interface NotificationFilters {
  show?: "all" | "unread";
  type?: NotificationType | "";
  page?: number;
  size?: number;
}
