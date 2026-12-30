/**
 * Hospital settings queries (contract §13): hospital details, fees, the lab test price
 * list, modules and the Users tab. Roles live in use-staff.ts (the staff dialog uses them).
 *
 * Author: Adedara Samuel
 */
import { keepPreviousData, useQuery } from "@tanstack/react-query";

import { queryKeys } from "@/lib/query/query-keys";
import { settingsService } from "@/services/settings.service";
import type { AccountStatus } from "@/types/domain";

export function useHospitalSettings() {
  return useQuery({
    queryKey: queryKeys.settings.hospital(),
    queryFn: () => settingsService.hospital(),
  });
}

export function useFees(enabled = true) {
  return useQuery({
    queryKey: queryKeys.settings.fees(),
    queryFn: () => settingsService.fees(),
    enabled,
  });
}

export function useLabTestList(q: string, page: number, size: number) {
  const params = { q, page, size };
  return useQuery({
    queryKey: queryKeys.settings.labTests(params),
    queryFn: () => settingsService.labTests(params),
    placeholderData: keepPreviousData,
  });
}

/** The module and level labels never change while the app runs. */
export function useModules() {
  return useQuery({
    queryKey: queryKeys.settings.modules(),
    queryFn: () => settingsService.modules(),
    staleTime: Infinity,
  });
}

/**
 * The Users tab. GET /settings/users filters by name and account status only, so the tab
 * loads up to 100 accounts and filters by role on the device (see backend-handoff.md).
 */
export function useSettingsUsers(q: string, status: AccountStatus | "") {
  const params = { q, status, size: 100 };
  return useQuery({
    queryKey: queryKeys.settings.users(params),
    queryFn: () => settingsService.users(params),
    placeholderData: keepPreviousData,
  });
}
