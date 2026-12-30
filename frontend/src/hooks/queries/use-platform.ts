"use client";

/**
 * Platform (Super Admin) queries, contract §16.
 *
 * Author: Adedara Samuel
 */
import { keepPreviousData, useQuery } from "@tanstack/react-query";

import { queryKeys } from "@/lib/query/query-keys";
import {
  type HospitalFilters,
  type HospitalTab,
  platformService,
  type TabFilters,
} from "@/services/platform.service";
import type {
  FinanceGranularity,
  PlatformAuditFilters,
  PlatformDashboard,
} from "@/types/api-models";
import type { AccountStatus } from "@/types/domain";

export function usePlatformDashboard(period: PlatformDashboard["revenuePeriod"]) {
  return useQuery({
    queryKey: queryKeys.platform.dashboard(period),
    queryFn: () => platformService.dashboard(period),
    placeholderData: keepPreviousData,
    refetchInterval: 60_000,
  });
}

export function useHospitals(f: HospitalFilters, enabled = true) {
  return useQuery({
    queryKey: queryKeys.platform.hospitals(f),
    queryFn: () => platformService.hospitals(f),
    placeholderData: keepPreviousData,
    enabled,
  });
}

export function useHospital(id: string, enabled = true) {
  return useQuery({
    queryKey: queryKeys.platform.hospital(id),
    queryFn: () => platformService.hospital(id),
    enabled,
  });
}

/** The summary cards of every hospital tab, in one call (§16.3). */
export function useHospitalOverview(id: string) {
  return useQuery({
    queryKey: queryKeys.platform.overview(id),
    queryFn: () => platformService.overview(id),
  });
}

export function useHospitalTab<K extends HospitalTab>(id: string, tab: K, f: TabFilters) {
  return useQuery({
    queryKey: queryKeys.platform.tab(id, tab, f),
    queryFn: () => platformService.tab(id, tab, f),
    placeholderData: keepPreviousData,
  });
}

/**
 * The read-only patient record. Each fetch writes "Viewed patient record (Super Admin)", so it
 * is fetched once per opening of the page, never on focus or reconnect.
 */
export function usePlatformPatient(id: string) {
  return useQuery({
    queryKey: queryKeys.platform.patient(id),
    queryFn: () => platformService.patient(id),
    refetchOnMount: "always",
    refetchOnWindowFocus: false,
    refetchOnReconnect: false,
    retry: (n, e) => n < 2 && !(e as { isNotFound?: boolean }).isNotFound,
  });
}

export function usePlatformFinance() {
  return useQuery({ queryKey: queryKeys.platform.finance(), queryFn: platformService.finance });
}

export function usePlatformSeries(g: FinanceGranularity) {
  return useQuery({
    queryKey: queryKeys.platform.series(g),
    queryFn: () => platformService.series(g),
    placeholderData: keepPreviousData,
  });
}

export function usePlatformSettings() {
  return useQuery({ queryKey: queryKeys.platform.settings(), queryFn: platformService.settings });
}

export function usePlatformUsers(f: {
  q?: string;
  status?: AccountStatus | "";
  page?: number;
  size?: number;
}) {
  return useQuery({
    queryKey: queryKeys.platform.users(f),
    queryFn: () => platformService.users(f),
    placeholderData: keepPreviousData,
  });
}

export function usePlatformRoles(enabled = true) {
  return useQuery({
    queryKey: queryKeys.platform.roles(),
    queryFn: platformService.roles,
    staleTime: 5 * 60_000,
    enabled,
  });
}

export function usePlatformAudit(f: PlatformAuditFilters) {
  return useQuery({
    queryKey: queryKeys.platform.audit(f),
    queryFn: () => platformService.audit(f),
    placeholderData: keepPreviousData,
  });
}
