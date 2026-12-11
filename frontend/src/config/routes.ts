/**
 * Single source of truth for app routes. Use these instead of string literals
 * in <Link href>, router.push and redirects.
 */
export const routes = {
  home: "/",
  auth: {
    login: "/login",
  },
  dashboard: "/dashboard",
} as const;
