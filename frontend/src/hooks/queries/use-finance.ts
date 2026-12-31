/**
 * Finance overview queries (contract §10). Payments land all day, so both refresh every
 * minute while the overview is open, like the dashboard.
 *
 * Author: Adedara Samuel
 */
import { keepPreviousData, useQuery } from "@tanstack/react-query";

import { queryKeys } from "@/lib/query/query-keys";
import { financeService, type SummaryQuery } from "@/services/finance.service";
import type { FinanceGranularity } from "@/types/api-models";

export function useFinanceSummary(q: SummaryQuery) {
  return useQuery({
    queryKey: queryKeys.finance.summary(q),
    queryFn: () => financeService.summary(q),
    placeholderData: keepPreviousData,
    refetchInterval: 60_000,
  });
}

export function useFinanceSeries(g: FinanceGranularity) {
  return useQuery({
    queryKey: queryKeys.finance.series(g),
    queryFn: () => financeService.series(g),
    placeholderData: keepPreviousData,
    refetchInterval: 60_000,
  });
}
