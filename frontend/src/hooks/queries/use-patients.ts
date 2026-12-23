"use client";

/**
 * Patients, bills and transactions queries (contract §5, §9) plus the doctor list
 * used when booking (§6.8).
 *
 * Author: Adedara Samuel
 */
import { keepPreviousData, useQuery } from "@tanstack/react-query";

import { queryKeys } from "@/lib/query/query-keys";
import { billsService } from "@/services/bills.service";
import { consultationsService } from "@/services/consultations.service";
import { type PatientFilters, patientsService } from "@/services/patients.service";
import type { BillFilters, TransactionFilters } from "@/types/api-models";

type Paging = { page?: number; size?: number };

export function usePatients(f: PatientFilters, enabled = true) {
  return useQuery({
    queryKey: queryKeys.patients.list(f),
    queryFn: () => patientsService.list(f),
    placeholderData: keepPreviousData,
    enabled,
  });
}

export function usePatient(id: string) {
  return useQuery({
    queryKey: queryKeys.patients.detail(id),
    queryFn: () => patientsService.detail(id),
  });
}

export function usePatientConsultations(id: string, p: Paging, enabled: boolean) {
  return useQuery({
    queryKey: queryKeys.patients.section(id, "consultations", p),
    queryFn: () => patientsService.consultations(id, p),
    placeholderData: keepPreviousData,
    enabled,
  });
}

export function usePatientBills(id: string, p: Paging, enabled: boolean) {
  return useQuery({
    queryKey: queryKeys.patients.section(id, "bills", p),
    queryFn: () => patientsService.bills(id, p),
    placeholderData: keepPreviousData,
    enabled,
  });
}

export function usePatientActivity(id: string, p: Paging, enabled: boolean) {
  return useQuery({
    queryKey: queryKeys.patients.section(id, "activity", p),
    queryFn: () => patientsService.activity(id, p),
    placeholderData: keepPreviousData,
    enabled,
  });
}

export function useBills(f: BillFilters, enabled = true) {
  return useQuery({
    queryKey: queryKeys.bills.list(f),
    queryFn: () => billsService.list(f),
    placeholderData: keepPreviousData,
    enabled,
  });
}

export function useBill(id: string | null) {
  return useQuery({
    queryKey: queryKeys.bills.detail(id ?? ""),
    queryFn: () => billsService.detail(id!),
    enabled: !!id,
  });
}

export function useTransactions(f: TransactionFilters, enabled = true) {
  return useQuery({
    queryKey: queryKeys.transactions.list(f),
    queryFn: () => billsService.transactions(f),
    placeholderData: keepPreviousData,
    enabled,
  });
}

export function useDoctors(enabled = true) {
  return useQuery({
    queryKey: queryKeys.consultations.doctors(),
    queryFn: () => consultationsService.doctors(),
    staleTime: 5 * 60_000,
    enabled,
  });
}
