/**
 * Every backend path in one place, relative to NEXT_PUBLIC_API_BASE_URL.
 * Group by domain; use functions for paths with params.
 *
 * Example:
 *   patients: {
 *     list: "/patients",
 *     detail: (id: string) => `/patients/${id}`,
 *   },
 */
export const endpoints = {
  auth: {
    login: "/auth/login",
    refresh: "/auth/refresh",
    logout: "/auth/logout",
    me: "/auth/me",
  },
} as const;
