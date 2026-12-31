/**
 * Hospital finance reports (contract §10): the overview's figures and its chart.
 *
 * Author: Adedara Samuel
 */
import { api } from "@/lib/api/client";
import { endpoints } from "@/lib/api/endpoints";
import type {
  FinanceGranularity,
  FinancePeriod,
  FinanceSeries,
  FinanceSummary,
} from "@/types/api-models";

import { clean } from "./platform.service";

export interface SummaryQuery {
  period: FinancePeriod;
  /** Only with period "custom" (both included). */
  from?: string;
  to?: string;
}

export const financeService = {
  summary: (q: SummaryQuery) =>
    api.get<FinanceSummary>(endpoints.finance.summary, {
      params: clean(q.period === "custom" ? q : { period: q.period }),
    }),
  series: (granularity: FinanceGranularity) =>
    api.get<FinanceSeries>(endpoints.finance.series, { params: { granularity } }),
};
