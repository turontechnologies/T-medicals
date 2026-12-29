"use client";

/**
 * Consultation (contract §6) and pharmacy (§7) queries.
 *
 * Lists keep the previous page on screen while the next one loads, so paging and
 * filtering never flash an empty table on a slow connection.
 *
 * Author: Adedara Samuel
 */
import { keepPreviousData, useQuery } from "@tanstack/react-query";

import { queryKeys } from "@/lib/query/query-keys";
import { type ConsultationFilters, consultationsService } from "@/services/consultations.service";
import { type LabFilters, labService } from "@/services/lab.service";
import { type DrugFilters, pharmacyService } from "@/services/pharmacy.service";
import type { PharmacyView } from "@/types/api-models";

/**
 * Counts feed the sidebar badges and tab labels, so they refresh once a minute while the
 * tab is open (TanStack pauses this in background tabs). Two small GETs a minute.
 */
const COUNTS_REFRESH = 60_000;

export function useConsultations(f: ConsultationFilters, enabled = true) {
  return useQuery({
    queryKey: queryKeys.consultations.list(f),
    queryFn: () => consultationsService.list(f),
    placeholderData: keepPreviousData,
    enabled,
  });
}

export function useConsultationCounts(doctorId?: string, enabled = true) {
  return useQuery({
    queryKey: queryKeys.consultations.counts({ doctorId }),
    queryFn: () => consultationsService.counts(doctorId),
    placeholderData: keepPreviousData,
    refetchInterval: COUNTS_REFRESH,
    enabled,
  });
}

export function useConsultation(id: string) {
  return useQuery({
    queryKey: queryKeys.consultations.detail(id),
    queryFn: () => consultationsService.detail(id),
  });
}

export function usePharmacyTasks(
  f: { view?: PharmacyView; q?: string; page?: number; size?: number },
  enabled = true,
) {
  return useQuery({
    queryKey: queryKeys.pharmacyTasks.list(f),
    queryFn: () => pharmacyService.tasks(f),
    placeholderData: keepPreviousData,
    enabled,
  });
}

export function usePharmacyCounts(enabled = true) {
  return useQuery({
    queryKey: queryKeys.pharmacyTasks.counts(),
    queryFn: () => pharmacyService.counts(),
    placeholderData: keepPreviousData,
    refetchInterval: COUNTS_REFRESH,
    enabled,
  });
}

export function usePharmacyTask(id: string) {
  return useQuery({
    queryKey: queryKeys.pharmacyTasks.detail(id),
    queryFn: () => pharmacyService.task(id),
  });
}

export function useDrugs(f: DrugFilters, enabled = true) {
  return useQuery({
    queryKey: queryKeys.drugs.list(f),
    queryFn: () => pharmacyService.drugs(f),
    placeholderData: keepPreviousData,
    enabled,
  });
}

export function useDrugSummary(enabled = true) {
  return useQuery({
    queryKey: queryKeys.drugs.summary(),
    queryFn: () => pharmacyService.drugSummary(),
    enabled,
  });
}

/** The drugs a doctor can prescribe now (§7.9: the picker sends size=100&inStock=true). */
export const PICKER_DRUGS: DrugFilters = { size: 100, inStock: true };

export function useLabTasks(f: LabFilters, enabled = true) {
  return useQuery({
    queryKey: queryKeys.labTasks.list(f),
    queryFn: () => labService.tasks(f),
    placeholderData: keepPreviousData,
    enabled,
  });
}

export function useLabCounts(enabled = true) {
  return useQuery({
    queryKey: queryKeys.labTasks.counts(),
    queryFn: () => labService.counts(),
    placeholderData: keepPreviousData,
    refetchInterval: COUNTS_REFRESH,
    enabled,
  });
}

export function useLabTask(id: string) {
  return useQuery({
    queryKey: queryKeys.labTasks.detail(id),
    queryFn: () => labService.task(id),
  });
}

/** The doctor's lab test picker (§13.3: `size=100`, active tests only). */
export const PICKER_TESTS = { size: 100 };
