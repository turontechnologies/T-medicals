/**
 * Query-key factory. Every useQuery/invalidateQueries call takes its key from here,
 * so invalidation is consistent and typo-proof. Mutations invalidate the `all` key
 * of each domain they touch (see "Invalidation map" in docs/api-contract.md).
 *
 * Author: Adedara Samuel
 */
type Params = Record<string, unknown> | undefined;

const domain = <const K extends string>(k: K) => ({
  all: [k] as const,
  list: (params?: Params) => [k, "list", params] as const,
  detail: (id: string) => [k, "detail", id] as const,
});

export const queryKeys = {
  auth: {
    all: ["auth"] as const,
    me: () => [...queryKeys.auth.all, "me"] as const,
  },
  dashboard: { all: ["dashboard"] as const, summary: () => ["dashboard", "summary"] as const },
  patients: {
    ...domain("patients"),
    history: (id: string) => ["patients", "history", id] as const,
    bills: (id: string) => ["patients", "bills", id] as const,
    audit: (id: string) => ["patients", "audit", id] as const,
  },
  consultations: domain("consultations"),
  pharmacyTasks: domain("pharmacy-tasks"),
  drugs: domain("drugs"),
  labTasks: domain("lab-tasks"),
  bills: domain("bills"),
  transactions: domain("transactions"),
  finance: {
    all: ["finance"] as const,
    summary: (params?: Params) => ["finance", "summary", params] as const,
  },
  staff: domain("staff"),
  roster: {
    all: ["roster"] as const,
    week: (monday: string) => ["roster", "week", monday] as const,
    warnings: (monday: string) => ["roster", "warnings", monday] as const,
  },
  settings: {
    all: ["settings"] as const,
    hospital: () => ["settings", "hospital"] as const,
    fees: () => ["settings", "fees"] as const,
    roles: () => ["settings", "roles"] as const,
  },
  notifications: {
    all: ["notifications"] as const,
    mine: () => ["notifications", "mine"] as const,
  },
  audit: domain("audit"),
  platform: {
    all: ["platform"] as const,
    dashboard: () => ["platform", "dashboard"] as const,
    hospitals: (params?: Params) => ["platform", "hospitals", params] as const,
    hospital: (id: string) => ["platform", "hospital", id] as const,
    hospitalTab: (id: string, tab: string, params?: Params) =>
      ["platform", "hospital", id, tab, params] as const,
    patient: (id: string) => ["platform", "patient", id] as const,
    finance: (params?: Params) => ["platform", "finance", params] as const,
    settings: () => ["platform", "settings"] as const,
    users: () => ["platform", "users"] as const,
    roles: () => ["platform", "roles"] as const,
    audit: (params?: Params) => ["platform", "audit", params] as const,
  },
} as const;
