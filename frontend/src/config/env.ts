import { z } from "zod";

/**
 * Validated public environment variables.
 * Import `env` instead of reading `process.env` directly so a missing or
 * malformed variable fails loudly at startup rather than at request time.
 *
 * Author: Adedara Samuel
 */
const envSchema = z.object({
  NEXT_PUBLIC_API_BASE_URL: z.url().default("http://localhost:8080/api/v1"),
  NEXT_PUBLIC_APP_NAME: z.string().min(1).default("T-Medicals"),
  /**
   * Where the app's data comes from:
   * - "api": the T-Medical backend (default). Modules the backend hasn't built yet are hidden.
   * - "demo": the in-browser demo store with seeded data, every module available, no backend needed.
   */
  NEXT_PUBLIC_DATA_SOURCE: z.enum(["api", "demo"]).default("api"),
});

export const env = envSchema.parse({
  NEXT_PUBLIC_API_BASE_URL: process.env.NEXT_PUBLIC_API_BASE_URL,
  NEXT_PUBLIC_APP_NAME: process.env.NEXT_PUBLIC_APP_NAME,
  NEXT_PUBLIC_DATA_SOURCE: process.env.NEXT_PUBLIC_DATA_SOURCE,
});
