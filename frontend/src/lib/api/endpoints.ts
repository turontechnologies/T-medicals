/**
 * Every backend path in one place, relative to NEXT_PUBLIC_API_BASE_URL (e.g. http://localhost:8080/api/v1).
 * The source of truth is backend/docs/api-contract.md (v1.22); section numbers are noted per group.
 *
 * Scoping: hospital endpoints act on the signed-in staff member's hospital (taken from the token,
 * never from the request). Platform endpoints live under /platform and need a Super Admin token.
 *
 * Status per group: [Built] is live on the API, [Built] is the agreed shape only.
 *
 * Author: Adedara Samuel
 */
export const endpoints = {
  /** §3 [Built] */
  auth: {
    login: "/auth/login",
    refresh: "/auth/refresh",
    logout: "/auth/logout",
    me: "/auth/me",
    acceptInvite: "/auth/accept-invite",
    forgotPassword: "/auth/forgot-password",
    resetPassword: "/auth/reset-password",
  },

  /* ---------------- Hospital workspace ---------------- */

  /** §4 [Built] */
  dashboard: "/dashboard",

  /** §5 [Built] */
  patients: {
    list: "/patients",
    detail: (id: string) => `/patients/${id}`,
    status: (id: string) => `/patients/${id}/status`,
    history: (id: string) => `/patients/${id}/history`,
    consultations: (id: string) => `/patients/${id}/consultations`,
    prescriptions: (id: string) => `/patients/${id}/prescriptions`,
    labTasks: (id: string) => `/patients/${id}/lab-tasks`,
    bills: (id: string) => `/patients/${id}/bills`,
    activity: (id: string) => `/patients/${id}/activity`,
  },

  /** §6 [Built] */
  consultations: {
    list: "/consultations",
    counts: "/consultations/counts",
    doctors: "/consultations/doctors",
    detail: (id: string) => `/consultations/${id}`,
    start: (id: string) => `/consultations/${id}/start`,
    complete: (id: string) => `/consultations/${id}/complete`,
  },

  /** §7 [Built] */
  pharmacy: {
    tasks: "/pharmacy/tasks",
    counts: "/pharmacy/tasks/counts",
    task: (id: string) => `/pharmacy/tasks/${id}`,
    billQuantity: (id: string, i: number) => `/pharmacy/tasks/${id}/items/${i}/bill-quantity`,
    substitution: (id: string, i: number) => `/pharmacy/tasks/${id}/items/${i}/substitution`,
    substitutionDecision: (id: string, i: number) =>
      `/pharmacy/tasks/${id}/items/${i}/substitution/decision`,
    dispense: (id: string) => `/pharmacy/tasks/${id}/dispense`,
    cancel: (id: string) => `/pharmacy/tasks/${id}/cancel`,
    drugs: "/pharmacy/drugs",
    drugSummary: "/pharmacy/drugs/summary",
    drug: (id: string) => `/pharmacy/drugs/${id}`,
    restock: (id: string) => `/pharmacy/drugs/${id}/restock`,
  },

  /** §8 [Built] */
  laboratory: {
    tasks: "/lab/tasks",
    counts: "/lab/tasks/counts",
    task: (id: string) => `/lab/tasks/${id}`,
    start: (id: string) => `/lab/tasks/${id}/start`,
    result: (id: string, i: number) => `/lab/tasks/${id}/tests/${i}/result`,
    cancelTest: (id: string, i: number) => `/lab/tasks/${id}/tests/${i}/cancel`,
    complete: (id: string) => `/lab/tasks/${id}/complete`,
  },

  /** §9 [Built] */
  bills: {
    list: "/bills",
    export: "/bills/export",
    detail: (id: string) => `/bills/${id}`,
    payments: (id: string) => `/bills/${id}/payments`,
    refund: (id: string) => `/bills/${id}/refund`,
    refundDecision: (id: string) => `/bills/${id}/refund/decision`,
    cancel: (id: string) => `/bills/${id}/cancel`,
  },
  transactions: {
    list: "/transactions",
    export: "/transactions/export",
    receipt: (id: string) => `/transactions/${id}/receipt`,
  },
  onlinePayments: {
    initialize: "/payments/online/initialize",
    verify: "/payments/online/verify",
  },

  /** §10 [Built] */
  finance: { summary: "/finance/summary", series: "/finance/series" },

  /** §11 [Built] */
  staff: {
    list: "/staff",
    emailAvailable: "/staff/email-available",
    detail: (id: string) => `/staff/${id}`,
    status: (id: string) => `/staff/${id}/status`,
    work: (id: string) => `/staff/${id}/work`,
    shifts: (id: string) => `/staff/${id}/shifts`,
    activity: (id: string) => `/staff/${id}/activity`,
  },

  /** §12 [Built] */
  roster: { week: "/roster", shifts: "/roster/shifts", copyWeek: "/roster/copy-week" },

  /** §13 [Built] */
  settings: {
    hospital: "/settings/hospital",
    fees: "/settings/fees",
    registrationFee: "/settings/fees/registration",
    consultTypes: "/settings/fees/consult-types",
    consultType: (id: string) => `/settings/fees/consult-types/${id}`,
    consultTypeArchived: (id: string) => `/settings/fees/consult-types/${id}/archived`,
    labTests: "/settings/fees/lab-tests",
    labTest: (id: string) => `/settings/fees/lab-tests/${id}`,
    labTestArchived: (id: string) => `/settings/fees/lab-tests/${id}/archived`,
    roles: "/settings/roles",
    role: (id: string) => `/settings/roles/${id}`,
    modules: "/settings/modules",
    users: "/settings/users",
    userRole: (id: string) => `/settings/users/${id}/role`,
    userAccount: (id: string) => `/settings/users/${id}/account`,
    userInvite: (id: string) => `/settings/users/${id}/invite`,
    userPasswordReset: (id: string) => `/settings/users/${id}/password-reset`,
  },

  /** §14 [Built] */
  notifications: {
    list: "/notifications",
    unreadCount: "/notifications/unread-count",
    read: (id: string) => `/notifications/${id}/read`,
    readAll: "/notifications/read-all",
  },

  /** §15 [Built] */
  audit: "/audit",

  /* ---------------- Platform (Super Admin), §16 ---------------- */

  platform: {
    /** [Built] */
    dashboard: "/platform/dashboard",
    /** [Built] */
    hospitals: "/platform/hospitals",
    hospital: (id: string) => `/platform/hospitals/${id}`,
    hospitalStatus: (id: string) => `/platform/hospitals/${id}/status`,
    /** [Built] */
    hospitalOverview: (id: string) => `/platform/hospitals/${id}/overview`,
    hospitalPatients: (id: string) => `/platform/hospitals/${id}/patients`,
    hospitalStaff: (id: string) => `/platform/hospitals/${id}/staff`,
    hospitalTransactions: (id: string) => `/platform/hospitals/${id}/transactions`,
    hospitalAudit: (id: string) => `/platform/hospitals/${id}/audit`,
    patient: (id: string) => `/platform/patients/${id}`,
    patientConsultation: (id: string, cid: string) =>
      `/platform/patients/${id}/consultations/${cid}`,
    patientBill: (id: string, billId: string) => `/platform/patients/${id}/bills/${billId}`,
    patientPrescription: (id: string, taskId: string) =>
      `/platform/patients/${id}/prescriptions/${taskId}`,
    patientLabRequest: (id: string, taskId: string) =>
      `/platform/patients/${id}/lab-requests/${taskId}`,
    finance: "/platform/finance",
    financeSeries: "/platform/finance/series",
    financeExport: "/platform/finance/export",
    settings: "/platform/settings",
    commission: "/platform/settings/commission",
    users: "/platform/users",
    user: (id: string) => `/platform/users/${id}`,
    userStatus: (id: string) => `/platform/users/${id}/status`,
    userInvite: (id: string) => `/platform/users/${id}/invite`,
    userPasswordReset: (id: string) => `/platform/users/${id}/password-reset`,
    roles: "/platform/roles",
    role: (id: string) => `/platform/roles/${id}`,
    audit: "/platform/audit",
  },
} as const;
