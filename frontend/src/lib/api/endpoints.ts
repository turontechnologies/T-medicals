/**
 * Every backend path in one place, relative to NEXT_PUBLIC_API_BASE_URL (e.g. https://api.tmedical.ng/api/v1).
 * Request/response bodies, permissions and rules per endpoint: docs/api-contract.md.
 *
 * Scoping: hospital endpoints act on the signed-in staff member's hospital (taken from the token,
 * never from the request). Platform endpoints live under /platform and need a Super Admin token.
 *
 * Author: Adedara Samuel
 */
export const endpoints = {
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

  dashboard: { summary: "/dashboard/summary" },

  patients: {
    list: "/patients",
    detail: (id: string) => `/patients/${id}`,
    history: (id: string) => `/patients/${id}/history`,
    bills: (id: string) => `/patients/${id}/bills`,
    audit: (id: string) => `/patients/${id}/audit`,
  },

  consultations: {
    list: "/consultations",
    detail: (id: string) => `/consultations/${id}`,
    start: (id: string) => `/consultations/${id}/start`,
    complete: (id: string) => `/consultations/${id}/complete`,
  },

  pharmacy: {
    tasks: "/pharmacy/tasks",
    task: (id: string) => `/pharmacy/tasks/${id}`,
    adjustItem: (id: string, index: number) => `/pharmacy/tasks/${id}/items/${index}/bill-quantity`,
    substitute: (id: string, index: number) => `/pharmacy/tasks/${id}/items/${index}/substitution`,
    decideSubstitute: (id: string, index: number) =>
      `/pharmacy/tasks/${id}/items/${index}/substitution/decision`,
    dispense: (id: string) => `/pharmacy/tasks/${id}/dispense`,
    cancel: (id: string) => `/pharmacy/tasks/${id}/cancel`,
    drugs: "/pharmacy/drugs",
    drug: (id: string) => `/pharmacy/drugs/${id}`,
    restock: (id: string) => `/pharmacy/drugs/${id}/restock`,
  },

  laboratory: {
    tasks: "/lab/tasks",
    task: (id: string) => `/lab/tasks/${id}`,
    start: (id: string) => `/lab/tasks/${id}/start`,
    result: (id: string, index: number) => `/lab/tasks/${id}/tests/${index}/result`,
    cancelTest: (id: string, index: number) => `/lab/tasks/${id}/tests/${index}/cancel`,
    complete: (id: string) => `/lab/tasks/${id}/complete`,
  },

  finance: {
    summary: "/finance/summary",
    bills: "/bills",
    bill: (id: string) => `/bills/${id}`,
    payments: (id: string) => `/bills/${id}/payments`,
    refund: (id: string) => `/bills/${id}/refund`,
    refundDecision: (id: string) => `/bills/${id}/refund/decision`,
    cancelBill: (id: string) => `/bills/${id}/cancel`,
    transactions: "/transactions",
    exportTransactions: "/transactions/export",
    /** Online payment: the server checks the reference with the provider before recording it. */
    verifyOnline: "/payments/online/verify",
    initOnline: "/payments/online/initialize",
  },

  staff: {
    list: "/staff",
    detail: (id: string) => `/staff/${id}`,
    account: (id: string) => `/staff/${id}/account`,
    invite: (id: string) => `/staff/${id}/account/invite`,
    passwordReset: (id: string) => `/staff/${id}/account/password-reset`,
  },

  roster: {
    week: "/roster",
    shift: (date: string, staffId: string) => `/roster/${date}/${staffId}`,
    copyWeek: "/roster/copy-week",
    warnings: "/roster/warnings",
  },

  settings: {
    hospital: "/settings/hospital",
    fees: "/settings/fees",
    roles: "/settings/roles",
    role: (id: string) => `/settings/roles/${id}`,
    modules: "/settings/modules",
  },

  notifications: {
    mine: "/notifications/me",
    read: (id: string) => `/notifications/${id}/read`,
    readAll: "/notifications/read-all",
  },

  audit: { list: "/audit" },

  /* ---------------- Platform (Super Admin) ---------------- */

  platform: {
    dashboard: "/platform/dashboard",
    hospitals: "/platform/hospitals",
    hospital: (id: string) => `/platform/hospitals/${id}`,
    hospitalStatus: (id: string) => `/platform/hospitals/${id}/status`,
    hospitalPatients: (id: string) => `/platform/hospitals/${id}/patients`,
    hospitalStaff: (id: string) => `/platform/hospitals/${id}/staff`,
    hospitalTransactions: (id: string) => `/platform/hospitals/${id}/transactions`,
    hospitalAudit: (id: string) => `/platform/hospitals/${id}/audit`,
    /** Read-only; every call is written to the audit log. */
    patient: (id: string) => `/platform/patients/${id}`,
    finance: "/platform/finance",
    commissionSeries: "/platform/finance/commission",
    exportCommission: "/platform/finance/export",
    settings: "/platform/settings",
    commission: "/platform/settings/commission",
    users: "/platform/users",
    user: (id: string) => `/platform/users/${id}`,
    userStatus: (id: string) => `/platform/users/${id}/status`,
    roles: "/platform/roles",
    role: (id: string) => `/platform/roles/${id}`,
    audit: "/platform/audit",
  },
} as const;
