/**
 * Single source of truth for app routes. Use these instead of string literals
 * in <Link href>, router.push and redirects.
 *
 * Hospital staff live under the root ("/dashboard", "/patients", ...).
 * T-Medical (platform) admins live under "/admin".
 *
 * Author: Adedara Samuel
 */
export const routes = {
  home: "/",
  auth: {
    login: "/login",
  },

  /* Hospital staff */
  dashboard: "/dashboard",
  patients: "/patients",
  patient: (id: string) => `/patients/${id}`,
  consultation: "/consultation",
  consult: (id: string) => `/consultation/${id}`,
  pharmacy: "/pharmacy",
  pharmacyTask: (id: string) => `/pharmacy/tasks/${id}`,
  pharmacyInventory: "/pharmacy/inventory",
  laboratory: "/laboratory",
  labTask: (id: string) => `/laboratory/${id}`,
  finance: "/finance",
  financeTransactions: "/finance/transactions",
  bill: (id: string) => `/finance/bills/${id}`,
  staff: "/staff",
  staffMember: (id: string) => `/staff/${id}`,
  roster: "/roster",
  settings: "/settings",
  notifications: "/notifications",

  /* T-Medical platform admins */
  admin: {
    dashboard: "/admin",
    hospitals: "/admin/hospitals",
    hospital: (id: string) => `/admin/hospitals/${id}`,
    patient: (id: string) => `/admin/patients/${id}`,
    finance: "/admin/finance",
    settings: "/admin/settings",
  },
} as const;
