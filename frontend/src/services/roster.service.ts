/**
 * Roster API (contract §12): one week's grid, setting or removing shifts in one call, and
 * copying a week. Both writes answer with the refreshed week, warnings included.
 *
 * Author: Adedara Samuel
 */
import { api } from "@/lib/api/client";
import { endpoints } from "@/lib/api/endpoints";
import type { RosterView, ShiftChange } from "@/types/api-models";

import { clean } from "./platform.service";

export const rosterService = {
  /** `week` is any date in the week (YYYY-MM-DD); the server uses its Monday. */
  week: (week?: string, department?: string) =>
    api.get<RosterView>(endpoints.roster.week, { params: clean({ week, department }) }),
  setShifts: (shifts: ShiftChange[]) =>
    api.send<RosterView>("PUT", endpoints.roster.shifts, { shifts }),
  copyWeek: (fromWeek: string, toWeek: string, overwrite: boolean) =>
    api.send<RosterView>("POST", endpoints.roster.copyWeek, { fromWeek, toWeek, overwrite }),
};
