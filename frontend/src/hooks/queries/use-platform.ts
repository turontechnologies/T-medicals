"use client";

/**
 * Platform (Super Admin) queries: hospitals (contract §16.2).
 *
 * Author: Adedara Samuel
 */
import { keepPreviousData, useQuery } from "@tanstack/react-query";

import { queryKeys } from "@/lib/query/query-keys";
import { type HospitalFilters, platformService } from "@/services/platform.service";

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
