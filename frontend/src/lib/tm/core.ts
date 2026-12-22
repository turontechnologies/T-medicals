/**
 * T-Medical core: state, permissions and every business rule.
 *
 * Screens never change state directly: they call the actions here, so the
 * payment gates, audit trail and notifications apply everywhere.
 *
 * TODAY this runs fully in the browser against a seeded demo dataset that is
 * kept in sessionStorage (one tab = one sandbox). WHEN THE BACKEND IS READY,
 * each action below maps 1:1 to an endpoint listed in docs/api-contract.md.
 * The rules enforced here (payment before service, separate bills and
 * transactions, amendments instead of overwrites, audit on every change) MUST
 * also be enforced on the server: the browser is never trusted.
 *
 * Author: Adedara Samuel
 */
import { routes } from "@/config/routes";
import type {
  ActorRef,
  Bill,
  BillLine,
  BillService,
  BillTotals,
  ClinicalNotes,
  Consultation,
  ConsultType,
  Drug,
  Fees,
  FieldChange,
  HistoryEvent,
  Hospital,
  HospitalStatus,
  LabResult,
  LabTask,
  LabTestDef,
  Me,
  ModuleDef,
  ModuleKey,
  Notification,
  Patient,
  PaymentMethod,
  PharmacyTask,
  PharmacyTaskStatus,
  Platform,
  PlatformArea,
  PlatformRole,
  PrescriptionInput,
  Role,
  Roster,
  RosterWarning,
  Session,
  Shift,
  ShiftBand,
  ShiftInfo,
  Staff,
  StockStatus,
  SuperAdmin,
  TMState,
  Transaction,
  AccountStatus,
  LabTaskStatus,
} from "@/types/domain";

const KEY = "tmed-demo-v5";

/* ------------------------------------------------------------------ */
/* State + subscription (for React's useSyncExternalStore)             */
/* ------------------------------------------------------------------ */

let state: TMState | null = null;
let clock: string | null = null; // seeding sets a fake "now"
let actorOverride: Session | null = null; // used while seeding
let version = 0;
const listeners = new Set<() => void>();

export const now = (): Date => (clock ? new Date(clock) : new Date());
export const iso = (): string => now().toISOString();
/** Local calendar day as YYYY-MM-DD. */
export const day = (d?: Date | string | number): string => {
  const x = new Date(d ?? now());
  return `${x.getFullYear()}-${String(x.getMonth() + 1).padStart(2, "0")}-${String(x.getDate()).padStart(2, "0")}`;
};
export const sum = <T>(a: T[], f: (x: T) => number): number => a.reduce((s, x) => s + f(x), 0);
const pad = (n: number, w: number) => String(n).padStart(w, "0");

function S(): TMState {
  if (!state) throw new Error("T-Medical store is not initialised.");
  return state;
}

function persist(): void {
  if (!clock && typeof window !== "undefined") {
    try {
      sessionStorage.setItem(KEY, JSON.stringify(state));
    } catch {
      /* storage full or unavailable: keep working in memory */
    }
  }
}
/** Persist the state and tell subscribed screens to re-render. Every action ends with save(). */
export function save(): void {
  version++;
  persist();
  listeners.forEach((l) => l());
}
function load(): TMState | null {
  try {
    const raw = sessionStorage.getItem(KEY);
    return raw ? (JSON.parse(raw) as TMState) : null;
  } catch {
    return null;
  }
}

export const subscribe = (fn: () => void) => {
  listeners.add(fn);
  return () => {
    listeners.delete(fn);
  };
};
export const getVersion = () => version;
export const isReady = () => state !== null;
export const getState = () => S();

export function nextId(prefix: string, width = 5): string {
  const s = S();
  s.seq[prefix] = (s.seq[prefix] || 0) + 1;
  return `${prefix}-${pad(s.seq[prefix], width)}`;
}

/* ------------------------------------------------------------------ */
/* Who is signed in                                                    */
/* ------------------------------------------------------------------ */

export const session = () => S().session;

/**
 * API mode: the signed-in person from GET /auth/me (with server-side `perms`).
 * When set, it replaces the demo session everywhere (menus, Screen gates, can()).
 */
let remoteMe: Me | null = null;
export function setRemoteMe(m: Me | null) {
  remoteMe = m;
  version++;
  listeners.forEach((l) => l());
}

export function me(): Me | null {
  if (remoteMe) return remoteMe;
  const s = actorOverride || S().session;
  if (!s) return null;
  if (s.kind === "super") {
    const u = S().superAdmins.find((x) => x.id === s.id);
    if (!u) return null;
    return { ...u, kind: "super", role: u.roleId ? platformRole(u.roleId).name : "Super Admin" };
  }
  const st = S().staff.find((x) => x.id === s.id);
  return st ? { ...st, kind: "staff", role: roleOf(st).name } : null;
}
export const hospitalId = (): string | null => {
  const m = me();
  return m && m.kind === "staff" ? m.hospitalId : null;
};
const H = (): string => hospitalId() ?? "";
const actorRef = (): ActorRef => {
  const m = me();
  return m ? { id: m.id, name: m.name, role: m.role } : { id: "system", name: "System", role: "" };
};

/* ------------------------------------------------------------------ */
/* Permissions                                                         */
/* ------------------------------------------------------------------ */

export const MODULES: ModuleDef[] = [
  {
    key: "patients",
    label: "Patients",
    levels: ["No access", "View patients", "Register & book", "Edit patient records"],
    checks: ["Can view patients", "Register patients and book visits", "Edit patient records"],
  },
  {
    key: "consultation",
    label: "Consultation",
    levels: ["No access", "View queue", "Book & manage queue", "Conduct consultations"],
    checks: [
      "Can view the consultation queue",
      "Book and manage the queue",
      "Conduct consultations",
    ],
  },
  {
    key: "pharmacy",
    label: "Pharmacy",
    levels: ["No access", "View", "Process & dispense", "Manage stock & prices"],
    checks: ["Can view pharmacy", "Process and dispense prescriptions", "Manage stock and prices"],
  },
  {
    key: "laboratory",
    label: "Laboratory",
    levels: ["No access", "View", "Process & enter results", "Manage tests"],
    checks: ["Can view laboratory", "Process tests and enter results", "Manage tests and prices"],
  },
  {
    key: "finance",
    label: "Finance",
    levels: ["No access", "View", "Record payments", "Approve refunds & adjust bills"],
    checks: ["Can view finance", "Record payments", "Approve refunds and adjust bills"],
  },
  {
    key: "staff",
    label: "Staff Records",
    levels: ["No access", "View", "Add & edit staff", "Manage staff"],
    checks: ["Can view staff records", "Add and edit staff", "Manage staff"],
  },
  {
    key: "roster",
    label: "Roster",
    levels: ["No access", "View", "Edit shifts", "Manage roster"],
    checks: ["Can view the roster", "Edit shifts", "Manage the roster"],
  },
  {
    key: "settings",
    label: "Settings",
    levels: ["No access", "View", "Edit details & fees", "Manage users & roles"],
    checks: ["Can view settings", "Edit hospital details and fees", "Manage users and roles"],
  },
];

export const roleOf = (st: Pick<Staff, "roleId">): Role =>
  S().roles.find((r) => r.id === st.roleId) ||
  ({ id: "", hospitalId: "", name: "No role", perms: {} } as Role);

export function level(module: ModuleKey): number {
  const m = me();
  if (!m || m.kind === "super") return 0;
  if (m.perms) return m.perms[module] || 0; // from the server
  return roleOf(m).perms[module] || 0;
}
/** A Super Admin's level in a platform area (0 for staff). Demo admins have full access. */
export function areaLevel(area: PlatformArea): number {
  const m = me();
  if (!m || m.kind !== "super") return 0;
  if (m.perms) return m.perms[area] || 0;
  return 3;
}
export const can = (module: ModuleKey, lvl = 1) => level(module) >= lvl;
function requireLevel(module: ModuleKey, lvl: number, what: string) {
  if (!can(module, lvl))
    throw new Error(`Your role can’t ${what}. Ask your hospital admin for access.`);
}

/* ------------------------------------------------------------------ */
/* Audit + notifications                                               */
/* ------------------------------------------------------------------ */

interface AuditOpts {
  patientId?: string | null;
  changes?: FieldChange[];
  hospital?: string | null;
}
export function audit(action: string, entity: string, entityId: string, opts: AuditOpts = {}) {
  const { patientId = null, changes = [], hospital = hospitalId() } = opts;
  S().audit.unshift({
    id: nextId("AU", 6),
    at: iso(),
    by: actorRef(),
    hospitalId: hospital,
    action,
    entity,
    entityId,
    patientId,
    changes,
  });
}

/** to: staff ids, or { module, level } = everyone active in the hospital with that access. */
export function notify(
  hospital: string,
  to: string[] | { module: ModuleKey; level: number },
  text: string,
  link: string,
  { email = false } = {},
) {
  const s = S();
  const ids = Array.isArray(to)
    ? to
    : s.staff
        .filter(
          (x) =>
            x.hospitalId === hospital &&
            x.status === "Active" &&
            (roleOf(x).perms[to.module] || 0) >= to.level,
        )
        .map((x) => x.id);
  ids.forEach((id) => {
    s.notifications.unshift({
      id: nextId("NT", 6),
      hospitalId: hospital,
      to: id,
      text,
      link,
      at: iso(),
      read: false,
      email,
    });
    if (email) {
      const st = s.staff.find((x) => x.id === id);
      s.emails.unshift({ id: nextId("EM", 6), to: st ? st.email : id, subject: text, at: iso() });
    }
  });
}

/* ------------------------------------------------------------------ */
/* Lookups                                                             */
/* ------------------------------------------------------------------ */

export const byHosp = <T extends { hospitalId: string | null }>(arr: T[], h: string | null = H()) =>
  arr.filter((x) => x.hospitalId === h);
export const hospital = (id: string | null = H()) =>
  S().hospitals.find((h) => h.id === id) as Hospital;
export const patient = (id: string) => S().patients.find((p) => p.id === id) as Patient;
export const staffMember = (id: string) => S().staff.find((s) => s.id === id) as Staff;
export const bill = (id: string) => S().bills.find((b) => b.id === id) as Bill;
export const consultation = (id: string) =>
  S().consultations.find((c) => c.id === id) as Consultation;
export const pharmTask = (id: string) => S().pharmacyTasks.find((t) => t.id === id) as PharmacyTask;
export const labTask = (id: string) => S().labTasks.find((t) => t.id === id) as LabTask;
export const drug = (id: string) => S().drugs.find((d) => d.id === id) as Drug;
export const fees = (h: string = H()) => S().fees[h] as Fees;
export const labTest = (id: string, h: string = H()) =>
  fees(h).labTests.find((t) => t.id === id) as LabTestDef;
export const consultType = (id: string, h: string = H()) =>
  (fees(h)?.consultTypes.find((t) => t.id === id) ?? { id, name: id, fee: 0 }) as ConsultType;
export const age = (dob: string) => {
  const b = new Date(dob);
  const n = now();
  let a = n.getFullYear() - b.getFullYear();
  if (n.getMonth() < b.getMonth() || (n.getMonth() === b.getMonth() && n.getDate() < b.getDate()))
    a--;
  return a;
};

/* ------------------------------------------------------------------ */
/* Bills and transactions                                              */
/* ------------------------------------------------------------------ */

/** Pharmacy and Laboratory bills may be paid in parts; Registration and Consultation must be paid in full. */
export const PARTIAL_OK: Record<BillService, boolean> = {
  Pharmacy: true,
  Laboratory: true,
  Registration: false,
  Consultation: false,
};
export const METHODS: PaymentMethod[] = ["Online", "Cash", "Bank transfer", "POS"];

export const txFor = (billId: string) => S().transactions.filter((t) => t.billId === billId);

/** Derived money figures and status of a bill. Status is never stored: always computed. */
export function totals(b: Bill): BillTotals {
  const total = sum(b.lines, (l) => l.amount);
  const tx = txFor(b.id).filter((t) => t.status === "Successful");
  const paid = sum(
    tx.filter((t) => t.type === "Payment"),
    (t) => t.amount,
  );
  const refunded = sum(
    tx.filter((t) => t.type === "Refund"),
    (t) => t.amount,
  );
  const net = paid - refunded;
  const balance = Math.max(0, total - net);
  let status: BillTotals["status"];
  if (b.cancelled) status = "Cancelled";
  else if (refunded && refunded >= paid && paid > 0) status = "Refunded";
  else if (total > 0 && net >= total) status = "Fully Paid";
  else if (total === 0 && !net) status = "Fully Paid";
  else if (net > 0) status = "Partially Paid";
  else if (txFor(b.id).some((t) => t.status === "Failed")) status = "Failed";
  else status = "Unpaid";
  return { total, paid, refunded, net, balance, status, credit: Math.max(0, net - total) };
}
export const isPaid = (billId?: string) => {
  const b = billId ? bill(billId) : undefined;
  return !!b && totals(b).status === "Fully Paid";
};

export function createBill(
  service: BillService,
  patientId: string,
  ref: Bill["ref"],
  lines: Omit<BillLine, "amount">[],
): Bill {
  const b: Bill = {
    id: nextId("BL"),
    hospitalId: patient(patientId).hospitalId,
    patientId,
    service,
    ref,
    lines: lines.map((l) => ({ ...l, amount: Math.round(l.qty * l.unit) })),
    createdAt: iso(),
    createdBy: actorRef(),
    adjustments: [],
    cancelled: null,
    refund: null,
  };
  S().bills.unshift(b);
  audit("Bill created", "Bill", b.id, {
    patientId,
    changes: [{ field: "Amount", from: null, to: totals(b).total }],
    hospital: b.hospitalId,
  });
  return b;
}
function setBillLine(b: Bill, index: number, qty: number, reason: string) {
  const l = b.lines[index];
  const before = l.amount;
  l.qty = qty;
  l.amount = Math.round(qty * l.unit);
  b.adjustments.push({
    at: iso(),
    by: actorRef(),
    line: l.desc,
    from: before,
    to: l.amount,
    reason,
  });
  audit("Bill adjusted", "Bill", b.id, {
    patientId: b.patientId,
    changes: [{ field: l.desc, from: before, to: l.amount }],
  });
}

/** What happens to the linked service once a bill is fully paid. */
function onPaid(b: Bill) {
  if (b.service === "Registration") {
    const p = patient(b.patientId);
    if (p.status !== "Active") {
      p.status = "Active";
      p.registeredAt = iso();
      audit("Registration completed", "Patient", p.id, { patientId: p.id });
    }
  }
  if (b.service === "Consultation") {
    const c = consultation(b.ref.id);
    if (c && c.status === "Awaiting payment") {
      c.status = "Waiting";
      c.queuedAt = iso();
      audit("Entered consultation queue", "Consultation", c.id, { patientId: c.patientId });
      const p = patient(c.patientId);
      notify(
        c.hospitalId,
        c.doctorId ? [c.doctorId] : { module: "consultation", level: 3 },
        `${p.name} is in the consultation queue`,
        routes.consult(c.id),
      );
    }
  }
  if (b.service === "Pharmacy") {
    const t = pharmTask(b.ref.id);
    if (t && t.status === "Pending") {
      t.status = "Processing";
      notify(
        t.hospitalId,
        { module: "pharmacy", level: 2 },
        `Prescription ${t.id} is paid and ready to dispense`,
        routes.pharmacyTask(t.id),
      );
    }
  }
  if (b.service === "Laboratory") {
    const t = labTask(b.ref.id);
    if (t && !t.paidAt) {
      t.paidAt = iso();
      notify(
        t.hospitalId,
        { module: "laboratory", level: 2 },
        `Lab request ${t.id} is paid and ready to start`,
        routes.labTask(t.id),
      );
    }
  }
}

/**
 * T-Medical's commission on a hospital transaction, fixed at the time it happens.
 * Percentage: a share of each payment (reversed on refunds), optionally capped.
 * Fixed fee: a flat amount per payment.
 */
export function platformFee(
  amount: number,
  type: "Payment" | "Refund" = "Payment",
  method = "",
): number {
  const cm = S().platform?.commission || {
    type: "percent",
    rate: 0,
    cap: 0,
    fixed: 0,
    appliesTo: "All hospital payments",
    settlement: "Weekly",
  };
  if (cm.appliesTo === "Online payments only" && method !== "Online") return 0;
  if (cm.type === "fixed") return type === "Payment" ? Math.min(amount, cm.fixed || 0) : 0;
  let f = Math.round((amount * (cm.rate || 0)) / 100);
  if (cm.cap) f = Math.min(f, cm.cap);
  return type === "Refund" ? -f : f;
}

/** Record a payment. Registration and Consultation must be paid in full. */
export function recordPayment(
  billId: string,
  {
    amount,
    method,
    reference = "",
    verified = false,
  }: { amount: number; method: PaymentMethod; reference?: string; verified?: boolean },
): Transaction {
  const b = bill(billId);
  if (method !== "Online") requireLevel("finance", 2, "record payments");
  const t = totals(b);
  if (b.cancelled) throw new Error("This bill was cancelled.");
  if (t.balance <= 0) throw new Error("This bill is already paid.");
  amount = Math.round(amount);
  if (!(amount > 0)) throw new Error("Enter the amount received.");
  if (amount > t.balance)
    throw new Error(`That’s more than the ₦${t.balance.toLocaleString("en-NG")} still owed.`);
  if (!PARTIAL_OK[b.service] && amount < t.balance)
    throw new Error(`${b.service} bills must be paid in full.`);
  if (method === "Online" && !verified)
    throw new Error("Online payments are only recorded after the provider confirms them.");
  const tx: Transaction = {
    id: nextId("TX"),
    billId,
    hospitalId: b.hospitalId,
    patientId: b.patientId,
    service: b.service,
    type: "Payment",
    amount,
    method,
    reference,
    status: "Successful",
    at: iso(),
    recordedBy:
      method === "Online" ? { id: "online", name: "Online (verified)", role: "" } : actorRef(),
    platformFee: platformFee(amount, "Payment", method),
  };
  S().transactions.unshift(tx);
  audit("Payment recorded", "Bill", billId, {
    patientId: b.patientId,
    changes: [{ field: `${method} payment`, from: null, to: amount }],
  });
  if (totals(b).status === "Fully Paid") onPaid(b);
  save();
  return tx;
}

export function requestRefund(billId: string, amount: number, reason: string) {
  requireLevel("finance", 2, "request refunds");
  const b = bill(billId);
  const t = totals(b);
  if (amount > t.net) throw new Error(`You can refund at most ₦${t.net.toLocaleString("en-NG")}.`);
  b.refund = { amount, reason, status: "Requested", requestedBy: actorRef(), at: iso() };
  audit("Refund requested", "Bill", billId, {
    patientId: b.patientId,
    changes: [{ field: "Refund", from: null, to: amount }],
  });
  notify(
    b.hospitalId,
    { module: "finance", level: 3 },
    `Refund of ₦${amount.toLocaleString("en-NG")} on ${b.id} needs approval`,
    routes.bill(b.id),
  );
  save();
}
export function decideRefund(billId: string, approve: boolean, note = "") {
  requireLevel("finance", 3, "approve refunds");
  const b = bill(billId);
  if (!b.refund || b.refund.status !== "Requested") return;
  b.refund.status = approve ? "Approved" : "Rejected";
  b.refund.decidedBy = actorRef();
  b.refund.decidedAt = iso();
  b.refund.note = note;
  if (approve)
    S().transactions.unshift({
      id: nextId("TX"),
      billId,
      hospitalId: b.hospitalId,
      patientId: b.patientId,
      service: b.service,
      type: "Refund",
      amount: b.refund.amount,
      method: "Cash",
      reference: "",
      status: "Successful",
      at: iso(),
      recordedBy: actorRef(),
      platformFee: platformFee(b.refund.amount, "Refund", "Cash"),
    });
  audit(approve ? "Refund approved" : "Refund rejected", "Bill", billId, {
    patientId: b.patientId,
  });
  save();
}
export function cancelBill(billId: string, reason: string) {
  requireLevel("finance", 3, "cancel bills");
  const b = bill(billId);
  if (totals(b).net > 0)
    throw new Error("This bill has payments. Refund them instead of cancelling.");
  b.cancelled = { by: actorRef(), at: iso(), reason };
  audit("Bill cancelled", "Bill", billId, {
    patientId: b.patientId,
    changes: [{ field: "Reason", from: null, to: reason }],
  });
  save();
}

/* ------------------------------------------------------------------ */
/* Patients                                                            */
/* ------------------------------------------------------------------ */

export type PatientInput = Pick<Patient, "name" | "sex" | "dob" | "phone" | "email" | "address"> &
  Partial<
    Pick<
      Patient,
      "nok" | "blood" | "genotype" | "allergies" | "conditions" | "medications" | "hmo" | "photo"
    >
  >;

export function registerPatient(data: PatientInput): Patient {
  requireLevel("patients", 2, "register patients");
  const h = hospital();
  const s = S();
  s.seq["P-" + h.id] = (s.seq["P-" + h.id] || 0) + 1;
  const id = `${h.code}-${pad(s.seq["P-" + h.id], 6)}`;
  const p: Patient = {
    id,
    hospitalId: h.id,
    status: "Pending payment",
    createdAt: iso(),
    createdBy: actorRef(),
    ...data,
  };
  s.patients.unshift(p);
  audit("Patient created", "Patient", id, { patientId: id });
  const b = createBill("Registration", id, { type: "patient", id }, [
    { desc: "Patient registration", qty: 1, unit: fees().registration },
  ]);
  p.registrationBillId = b.id;
  save();
  return p;
}
export function updatePatient(id: string, data: Partial<Patient>) {
  requireLevel("patients", 3, "edit patient records");
  const p = patient(id) as unknown as Record<string, unknown>;
  const d = data as Record<string, unknown>;
  const changes: FieldChange[] = Object.keys(d)
    .filter((k) => JSON.stringify(p[k] ?? null) !== JSON.stringify(d[k] ?? null))
    .map((k) =>
      k === "photo"
        ? { field: "Photo", from: null, to: d[k] ? "updated" : "removed" }
        : { field: k, from: p[k], to: d[k] },
    );
  Object.assign(p, data);
  if (changes.length) audit("Patient details updated", "Patient", id, { patientId: id, changes });
  save();
}
/** A T-Medical admin opening a patient record is always logged. */
export function logPatientView(patientId: string) {
  const m = me();
  if (m && m.kind === "super") {
    audit("Viewed patient record (Super Admin)", "Patient", patientId, {
      patientId,
      hospital: patient(patientId).hospitalId,
    });
    save();
  }
}

/* ------------------------------------------------------------------ */
/* Consultations                                                       */
/* ------------------------------------------------------------------ */

export function bookConsultation(
  patientId: string,
  typeId: string,
  doctorId: string | null = null,
): Consultation {
  if (!can("consultation", 2) && !can("patients", 2))
    requireLevel("consultation", 2, "book consultations");
  const p = patient(patientId);
  if (p.status !== "Active") throw new Error("Finish this patient’s registration payment first.");
  const t = consultType(typeId, p.hospitalId);
  const c: Consultation = {
    id: nextId("CN"),
    hospitalId: p.hospitalId,
    patientId,
    typeId,
    doctorId,
    status: "Awaiting payment",
    bookedAt: iso(),
    bookedBy: actorRef(),
    vitals: {},
    amendments: [],
  };
  S().consultations.unshift(c);
  const b = createBill("Consultation", patientId, { type: "consultation", id: c.id }, [
    { desc: `${t.name} consultation`, qty: 1, unit: t.fee },
  ]);
  c.billId = b.id;
  audit("Consultation booked", "Consultation", c.id, { patientId });
  save();
  return c;
}
export function startConsultation(id: string) {
  requireLevel("consultation", 3, "conduct consultations");
  const c = consultation(id);
  if (c.status === "Awaiting payment")
    throw new Error("This consultation isn’t paid yet, so it can’t start.");
  if (c.status === "Waiting") {
    c.status = "In progress";
    c.startedAt = iso();
    c.doctorId = me()!.id;
    audit("Consultation started", "Consultation", id, { patientId: c.patientId });
  }
  save();
}

const CLINICAL = [
  "vitals",
  "complaint",
  "history",
  "exam",
  "diagnosis",
  "notes",
  "followUp",
] as const;
type ClinicalKey = (typeof CLINICAL)[number];

export interface ConsultSaveInput extends ClinicalNotes {
  orders?: { rx?: PrescriptionInput[]; tests?: string[]; labNote?: string; step?: number };
}

export function saveConsultation(id: string, data: ConsultSaveInput) {
  requireLevel("consultation", 3, "write consultation notes");
  const c = consultation(id);
  const cr = c as unknown as Record<ClinicalKey, unknown>;
  if (c.status === "Completed") {
    // Completed notes are never overwritten: changes become a signed amendment
    const changes = CLINICAL.filter(
      (k) => data[k] !== undefined && JSON.stringify(cr[k]) !== JSON.stringify(data[k]),
    ).map((k) => ({
      field: k,
      from: cr[k],
      to: data[k],
    }));
    if (!changes.length) return;
    c.amendments.push({ at: iso(), by: actorRef(), changes });
    changes.forEach((ch) => (cr[ch.field] = ch.to));
    audit("Consultation amended", "Consultation", id, { patientId: c.patientId, changes });
  } else {
    CLINICAL.forEach((k) => {
      if (data[k] !== undefined) cr[k] = data[k];
    });
    // an unfinished consultation also keeps its draft orders and where the doctor left off
    if (data.orders)
      c.draft = {
        rx: data.orders.rx || [],
        tests: data.orders.tests || [],
        labNote: data.orders.labNote || "",
        step: data.orders.step || 0,
        savedAt: iso(),
      };
  }
  save();
}
/** Doctors see their own consultations and unassigned ones; admins and front desk see all. */
export function seesAllConsults(): boolean {
  const m = me();
  if (!m || m.kind !== "staff") return false;
  const r = roleOf(m);
  return !!r.locked || (r.perms.consultation || 0) < 3 || (r.perms.settings || 0) >= 3;
}
export function consultVisible(c: Consultation): boolean {
  const m = me();
  return seesAllConsults() || c.doctorId === m?.id || (!c.doctorId && c.status !== "Completed");
}
/** Finish: creates Pharmacy and/or Laboratory tasks (with bills) from the referrals. */
export function completeConsultation(
  id: string,
  data: ClinicalNotes & { labNote?: string },
  { prescription = [], tests = [] }: { prescription?: PrescriptionInput[]; tests?: string[] } = {},
): Consultation {
  requireLevel("consultation", 3, "complete consultations");
  const c = consultation(id);
  const cr = c as unknown as Record<ClinicalKey, unknown>;
  CLINICAL.forEach((k) => {
    if (data[k] !== undefined) cr[k] = data[k];
  });
  if (!c.diagnosis) throw new Error("Add a diagnosis or assessment before finishing.");
  c.status = "Completed";
  c.completedAt = iso();
  c.doctorId = c.doctorId || me()!.id;
  delete c.draft;
  c.outcome = [prescription.length ? "Pharmacy" : "", tests.length ? "Laboratory" : ""].filter(
    Boolean,
  );
  const p = patient(c.patientId);
  const s = S();
  if (prescription.length) {
    const t: PharmacyTask = {
      id: nextId("RX"),
      hospitalId: c.hospitalId,
      patientId: c.patientId,
      consultationId: c.id,
      doctorId: c.doctorId,
      status: "Pending",
      createdAt: iso(),
      dispensings: [],
      items: prescription.map((x) => ({
        drugId: x.drugId,
        name: drug(x.drugId).name,
        dose: x.dose,
        freq: x.freq,
        duration: x.duration,
        qty: +x.qty,
        billQty: +x.qty,
        dispensed: 0,
        sub: null,
      })),
    };
    s.pharmacyTasks.unshift(t);
    const b = createBill(
      "Pharmacy",
      c.patientId,
      { type: "pharmacy", id: t.id },
      t.items.map((i) => ({
        desc: `${i.name} × ${i.qty}`,
        qty: i.qty,
        unit: drug(i.drugId).price,
        drugId: i.drugId,
      })),
    );
    t.billId = b.id;
    c.pharmacyTaskId = t.id;
    notify(
      c.hospitalId,
      { module: "pharmacy", level: 2 },
      `New prescription for ${p.name}`,
      routes.pharmacyTask(t.id),
    );
  }
  if (tests.length) {
    const t: LabTask = {
      id: nextId("LB"),
      hospitalId: c.hospitalId,
      patientId: c.patientId,
      consultationId: c.id,
      doctorId: c.doctorId,
      status: "Pending",
      createdAt: iso(),
      paidAt: null,
      clinicalNote: data.labNote || "",
      tests: tests.map((tid) => {
        const lt = labTest(tid, c.hospitalId);
        return {
          testId: tid,
          name: lt.name,
          price: lt.price,
          unit: lt.unit,
          range: lt.range,
          status: "Pending",
          result: null,
          previous: [],
        };
      }),
    };
    s.labTasks.unshift(t);
    const b = createBill(
      "Laboratory",
      c.patientId,
      { type: "lab", id: t.id },
      t.tests.map((x) => ({ desc: x.name, qty: 1, unit: x.price, testId: x.testId })),
    );
    t.billId = b.id;
    c.labTaskId = t.id;
    notify(
      c.hospitalId,
      { module: "laboratory", level: 2 },
      `New lab request for ${p.name}`,
      routes.labTask(t.id),
    );
  }
  audit("Consultation completed", "Consultation", id, {
    patientId: c.patientId,
    changes: [{ field: "Outcome", from: null, to: c.outcome.join(" + ") || "No referral" }],
  });
  save();
  return c;
}

/* ------------------------------------------------------------------ */
/* Pharmacy                                                            */
/* ------------------------------------------------------------------ */

export function pharmStatus(t: PharmacyTask): PharmacyTaskStatus {
  if (t.status === "Cancelled") return "Cancelled";
  if (t.items.some((i) => i.sub && i.sub.status === "Pending")) return "Awaiting doctor";
  if (t.items.every((i) => i.dispensed >= i.billQty)) return "Completed";
  if (t.items.some((i) => i.dispensed > 0)) return "Partially Fulfilled";
  return isPaid(t.billId) ? "Processing" : "Pending";
}
const refreshPharm = (t: PharmacyTask) => {
  t.status = pharmStatus(t);
};
/** The patient already has some of a drug: bill fewer. The prescription itself is unchanged. */
export function adjustPharmacyItem(taskId: string, index: number, billQty: number, reason: string) {
  requireLevel("pharmacy", 2, "adjust pharmacy bills");
  const t = pharmTask(taskId);
  const item = t.items[index];
  const b = bill(t.billId!);
  if (!reason) throw new Error("Give a reason for the change.");
  if (billQty < item.dispensed) throw new Error("You can’t bill fewer than already dispensed.");
  if (billQty > item.qty) throw new Error("You can’t bill more than was prescribed.");
  const li = b.lines.findIndex((l) => l.drugId === item.drugId);
  item.billQty = billQty;
  setBillLine(b, li, billQty, reason);
  if (totals(b).net > totals(b).total)
    throw new Error("This would put the bill below what’s been paid. Request a refund instead.");
  refreshPharm(t);
  save();
}
export function proposeSubstitute(taskId: string, index: number, drugId: string, reason: string) {
  requireLevel("pharmacy", 2, "propose substitutions");
  const t = pharmTask(taskId);
  const item = t.items[index];
  if (totals(bill(t.billId!)).net > 0)
    throw new Error(
      "This bill already has payments, so the drug can’t be swapped here. Cancel and re-prescribe.",
    );
  item.sub = {
    drugId,
    name: drug(drugId).name,
    reason,
    status: "Pending",
    by: actorRef(),
    at: iso(),
  };
  refreshPharm(t);
  audit("Substitution proposed", "Prescription", taskId, {
    patientId: t.patientId,
    changes: [{ field: item.name, from: item.name, to: drug(drugId).name }],
  });
  notify(
    t.hospitalId,
    [t.doctorId],
    `Pharmacy asks to substitute ${item.name} with ${drug(drugId).name} for ${patient(t.patientId).name}`,
    routes.pharmacyTask(t.id),
    { email: true },
  );
  save();
}
export function decideSubstitute(taskId: string, index: number, approve: boolean) {
  requireLevel("consultation", 3, "approve prescription changes");
  const t = pharmTask(taskId);
  const item = t.items[index];
  const s = item.sub!;
  s.status = approve ? "Approved" : "Rejected";
  s.decidedBy = actorRef();
  s.decidedAt = iso();
  if (approve) {
    const b = bill(t.billId!);
    const li = b.lines.findIndex((l) => l.drugId === item.drugId);
    const d = drug(s.drugId);
    const before = item.name;
    Object.assign(item, { drugId: d.id, name: d.name });
    Object.assign(b.lines[li], {
      desc: `${d.name} × ${item.billQty}`,
      unit: d.price,
      amount: d.price * item.billQty,
      drugId: d.id,
    });
    b.adjustments.push({
      at: iso(),
      by: actorRef(),
      line: d.name,
      from: null,
      to: b.lines[li].amount,
      reason: `Substitution for ${before}, approved by prescriber`,
    });
  }
  refreshPharm(t);
  audit(approve ? "Substitution approved" : "Substitution rejected", "Prescription", taskId, {
    patientId: t.patientId,
  });
  notify(
    t.hospitalId,
    [s.by.id],
    `${approve ? "Approved" : "Rejected"}: substitute for ${patient(t.patientId).name}`,
    routes.pharmacyTask(t.id),
  );
  save();
}
/** Dispense quantities { index: qty }. Only after the bill is fully paid; reduces stock. */
export function dispense(taskId: string, quantities: Record<number | string, number | string>) {
  requireLevel("pharmacy", 2, "dispense drugs");
  const t = pharmTask(taskId);
  if (!isPaid(t.billId))
    throw new Error("Drugs can only be dispensed after the bill is fully paid.");
  if (t.items.some((i) => i.sub && i.sub.status === "Pending"))
    throw new Error("Wait for the doctor to answer the substitution request.");
  const lines: { name: string; qty: number }[] = [];
  Object.entries(quantities).forEach(([idx, raw]) => {
    const q = +raw;
    if (!q) return;
    const item = t.items[+idx];
    const d = drug(item.drugId);
    if (q > item.billQty - item.dispensed)
      throw new Error(`Only ${item.billQty - item.dispensed} of ${item.name} left to dispense.`);
    if (q > d.qty) throw new Error(`Only ${d.qty} ${d.unit} of ${d.name} in stock.`);
    d.qty -= q;
    item.dispensed += q;
    lines.push({ name: item.name, qty: q });
    if (d.qty <= d.reorder)
      notify(
        t.hospitalId,
        { module: "pharmacy", level: 3 },
        `${d.name} is low: ${d.qty} ${d.unit} left`,
        routes.pharmacyInventory,
      );
  });
  if (!lines.length) throw new Error("Enter a quantity to dispense.");
  t.dispensings.push({ at: iso(), by: actorRef(), lines });
  refreshPharm(t);
  if (t.status === "Completed") t.completedAt = iso();
  audit("Drugs dispensed", "Prescription", taskId, {
    patientId: t.patientId,
    changes: lines.map((l) => ({ field: l.name, from: null, to: l.qty })),
  });
  save();
}
export function cancelPharmTask(taskId: string, reason: string) {
  requireLevel("pharmacy", 2, "cancel prescriptions");
  const t = pharmTask(taskId);
  if (t.dispensings.length) throw new Error("Some drugs were already dispensed.");
  t.status = "Cancelled";
  t.cancelled = { by: actorRef(), at: iso(), reason };
  const b = bill(t.billId!);
  if (totals(b).net > 0) {
    b.refund = {
      amount: totals(b).net,
      reason: `Prescription cancelled: ${reason}`,
      status: "Requested",
      requestedBy: actorRef(),
      at: iso(),
    };
    notify(
      t.hospitalId,
      { module: "finance", level: 3 },
      `Refund needed on ${b.id} (prescription cancelled)`,
      routes.bill(b.id),
    );
  } else b.cancelled = { by: actorRef(), at: iso(), reason: `Prescription cancelled: ${reason}` };
  audit("Prescription cancelled", "Prescription", taskId, {
    patientId: t.patientId,
    changes: [{ field: "Reason", from: null, to: reason }],
  });
  save();
}

export type DrugInput = Omit<Drug, "id" | "hospitalId"> & { id?: string };

export function saveDrug(data: DrugInput): Drug {
  requireLevel("pharmacy", 3, "manage stock and prices");
  if (data.id) {
    const d = drug(data.id);
    const dr = d as unknown as Record<string, unknown>;
    const da = data as unknown as Record<string, unknown>;
    const changes = ["name", "category", "unit", "price", "qty", "reorder", "expiry"]
      .filter((k) => String(dr[k]) !== String(da[k]))
      .map((k) => ({ field: k, from: dr[k], to: da[k] }));
    Object.assign(d, data);
    if (changes.length) audit("Drug updated", "Drug", d.id, { changes });
    save();
    return d;
  }
  const d: Drug = { ...data, id: nextId("DRG", 4), hospitalId: H() };
  S().drugs.push(d);
  audit("Drug added", "Drug", d.id, { changes: [{ field: "Stock", from: null, to: d.qty }] });
  save();
  return d;
}
export function restock(drugId: string, qty: number, expiry?: string) {
  requireLevel("pharmacy", 3, "update stock");
  const d = drug(drugId);
  const before = d.qty;
  d.qty += qty;
  if (expiry) d.expiry = expiry;
  audit("Stock received", "Drug", drugId, {
    changes: [{ field: "Quantity", from: before, to: d.qty }],
  });
  save();
}
export function stockStatus(d: Drug): StockStatus {
  const days = (new Date(d.expiry).getTime() - now().getTime()) / 86400000;
  if (days < 0) return "Expired";
  if (d.qty <= 0) return "Out of stock";
  if (d.qty <= d.reorder) return "Low stock";
  if (days <= 90) return "Expiring soon";
  return "In stock";
}

/* ------------------------------------------------------------------ */
/* Laboratory                                                          */
/* ------------------------------------------------------------------ */

export function labStatus(t: LabTask): LabTaskStatus {
  if (t.status === "Cancelled") return "Cancelled";
  const live = t.tests.filter((x) => x.status !== "Cancelled");
  if (!live.length) return "Cancelled";
  if (live.every((x) => x.status === "Done") && t.completedAt) return "Completed";
  return t.startedAt ? "Processing" : "Pending";
}
export function startLab(taskId: string) {
  requireLevel("laboratory", 2, "process lab requests");
  const t = labTask(taskId);
  if (!isPaid(t.billId))
    throw new Error("Investigations can’t start until the bill is fully paid.");
  t.startedAt = iso();
  t.startedBy = actorRef();
  t.status = labStatus(t);
  audit("Lab processing started", "Lab request", taskId, { patientId: t.patientId });
  save();
}
export function enterResult(
  taskId: string,
  index: number,
  { value, flag, comment, file }: Pick<LabResult, "value" | "flag" | "comment" | "file">,
  reason = "",
) {
  requireLevel("laboratory", 2, "enter results");
  const t = labTask(taskId);
  const x = t.tests[index];
  if (!t.startedAt) throw new Error("Start processing first.");
  if (x.result) {
    if (!reason) throw new Error("Give a reason for changing a recorded result.");
    x.previous.push({ ...x.result, replacedAt: iso(), replacedBy: actorRef(), reason });
    audit("Lab result corrected", "Lab request", taskId, {
      patientId: t.patientId,
      changes: [{ field: x.name, from: x.result.value, to: value }],
    });
  } else
    audit("Lab result recorded", "Lab request", taskId, {
      patientId: t.patientId,
      changes: [{ field: x.name, from: null, to: value }],
    });
  x.result = { value, flag, comment, file: file || null, by: actorRef(), at: iso() };
  x.status = "Done";
  save();
}
export function completeLab(taskId: string) {
  requireLevel("laboratory", 2, "complete lab requests");
  const t = labTask(taskId);
  if (t.tests.some((x) => x.status === "Pending"))
    throw new Error("Record a result for every test, or cancel the ones you can’t do.");
  t.completedAt = iso();
  t.completedBy = actorRef();
  t.status = labStatus(t);
  const p = patient(t.patientId);
  notify(
    t.hospitalId,
    [t.doctorId],
    `Results ready for ${p.name} (${t.id})`,
    routes.labTask(t.id),
    { email: true },
  );
  audit("Lab request completed", "Lab request", taskId, { patientId: t.patientId });
  save();
}
/** A test that can't be done: refund it, or keep it as credit on the patient's account. */
export function cancelTest(
  taskId: string,
  index: number,
  reason: string,
  resolution: "refund" | "credit" = "refund",
) {
  requireLevel("laboratory", 2, "cancel tests");
  const t = labTask(taskId);
  const x = t.tests[index];
  const b = bill(t.billId!);
  x.status = "Cancelled";
  x.cancelled = { by: actorRef(), at: iso(), reason, resolution };
  const li = b.lines.findIndex((l) => l.testId === x.testId && l.amount > 0);
  const paidBefore = totals(b).net;
  setBillLine(b, li, 0, `Test cancelled: ${reason}`);
  const over = paidBefore - totals(b).total;
  if (over > 0) {
    if (resolution === "credit") {
      const p = patient(t.patientId);
      p.credit = (p.credit || 0) + over;
      audit("Credit added", "Patient", p.id, {
        patientId: p.id,
        changes: [{ field: "Credit", from: null, to: over }],
      });
    } else {
      b.refund = {
        amount: over,
        reason: `${x.name} cancelled: ${reason}`,
        status: "Requested",
        requestedBy: actorRef(),
        at: iso(),
      };
      notify(
        t.hospitalId,
        { module: "finance", level: 3 },
        `Refund of ₦${over.toLocaleString("en-NG")} needed on ${b.id}`,
        routes.bill(b.id),
      );
    }
  }
  t.status = labStatus(t);
  audit("Lab test cancelled", "Lab request", taskId, {
    patientId: t.patientId,
    changes: [{ field: x.name, from: "Pending", to: "Cancelled" }],
  });
  save();
}

/* ------------------------------------------------------------------ */
/* Staff, roles, users, fees, roster                                   */
/* ------------------------------------------------------------------ */

/** A staff member's department follows from their role (used by the roster and cover checks). */
export function deptForRole(roleId: string): Staff["departments"][number] {
  const r = S().roles.find((x) => x.id === roleId);
  if (!r) return "Administration";
  const k = roleId.split("-").pop() as string;
  const fixed: Record<string, Staff["departments"][number]> = {
    admin: "Administration",
    reception: "Counter / Reception",
    doctor: "Consultation",
    pharmacist: "Pharmacy",
    lab: "Laboratory",
    accounts: "Finance",
  };
  if (fixed[k]) return fixed[k];
  if ((r.perms.settings || 0) >= 3) return "Administration";
  const order: [ModuleKey, Staff["departments"][number]][] = [
    ["consultation", "Consultation"],
    ["pharmacy", "Pharmacy"],
    ["laboratory", "Laboratory"],
    ["finance", "Finance"],
    ["patients", "Counter / Reception"],
  ];
  const top = order.reduce<{ lvl: number; d: Staff["departments"][number] }>(
    (best, [m, d]) => ((r.perms[m] || 0) > best.lvl ? { lvl: r.perms[m] || 0, d } : best),
    { lvl: 0, d: "Administration" },
  );
  return top.d;
}

export type StaffInput = Partial<Omit<Staff, "hospitalId" | "account">> & { id?: string };

export function saveStaff(input: StaffInput): Staff {
  requireLevel("staff", 2, "add or edit staff");
  let data = input;
  if (data.roleId && !data.departments) data = { ...data, departments: [deptForRole(data.roleId)] };
  if (data.id) {
    const s = staffMember(data.id);
    if (!data.roleId) delete data.departments;
    const sr = s as unknown as Record<string, unknown>;
    const dr = data as unknown as Record<string, unknown>;
    const changes = Object.keys(dr)
      .filter((k) => k !== "id" && JSON.stringify(sr[k]) !== JSON.stringify(dr[k]))
      .map((k) => ({ field: k, from: sr[k], to: dr[k] }));
    Object.assign(s, data);
    // Suspending disables sign-in; reactivating restores it.
    if (data.status === "Suspended") s.account.status = "Disabled";
    if (data.status === "Active" && s.account.status === "Disabled")
      s.account.status = s.account.lastSignIn ? "Active" : "Invited";
    if (changes.length) audit("Staff updated", "Staff", s.id, { changes });
    save();
    return s;
  }
  const h = hospital();
  const st = S();
  st.seq["S-" + h.id] = (st.seq["S-" + h.id] || 0) + 1;
  const s = {
    ...data,
    id: `${h.code}-ST${pad(st.seq["S-" + h.id], 3)}`,
    hospitalId: h.id,
    status: "Active",
    account: { status: "Invited", lastSignIn: null },
  } as Staff;
  st.staff.push(s);
  audit("Staff added", "Staff", s.id, {
    changes: [{ field: "Role", from: null, to: roleOf(s).name }],
  });
  save();
  return s;
}
export function setAccount(staffId: string, status: AccountStatus) {
  requireLevel("settings", 3, "manage user accounts");
  const s = staffMember(staffId);
  const before = s.account.status;
  if (s.id === me()?.id) throw new Error("You can’t disable your own account.");
  s.account.status = status;
  audit(status === "Disabled" ? "Account disabled" : "Account enabled", "User", staffId, {
    changes: [{ field: "Account", from: before, to: status }],
  });
  save();
}
/**
 * Resend the invitation (account still "Invited") or send a password reset.
 * Backend: POST /staff/{id}/account/invite or /staff/{id}/account/password-reset.
 */
export function sendAccountEmail(staffId: string) {
  requireLevel("settings", 3, "manage user accounts");
  const s = staffMember(staffId);
  const invite = s.account.status === "Invited";
  S().emails.unshift({
    id: nextId("EM", 6),
    to: s.email,
    subject: invite ? "Your T-Medical invitation" : "Reset your T-Medical password",
    at: iso(),
  });
  audit(invite ? "Invite resent" : "Password reset sent", "User", s.id);
  save();
}
export function saveRole(data: Partial<Role> & { name: string; perms: Role["perms"] }): Role {
  requireLevel("settings", 3, "manage roles");
  if (data.id) {
    const r = S().roles.find((x) => x.id === data.id)!;
    if (r.locked) throw new Error("The Global Admin role always has full access.");
    const changes = MODULES.filter((m) => (r.perms[m.key] || 0) !== (data.perms[m.key] || 0)).map(
      (m) => ({
        field: m.label,
        from: m.levels[r.perms[m.key] || 0],
        to: m.levels[data.perms[m.key] || 0],
      }),
    );
    Object.assign(r, data);
    if (changes.length) audit("Role permissions changed", "Role", r.id, { changes });
    save();
    return r;
  }
  const r: Role = { ...data, id: nextId("RL", 3), hospitalId: H() };
  S().roles.push(r);
  audit("Role created", "Role", r.id);
  save();
  return r;
}
export function deleteRole(id: string) {
  requireLevel("settings", 3, "manage roles");
  const s = S();
  const r = s.roles.find((x) => x.id === id)!;
  if (r.locked) throw new Error("The Global Admin role can’t be deleted.");
  if (s.staff.some((x) => x.roleId === id))
    throw new Error("Staff still have this role. Move them to another role first.");
  s.roles = s.roles.filter((x) => x.id !== id);
  audit("Role deleted", "Role", id);
  save();
}
export function saveFees(f: Fees) {
  requireLevel("settings", 2, "edit fees");
  const before = fees();
  const changes: FieldChange[] = [];
  if (before.registration !== f.registration)
    changes.push({ field: "Registration fee", from: before.registration, to: f.registration });
  S().fees[H()] = f;
  audit("Fees updated", "Fees", H(), { changes });
  save();
}
export function saveHospitalDetails(id: string, data: Partial<Hospital>) {
  const m = me();
  if (m?.kind !== "super") requireLevel("settings", 2, "edit hospital details");
  const h = hospital(id);
  const hr = h as unknown as Record<string, unknown>;
  const dr = data as Record<string, unknown>;
  const changes = Object.keys(dr)
    .filter((k) => hr[k] !== dr[k])
    .map((k) => ({ field: k, from: hr[k], to: dr[k] }));
  Object.assign(h, data);
  audit("Hospital details updated", "Hospital", id, { changes, hospital: id });
  save();
}

/*
  Shifts are stored as { start: "07:00", end: "15:00" } per person per day (end before start = ends next day).
  Older data may hold a preset code ("M", "A", "N"); shiftInfo reads both. Bands (morning/afternoon/night)
  come from the start time and drive colours, cover counts and department-gap warnings.
*/
export const SHIFTS: Record<
  ShiftBand | "O",
  { label: string; time: string; start?: string; end?: string }
> = {
  M: { label: "Morning", time: "7am – 3pm", start: "07:00", end: "15:00" },
  A: { label: "Afternoon", time: "3pm – 11pm", start: "15:00", end: "23:00" },
  N: { label: "Night", time: "11pm – 7am", start: "23:00", end: "07:00" },
  O: { label: "Off", time: "" },
};
const toMin = (t: string) => {
  const [h, m] = String(t).split(":").map(Number);
  return h * 60 + (m || 0);
};
export const fmtTime = (t: string) => {
  const mm = toMin(t);
  const h = Math.floor(mm / 60);
  const m = mm % 60;
  const ap = h < 12 ? "am" : "pm";
  const h12 = h % 12 || 12;
  return `${h12}${m ? ":" + String(m).padStart(2, "0") : ""}${ap}`;
};
export function shiftInfo(v: Shift | string | null | undefined): ShiftInfo | null {
  if (!v || v === "O") return null;
  const x = typeof v === "string" ? SHIFTS[v as ShiftBand] : v;
  if (!x || !x.start || !x.end) return null;
  const s = toMin(x.start);
  const e = toMin(x.end);
  const mins = e > s ? e - s : 1440 - s + e;
  const h = Math.floor(s / 60);
  const band: ShiftBand = h >= 5 && h < 12 ? "M" : h >= 12 && h < 19 ? "A" : "N";
  return {
    start: x.start,
    end: x.end,
    mins,
    hours: mins / 60,
    overnight: e <= s,
    band,
    bandLabel: SHIFTS[band].label,
    label: `${fmtTime(x.start)} – ${fmtTime(x.end)}`,
  };
}
export const roster = (h: string = H()): Roster[string] => {
  const s = S();
  s.roster[h] ||= {};
  return s.roster[h];
};
/** shift: { start, end } to set, or null to remove. */
export function setShift(date: string, staffId: string, shift: Shift | null) {
  requireLevel("roster", 2, "edit shifts");
  if (shift) {
    if (!/^\d{2}:\d{2}$/.test(shift.start) || !/^\d{2}:\d{2}$/.test(shift.end))
      throw new Error("Choose a start and end time.");
    if (shift.start === shift.end)
      throw new Error("The shift can’t start and end at the same time.");
    if (shiftInfo(shift)!.hours > 16) throw new Error("A shift can be at most 16 hours.");
  }
  const r = roster();
  r[date] ||= {};
  const before = shiftInfo(r[date][staffId]);
  if (shift) r[date][staffId] = { start: shift.start, end: shift.end };
  else delete r[date][staffId];
  audit(shift ? "Shift set" : "Shift removed", "Roster", `${date}:${staffId}`, {
    changes: [
      {
        field: `${staffMember(staffId).name} on ${date}`,
        from: before ? before.label : "Off",
        to: shift ? shiftInfo(shift)!.label : "Off",
      },
    ],
  });
  save();
}
export function copyWeek(fromMonday: string, toMonday: string) {
  requireLevel("roster", 2, "edit shifts");
  const r = roster();
  for (let i = 0; i < 7; i++) {
    const a = new Date(fromMonday + "T00:00");
    a.setDate(a.getDate() + i);
    const b = new Date(toMonday + "T00:00");
    b.setDate(b.getDate() + i);
    const out: Record<string, Shift> = {};
    Object.entries(r[day(a)] || {}).forEach(([k, v]) => {
      const x = shiftInfo(v);
      if (x) out[k] = { start: x.start, end: x.end };
    });
    r[day(b)] = out;
  }
  audit("Roster week copied", "Roster", toMonday);
  save();
}
const TMdate = (d: Date | string) =>
  new Date(d).toLocaleDateString("en-GB", { weekday: "short", day: "numeric", month: "short" });
/** Warnings: under 8 hours' rest between two shifts, or a band with no one from a department. */
export function rosterClashes(monday: string): RosterWarning[] {
  const r = roster();
  const out: RosterWarning[] = [];
  const staff = byHosp(S().staff).filter((s) => s.status === "Active");
  for (let i = 0; i < 7; i++) {
    const d = new Date(monday + "T00:00");
    d.setDate(d.getDate() + i);
    const n = new Date(d);
    n.setDate(n.getDate() + 1);
    staff.forEach((s) => {
      const a = shiftInfo((r[day(d)] || {})[s.id]);
      const b = shiftInfo((r[day(n)] || {})[s.id]);
      if (!a || !b) return;
      const rest = 1440 + toMin(b.start) - (toMin(a.start) + a.mins);
      if (rest < 480)
        out.push({
          type: "rest",
          date: day(n),
          staffId: s.id,
          text: `${s.name} gets ${rest <= 0 ? "no" : `only ${Math.round(rest / 6) / 10} hours’`} rest between ${TMdate(d)} (${a.label}) and ${TMdate(n)} (${b.label})`,
        });
    });
    (["Consultation", "Pharmacy"] as const).forEach((dept) =>
      (["M", "A"] as const).forEach((sh) => {
        const anyone = staff.some(
          (s) => s.departments.includes(dept) && shiftInfo((r[day(d)] || {})[s.id])?.band === sh,
        );
        if (!anyone && i < 6)
          out.push({
            type: "gap",
            date: day(d),
            text: `No ${dept.toLowerCase()} staff on ${sh === "A" ? "an" : "a"} ${SHIFTS[sh].label.toLowerCase()} shift, ${TMdate(d)}`,
          });
      }),
    );
  }
  return out;
}

/* ------------------------------------------------------------------ */
/* Super Admin: hospitals                                              */
/* ------------------------------------------------------------------ */

export type HospitalInput = Omit<
  Hospital,
  "id" | "status" | "createdAt" | "currency" | "adminName" | "adminEmail" | "adminPhone"
> & { currency?: string };

export function onboardHospital(data: HospitalInput): Hospital {
  const admins = (data.admins || []).filter((a) => a.name && a.email);
  if (!admins.length) throw new Error("Add at least one hospital admin.");
  const h: Hospital = {
    id: nextId("H", 3),
    status: "Pending",
    createdAt: iso(),
    currency: "NGN",
    ...data,
    admins,
    adminName: admins[0].name,
    adminEmail: admins[0].email,
    adminPhone: admins[0].phone || "",
  };
  S().hospitals.push(h);
  audit("Hospital onboarded", "Hospital", h.id, { hospital: h.id });
  save();
  return h;
}
/** Activation creates the Global Admin role, default roles and fees, and the first admin accounts. */
export function setHospitalStatus(id: string, status: HospitalStatus) {
  const s = S();
  const h = hospital(id);
  const before = h.status;
  h.status = status;
  if (status === "Active" && !s.roles.some((r) => r.hospitalId === id)) {
    defaultRoles(id).forEach((r) => s.roles.push(r));
    s.fees[id] = defaultFees();
    const admins =
      h.admins && h.admins.length
        ? h.admins
        : [{ name: h.adminName, email: h.adminEmail, phone: h.adminPhone }];
    admins.forEach((a, i) => {
      s.staff.push({
        id: `${h.code}-ST${pad(i + 1, 3)}`,
        hospitalId: id,
        name: a.name,
        title: ("title" in a && a.title) || "Hospital Administrator",
        departments: ["Administration"],
        roleId: `${id}-admin`,
        phone: a.phone || "",
        email: a.email,
        licence: "",
        employedAt: day(),
        status: "Active",
        sex: "",
        account: { status: "Invited", lastSignIn: null },
      });
      s.emails.unshift({
        id: nextId("EM", 6),
        to: a.email,
        subject: `Your T-Medical admin account for ${h.name}`,
        at: iso(),
      });
    });
    s.seq["S-" + id] = admins.length;
    h.activatedAt = iso();
  }
  audit(`Hospital ${status === "Active" ? "activated" : status.toLowerCase()}`, "Hospital", id, {
    hospital: id,
    changes: [{ field: "Status", from: before, to: status }],
  });
  save();
}
export function defaultRoles(h: string): Role[] {
  const all = Object.fromEntries(MODULES.map((m) => [m.key, 3])) as Role["perms"];
  return [
    {
      id: `${h}-admin`,
      hospitalId: h,
      name: "Global Admin",
      locked: true,
      description: "Full access to everything in the hospital.",
      perms: all,
    },
    {
      id: `${h}-reception`,
      hospitalId: h,
      name: "Receptionist",
      description: "Registers patients, books consultations and takes payments.",
      perms: {
        patients: 2,
        consultation: 2,
        pharmacy: 0,
        laboratory: 0,
        finance: 2,
        staff: 0,
        roster: 1,
        settings: 0,
      },
    },
    {
      id: `${h}-doctor`,
      hospitalId: h,
      name: "Doctor",
      description: "Conducts consultations, prescribes and requests investigations.",
      perms: {
        patients: 1,
        consultation: 3,
        pharmacy: 1,
        laboratory: 1,
        finance: 0,
        staff: 0,
        roster: 1,
        settings: 0,
      },
    },
    {
      id: `${h}-pharmacist`,
      hospitalId: h,
      name: "Pharmacist",
      description: "Reviews prescriptions, dispenses and manages drug stock.",
      perms: {
        patients: 1,
        consultation: 0,
        pharmacy: 3,
        laboratory: 0,
        finance: 1,
        staff: 0,
        roster: 1,
        settings: 0,
      },
    },
    {
      id: `${h}-lab`,
      hospitalId: h,
      name: "Lab Scientist",
      description: "Processes investigations and records results.",
      perms: {
        patients: 1,
        consultation: 0,
        pharmacy: 0,
        laboratory: 3,
        finance: 1,
        staff: 0,
        roster: 1,
        settings: 0,
      },
    },
    {
      id: `${h}-accounts`,
      hospitalId: h,
      name: "Accountant",
      description: "Takes payments, reviews bills and approves refunds.",
      perms: {
        patients: 1,
        consultation: 0,
        pharmacy: 0,
        laboratory: 0,
        finance: 3,
        staff: 1,
        roster: 1,
        settings: 1,
      },
    },
  ];
}
export function defaultFees(): Fees {
  const P: Partial<Platform> = state?.platform || {};
  return {
    registration: P.defaultRegFee || 2000,
    consultTypes: [
      { id: "general", name: "General", fee: P.defaultGeneral || 5000 },
      { id: "specialist", name: "Specialist", fee: 12000 },
      { id: "followup", name: "Follow-up", fee: 3000 },
    ],
    labTests: [
      { id: "fbc", name: "Full Blood Count", price: 4500, unit: "", range: "See panel" },
      { id: "mp", name: "Malaria Parasite", price: 2000, unit: "", range: "Not seen" },
      { id: "wdl", name: "Widal Test", price: 2500, unit: "titre", range: "< 1:80" },
      { id: "fbs", name: "Fasting Blood Sugar", price: 1500, unit: "mmol/L", range: "3.9 – 5.6" },
      { id: "rbs", name: "Random Blood Sugar", price: 1500, unit: "mmol/L", range: "< 7.8" },
      { id: "ua", name: "Urinalysis", price: 2000, unit: "", range: "Negative" },
      { id: "lft", name: "Liver Function Test", price: 9000, unit: "", range: "See panel" },
      {
        id: "eu",
        name: "Electrolytes, Urea & Creatinine",
        price: 8500,
        unit: "",
        range: "See panel",
      },
      { id: "lip", name: "Lipid Profile", price: 9500, unit: "mmol/L", range: "Total chol. < 5.2" },
      { id: "hb", name: "Haemoglobin", price: 1500, unit: "g/dL", range: "12 – 16" },
      { id: "hbs", name: "Genotype", price: 3000, unit: "", range: "—" },
      { id: "cxr", name: "Chest X-ray", price: 15000, unit: "", range: "Report" },
      { id: "uss", name: "Abdominal Ultrasound", price: 18000, unit: "", range: "Report" },
    ],
  };
}

/* ------------------------------------------------------------------ */
/* Platform (Super Admin)                                              */
/* ------------------------------------------------------------------ */

function requireSuper() {
  const m = me();
  if (!m || m.kind !== "super") throw new Error("Only T-Medical admins can do this.");
}
export function savePlatform(data: Partial<Platform>) {
  requireSuper();
  const P = S().platform as unknown as Record<string, unknown>;
  const d = data as Record<string, unknown>;
  const before = JSON.stringify(S().platform.commission);
  const changes = Object.keys(d)
    .filter((k) => JSON.stringify(P[k]) !== JSON.stringify(d[k]))
    .map((k) => ({
      field: k,
      from: k === "commission" ? before : P[k],
      to: k === "commission" ? JSON.stringify(d[k]) : d[k],
    }));
  Object.assign(P, data);
  if (changes.length)
    audit(
      changes.some((c) => c.field === "commission")
        ? "Commission settings changed"
        : "Platform info updated",
      "Platform",
      "platform",
      { hospital: null, changes },
    );
  save();
}
export function savePlatformUser(
  data: Partial<SuperAdmin> & { name: string; email: string; roleId: string },
): SuperAdmin {
  requireSuper();
  const s = S();
  const email = data.email.trim().toLowerCase();
  if (s.superAdmins.some((u) => u.email === email && u.id !== data.id))
    throw new Error("Someone already uses that email.");
  if (data.id) {
    const u = s.superAdmins.find((x) => x.id === data.id)!;
    Object.assign(u, { ...data, email });
    audit("Platform user updated", "Platform user", u.id, { hospital: null });
    save();
    return u;
  }
  const u: SuperAdmin = {
    id: `SA-${pad(s.superAdmins.length + 1, 3)}`,
    status: "Invited",
    lastSignIn: null,
    createdAt: iso(),
    phone: "",
    ...data,
    email,
  };
  s.superAdmins.push(u);
  s.emails.unshift({
    id: nextId("EM", 6),
    to: email,
    subject: "You’ve been invited to T-Medical admin",
    at: iso(),
  });
  audit("Platform user invited", "Platform user", u.id, {
    hospital: null,
    changes: [{ field: "Role", from: null, to: platformRole(u.roleId).name }],
  });
  save();
  return u;
}
export function setPlatformUserStatus(id: string, status: AccountStatus) {
  requireSuper();
  const u = S().superAdmins.find((x) => x.id === id)!;
  if (u.id === me()?.id) throw new Error("You can’t disable your own account.");
  u.status = status;
  audit(`Platform user ${status === "Active" ? "enabled" : "disabled"}`, "Platform user", id, {
    hospital: null,
  });
  save();
}
export const PLATFORM_AREAS: {
  key: PlatformArea;
  label: string;
  levels: string[];
  checks: string[];
}[] = [
  {
    key: "dashboard",
    label: "Dashboard",
    levels: ["No access", "View"],
    checks: ["Can view dashboard"],
  },
  {
    key: "hospitals",
    label: "Hospital Management",
    levels: ["No access", "View", "Onboard & edit", "Activate & suspend"],
    checks: ["Can view hospitals", "Onboard and edit hospitals", "Activate and suspend hospitals"],
  },
  {
    key: "patients",
    label: "Patient records",
    levels: ["No access", "View (logged)"],
    checks: ["Can view patient records (each view is logged)"],
  },
  {
    key: "finance",
    label: "Finance",
    levels: ["No access", "View", "Export", "Manage"],
    checks: ["Can view finance", "Export finance reports", "Manage finance"],
  },
  {
    key: "settings",
    label: "Settings",
    levels: ["No access", "View", "Edit platform info", "Manage users, roles & commission"],
    checks: ["Can view settings", "Edit platform info", "Manage users, roles and commission"],
  },
];
export const platformRole = (id: string): PlatformRole =>
  (S().platformRoles || []).find((r) => r.id === id) || { id, name: "Super Admin", perms: {} };
export function savePlatformRole(
  data: Partial<PlatformRole> & { name: string; perms: PlatformRole["perms"] },
): PlatformRole {
  requireSuper();
  const s = S();
  if (data.id) {
    const r = s.platformRoles.find((x) => x.id === data.id)!;
    if (r.locked) throw new Error("This role can’t be changed.");
    Object.assign(r, data);
    audit("Platform role changed", "Platform role", r.id, { hospital: null });
    save();
    return r;
  }
  const r: PlatformRole = { ...data, id: `PR-${pad(s.platformRoles.length + 1, 2)}` };
  s.platformRoles.push(r);
  audit("Platform role created", "Platform role", r.id, { hospital: null });
  save();
  return r;
}

/* ------------------------------------------------------------------ */
/* Notifications for the signed-in user                                */
/* ------------------------------------------------------------------ */

export const myNotifications = (): Notification[] => {
  const m = me();
  return m ? S().notifications.filter((n) => n.to === m.id) : [];
};
export function markRead(id?: string) {
  const m = me();
  S().notifications.forEach((n) => {
    if ((id ? n.id === id : true) && n.to === m?.id) n.read = true;
  });
  save();
}

/* ------------------------------------------------------------------ */
/* Patient history (newest first)                                      */
/* ------------------------------------------------------------------ */

export function history(patientId: string): HistoryEvent[] {
  const s = S();
  const ev: HistoryEvent[] = [];
  const p = patient(patientId);
  ev.push({
    at: p.registeredAt || p.createdAt,
    kind: "registration",
    title: p.status === "Active" ? "Registered" : "Registration started (awaiting payment)",
    by: p.createdBy,
  });
  s.consultations
    .filter((c) => c.patientId === patientId)
    .forEach((c) => {
      const doc = c.doctorId ? staffMember(c.doctorId) : null;
      ev.push({
        at: c.completedAt || c.startedAt || c.bookedAt,
        kind: "consultation",
        ref: c,
        title: `${consultType(c.typeId, c.hospitalId).name} consultation · ${c.status}`,
        by: doc ? { name: doc.name, role: "Doctor" } : c.bookedBy,
      });
    });
  s.pharmacyTasks
    .filter((t) => t.patientId === patientId)
    .forEach((t) => {
      ev.push({
        at: t.createdAt,
        kind: "prescription",
        ref: t,
        title: `Prescription · ${t.items.length} ${t.items.length === 1 ? "item" : "items"}`,
        by: { name: staffMember(t.doctorId)?.name },
      });
      t.dispensings.forEach((d) =>
        ev.push({
          at: d.at,
          kind: "dispensing",
          ref: t,
          title: `Dispensed: ${d.lines.map((l) => `${l.name} ×${l.qty}`).join(", ")}`,
          by: d.by,
        }),
      );
    });
  s.labTasks
    .filter((t) => t.patientId === patientId)
    .forEach((t) => {
      ev.push({
        at: t.createdAt,
        kind: "lab-request",
        ref: t,
        title: `Lab request: ${t.tests.map((x) => x.name).join(", ")}`,
        by: { name: staffMember(t.doctorId)?.name },
      });
      if (t.completedAt)
        ev.push({
          at: t.completedAt,
          kind: "lab-result",
          ref: t,
          title: "Lab results ready",
          by: t.completedBy,
        });
    });
  return ev.sort((a, b) => String(b.at).localeCompare(String(a.at)));
}

/* ------------------------------------------------------------------ */
/* Sign in                                                             */
/* ------------------------------------------------------------------ */

export function signIn(kind: Session["kind"], id: string) {
  const s = S();
  s.session = { kind, id };
  if (kind === "staff") {
    const st = staffMember(id);
    st.account.lastSignIn = iso();
    if (st.account.status === "Invited") st.account.status = "Active";
  } else {
    const u = s.superAdmins.find((x) => x.id === id);
    if (u) {
      u.lastSignIn = iso();
      if (u.status === "Invited") u.status = "Active";
    }
  }
  save();
}
export function signOut() {
  S().session = null;
  save();
}

/* ------------------------------------------------------------------ */
/* Boot                                                                */
/* ------------------------------------------------------------------ */

function emptyState(): TMState {
  return {
    seq: {},
    session: null,
    hospitals: [],
    superAdmins: [],
    staff: [],
    roles: [],
    fees: {},
    drugs: [],
    patients: [],
    consultations: [],
    pharmacyTasks: [],
    labTasks: [],
    bills: [],
    transactions: [],
    roster: {},
    notifications: [],
    emails: [],
    audit: [],
    platformRoles: [],
    platform: {} as Platform,
  };
}

/** Seeding helpers: run the real actions with a fake clock and a chosen actor. */
export const seedTools = {
  setClock: (d: Date | string | null) => {
    clock = d ? new Date(d).toISOString() : null;
  },
  actAs: (s: Session | null) => {
    actorOverride = s;
  },
};

export function init(seedFn: () => void) {
  if (state) return;
  state = load();
  if (!state) {
    state = emptyState();
    seedFn();
    clock = null;
    actorOverride = null;
    persist();
  }
  version++;
}
/** API mode: an empty store, so shared helpers work, with no demo data. */
export function initEmpty() {
  if (state) return;
  state = emptyState();
  version++;
}
export function reset(seedFn: () => void) {
  try {
    sessionStorage.removeItem(KEY);
  } catch {
    /* ignore */
  }
  state = null;
  init(seedFn);
  listeners.forEach((l) => l());
}
