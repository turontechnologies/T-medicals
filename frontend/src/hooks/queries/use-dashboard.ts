/**
 * Hospital dashboard query (contract §4.1). Refreshed every minute while the screen is
 * open, like the sidebar counts, so the front desk sees the queue move without reloading.
 *
 * Author: Adedara Samuel
 */
import { keepPreviousData, useQuery } from "@tanstack/react-query";

import { queryKeys } from "@/lib/query/query-keys";
import { dashboardService } from "@/services/dashboard.service";

export function useDashboard(enabled = true) {
  return useQuery({
    queryKey: queryKeys.dashboard.summary(),
    queryFn: () => dashboardService.get(),
    enabled,
    placeholderData: keepPreviousData,
    refetchInterval: 60_000,
  });
}
