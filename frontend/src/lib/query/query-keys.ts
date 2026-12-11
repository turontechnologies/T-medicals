/**
 * Query-key factory. Every useQuery/invalidateQueries call takes its key from here,
 * so invalidation is consistent and typo-proof.
 *
 * Pattern per domain:
 *   patients: {
 *     all: ["patients"] as const,
 *     list: (params?: PageParams) => [...queryKeys.patients.all, "list", params] as const,
 *     detail: (id: string) => [...queryKeys.patients.all, "detail", id] as const,
 *   },
 */
export const queryKeys = {
  auth: {
    all: ["auth"] as const,
    me: () => [...queryKeys.auth.all, "me"] as const,
  },
} as const;
