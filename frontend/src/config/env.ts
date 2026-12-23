/**
 * Validated public environment variables.
 * Import `env` instead of reading `process.env` directly so a missing or
 * malformed variable fails loudly at startup rather than at request time.
 *
 * This runs in every page's JavaScript, so it is checked by hand: pulling a schema
 * library into the first download would make the sign-in page slower on low-end phones.
 *
 * Author: Adedara Samuel
 */

type DataSource = "api" | "demo";

function url(name: string, value: string | undefined, fallback: string): string {
  const v = value?.trim() || fallback;
  try {
    const u = new URL(v);
    if (u.protocol !== "http:" && u.protocol !== "https:") throw new Error();
  } catch {
    throw new Error(`${name} must be an http(s) URL, got "${v}".`);
  }
  return v.replace(/\/+$/, "");
}

function oneOf<T extends string>(
  name: string,
  value: string | undefined,
  options: T[],
  fallback: T,
): T {
  const v = (value?.trim() || fallback) as T;
  if (!options.includes(v))
    throw new Error(`${name} must be one of ${options.join(", ")}, got "${v}".`);
  return v;
}

export const env = {
  NEXT_PUBLIC_API_BASE_URL: url(
    "NEXT_PUBLIC_API_BASE_URL",
    process.env.NEXT_PUBLIC_API_BASE_URL,
    "http://localhost:8080/api/v1",
  ),
  NEXT_PUBLIC_APP_NAME: process.env.NEXT_PUBLIC_APP_NAME?.trim() || "T-Medicals",
  /**
   * Where the app's data comes from:
   * - "api": the T-Medical backend (default). Modules the backend hasn't built yet are hidden.
   * - "demo": the in-browser demo store with seeded data, every module available, no backend needed.
   */
  NEXT_PUBLIC_DATA_SOURCE: oneOf<DataSource>(
    "NEXT_PUBLIC_DATA_SOURCE",
    process.env.NEXT_PUBLIC_DATA_SOURCE,
    ["api", "demo"],
    "api",
  ),
} as const;
