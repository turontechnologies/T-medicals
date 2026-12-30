/**
 * Platform (Super Admin) API, contract §16: dashboard, hospitals and their tabs, the
 * read-only patient record, finance, settings, users, roles and the audit log.
 *
 * Author: Adedara Samuel
 */
import { api } from "@/lib/api/client";
import { endpoints } from "@/lib/api/endpoints";
import type {
  ApiBill,
  ApiConsultation,
  ApiHospital,
  ApiLabTask,
  ApiPharmacyTask,
  ApiPlatformRole,
  ApiSuperAdmin,
  ApiTransaction,
  FinanceGranularity,
  HospitalBody,
  HospitalOverview,
  Page,
  PlatformAuditEntry,
  PlatformAuditFilters,
  PlatformDashboard,
  PlatformFinance,
  PlatformPatientRecord,
  PlatformPatientRow,
  PlatformSeries,
  PlatformSettings,
  PlatformSettingsPatch,
  PlatformStaffRow,
  PlatformUserBody,
} from "@/types/api-models";
import type { AccountStatus, Commission, HospitalStatus, PlatformArea } from "@/types/domain";

export interface HospitalFilters {
  q?: string;
  status?: HospitalStatus | "";
  page?: number;
  size?: number;
}

export interface TabFilters {
  q?: string;
  status?: string;
  billId?: string;
  method?: string;
  page?: number;
  size?: number;
}

export type HospitalTab = "patients" | "staff" | "transactions" | "audit";

const TAB_URL: Record<HospitalTab, (id: string) => string> = {
  patients: endpoints.platform.hospitalPatients,
  staff: endpoints.platform.hospitalStaff,
  transactions: endpoints.platform.hospitalTransactions,
  audit: endpoints.platform.hospitalAudit,
};

export interface TabRows {
  patients: PlatformPatientRow;
  staff: PlatformStaffRow;
  transactions: ApiTransaction & { patientName: string; platformFee: number };
  audit: PlatformAuditEntry;
}

export interface RoleBody {
  name: string;
  description: string;
  perms: Partial<Record<PlatformArea, number>>;
}

const P = endpoints.platform;

export const platformService = {
  /* §16.1 */
  dashboard: (revenuePeriod: PlatformDashboard["revenuePeriod"]) =>
    api.get<PlatformDashboard>(P.dashboard, { params: { revenuePeriod } }),

  /* §16.2 */
  hospitals: (f: HospitalFilters = {}) =>
    api.get<Page<ApiHospital>>(P.hospitals, { params: clean(f) }),
  hospital: (id: string) => api.get<ApiHospital>(P.hospital(id)),
  onboard: (body: HospitalBody) => api.send<ApiHospital>("POST", P.hospitals, body),
  update: (id: string, body: HospitalBody) => api.send<ApiHospital>("PATCH", P.hospital(id), body),
  setStatus: (id: string, status: HospitalStatus) =>
    api.send<ApiHospital>("PUT", P.hospitalStatus(id), { status }),

  /* §16.3 */
  overview: (id: string) => api.get<HospitalOverview>(P.hospitalOverview(id)),
  tab: <K extends HospitalTab>(id: string, tab: K, f: TabFilters = {}) =>
    api.get<Page<TabRows[K]>>(TAB_URL[tab](id), { params: clean(f) }),

  /* §16.4: each GET is logged in the hospital's audit log */
  patient: (id: string) => api.get<PlatformPatientRecord>(P.patient(id)),
  consultation: (id: string, cid: string) =>
    api.get<ApiConsultation>(P.patientConsultation(id, cid)),
  bill: (id: string, billId: string) => api.get<ApiBill>(P.patientBill(id, billId)),
  prescription: (id: string, taskId: string) =>
    api.get<ApiPharmacyTask>(P.patientPrescription(id, taskId)),
  labRequest: (id: string, taskId: string) => api.get<ApiLabTask>(P.patientLabRequest(id, taskId)),

  /* §16.5 */
  finance: () => api.get<PlatformFinance>(P.finance),
  series: (granularity: FinanceGranularity) =>
    api.get<PlatformSeries>(P.financeSeries, { params: { granularity } }),
  exportCsv: (from?: string, to?: string) =>
    api.download(P.financeExport, clean({ from, to }), "tmedical-commission.csv"),

  /* §16.6 */
  settings: () => api.get<PlatformSettings>(P.settings),
  saveSettings: (body: PlatformSettingsPatch) =>
    api.send<PlatformSettings>("PATCH", P.settings, body),
  saveCommission: (c: Commission) => api.send<PlatformSettings>("PUT", P.commission, c),

  /* §16.7 */
  users: (f: { q?: string; status?: AccountStatus | ""; page?: number; size?: number } = {}) =>
    api.get<Page<ApiSuperAdmin>>(P.users, { params: clean(f) }),
  addUser: (body: PlatformUserBody) => api.send<ApiSuperAdmin>("POST", P.users, body),
  saveUser: (id: string, body: PlatformUserBody) =>
    api.send<ApiSuperAdmin>("PATCH", P.user(id), body),
  setUserStatus: (id: string, status: "Active" | "Disabled") =>
    api.send<ApiSuperAdmin>("PUT", P.userStatus(id), { status }),
  resendInvite: (id: string) => api.send<null>("POST", P.userInvite(id)),
  sendPasswordReset: (id: string) => api.send<null>("POST", P.userPasswordReset(id)),

  /* §16.8 */
  roles: () => api.get<ApiPlatformRole[]>(P.roles),
  addRole: (body: RoleBody) => api.send<ApiPlatformRole>("POST", P.roles, body),
  saveRole: (id: string, body: RoleBody) => api.send<ApiPlatformRole>("PUT", P.role(id), body),
  deleteRole: (id: string) => api.send<null>("DELETE", P.role(id)),

  /* §16.9 */
  audit: (f: PlatformAuditFilters = {}) =>
    api.get<Page<PlatformAuditEntry>>(P.audit, { params: clean(f) }),
};

/** Drop empty filters so the query string stays clean (and the server never sees status=""). */
export function clean<T extends object>(o: T): Partial<T> {
  return Object.fromEntries(
    Object.entries(o).filter(([, v]) => v !== "" && v !== undefined && v !== null),
  ) as Partial<T>;
}
