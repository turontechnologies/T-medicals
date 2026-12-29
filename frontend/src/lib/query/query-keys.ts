/**
 * Query-key factory. Every useQuery/invalidateQueries call takes its key from here,
 * so invalidation is consistent and typo-proof. Mutations invalidate the `all` key
 * of each domain they touch (backend/docs/api-contract.md §17, "Cache invalidation map").
 *
 * Author: Adedara Samuel
 */
type Params = object | undefined;

const domain = <const K extends string>(k: K) => ({
  all: [k] as const,
  list: (params?: Params) => [k, "list", params] as const,
  detail: (id: string) => [k, "detail", id] as const,
});

export const queryKeys = {
  auth: {
    all: ["auth"] as const,
    me: () => ["auth", "me"] as const,
  },
  dashboard: { all: ["dashboard"] as const, summary: () => ["dashboard", "summary"] as const },
  patients: {
    ...domain("patients"),
    section: (id: string, section: string, params?: Params) =>
      ["patients", "section", id, section, params] as const,
  },
  consultations: {
    ...domain("consultations"),
    counts: (params?: Params) => ["consultations", "counts", params] as const,
    doctors: () => ["consultations", "doctors"] as const,
  },
  pharmacyTasks: {
    ...domain("pharmacy-tasks"),
    counts: () => ["pharmacy-tasks", "counts"] as const,
  },
  drugs: {
    ...domain("drugs"),
    summary: () => ["drugs", "summary"] as const,
  },
  labTasks: {
    ...domain("lab-tasks"),
    counts: () => ["lab-tasks", "counts"] as const,
  },
  bills: domain("bills"),
  transactions: {
    ...domain("transactions"),
    receipt: (id: string) => ["transactions", "receipt", id] as const,
  },
  finance: {
    all: ["finance"] as const,
    summary: (params?: Params) => ["finance", "summary", params] as const,
  },
  staff: {
    ...domain("staff"),
    /** A profile tab: work, shifts or activity. */
    section: (id: string, section: string, params?: Params) =>
      ["staff", "section", id, section, params] as const,
  },
  roster: {
    all: ["roster"] as const,
    week: (monday: string) => ["roster", "week", monday] as const,
  },
  settings: {
    all: ["settings"] as const,
    hospital: () => ["settings", "hospital"] as const,
    fees: () => ["settings", "fees"] as const,
    labTests: (params?: Params) => ["settings", "lab-tests", params] as const,
    roles: () => ["settings", "roles"] as const,
    modules: () => ["settings", "modules"] as const,
    users: (params?: Params) => ["settings", "users", params] as const,
  },
  notifications: {
    all: ["notifications"] as const,
    list: (params?: Params) => ["notifications", "list", params] as const,
  },
  audit: domain("audit"),
  platform: {
    all: ["platform"] as const,
    dashboard: () => ["platform", "dashboard"] as const,
    hospitals: (params?: Params) => ["platform", "hospitals", params] as const,
    hospital: (id: string) => ["platform", "hospital", id] as const,
  },
} as const;
