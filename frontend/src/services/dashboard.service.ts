/**
 * Hospital dashboard API (contract §4.1). One call returns everything the home screen
 * shows, already trimmed to what the caller's role may see.
 *
 * Author: Adedara Samuel
 */
import { api } from "@/lib/api/client";
import { endpoints } from "@/lib/api/endpoints";
import type { Dashboard } from "@/types/api-models";

export const dashboardService = {
  get: () => api.get<Dashboard>(endpoints.dashboard),
};
