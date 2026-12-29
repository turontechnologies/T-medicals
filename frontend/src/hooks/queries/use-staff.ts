/**
 * Staff records (contract §11) and the roles list (§13.4) the staff dialog picks from.
 *
 * Author: Adedara Samuel
 */
import { keepPreviousData, useQuery } from "@tanstack/react-query";

import { queryKeys } from "@/lib/query/query-keys";
import { type StaffFilters, staffService } from "@/services/staff.service";
import { settingsService } from "@/services/settings.service";

export function useStaffList(f: StaffFilters, enabled = true) {
  return useQuery({
    queryKey: queryKeys.staff.list(f),
    queryFn: () => staffService.list(f),
    placeholderData: keepPreviousData,
    enabled,
  });
}

export function useStaffMember(id: string, enabled = true) {
  return useQuery({
    queryKey: queryKeys.staff.detail(id),
    queryFn: () => staffService.get(id),
    enabled,
  });
}

export function useStaffWork(id: string, page: number, size: number) {
  const params = { page, size };
  return useQuery({
    queryKey: queryKeys.staff.section(id, "work", params),
    queryFn: () => staffService.work(id, params),
    placeholderData: keepPreviousData,
  });
}

export function useStaffShifts(id: string) {
  return useQuery({
    queryKey: queryKeys.staff.section(id, "shifts"),
    queryFn: () => staffService.shifts(id),
  });
}

export function useStaffActivity(id: string, page: number, size: number, enabled = true) {
  const params = { page, size };
  return useQuery({
    queryKey: queryKeys.staff.section(id, "activity", params),
    queryFn: () => staffService.activity(id, params),
    placeholderData: keepPreviousData,
    enabled,
  });
}

/** Roles change rarely; keep them for five minutes. */
export function useRoles(enabled = true) {
  return useQuery({
    queryKey: queryKeys.settings.roles(),
    queryFn: () => settingsService.roles(),
    staleTime: 5 * 60_000,
    enabled,
  });
}
