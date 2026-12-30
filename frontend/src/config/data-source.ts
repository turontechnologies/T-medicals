/**
 * Which data source the app runs on, and which modules the backend has built.
 *
 * In "api" mode a module appears in the menu only when the backend serves it
 * (backend/docs/api-contract.md marks each endpoint Built or Planned). When the
 * backend ships a module, add it to BUILT below and wire its screen in
 * src/app/(app)/<route>/page.tsx.
 *
 * Author: Adedara Samuel
 */
import type { ModuleKey, PlatformArea } from "@/types/domain";

import { env } from "./env";

export const DATA_SOURCE = env.NEXT_PUBLIC_DATA_SOURCE;
export const isApiMode = DATA_SOURCE === "api";
export const isDemoMode = DATA_SOURCE === "demo";

/** Hospital modules live on the API (contract v1.3). */
const BUILT_MODULES: ReadonlySet<ModuleKey> = new Set<ModuleKey>([
  "patients",
  "consultation",
  "pharmacy",
  "laboratory",
  "finance",
  "staff",
  "roster",
  "settings",
]);

/** Platform (Super Admin) areas live on the API. */
const BUILT_AREAS: ReadonlySet<PlatformArea> = new Set<PlatformArea>([
  "dashboard",
  "hospitals",
  "patients",
  "finance",
  "settings",
]);

/** Hospital screens that are live within a built module (finance's overview needs /finance/summary). */
export const BUILT_SCREENS = {
  financeOverview: false,
  notifications: false,
  staffProfile: true,
} as const;

/** true when the module can be used with the current data source. */
export const moduleAvailable = (m: ModuleKey) => isDemoMode || BUILT_MODULES.has(m);
export const areaAvailable = (a: PlatformArea) => isDemoMode || BUILT_AREAS.has(a);
export const screenAvailable = (s: keyof typeof BUILT_SCREENS) => isDemoMode || BUILT_SCREENS[s];
