/**
 * One roster week (contract §12.1), keyed by its Monday.
 *
 * Author: Adedara Samuel
 */
import { keepPreviousData, useQuery } from "@tanstack/react-query";

import { queryKeys } from "@/lib/query/query-keys";
import { rosterService } from "@/services/roster.service";

export function useRoster(monday: string) {
  return useQuery({
    queryKey: queryKeys.roster.week(monday),
    queryFn: () => rosterService.week(monday),
    // Keep last week on screen while the next one loads, so the grid doesn't jump.
    placeholderData: keepPreviousData,
  });
}
