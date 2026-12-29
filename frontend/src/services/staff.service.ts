/**
 * Staff records API (contract §11): the list, one record, add, edit, suspend, and the
 * profile's Work, Shifts and Activity tabs.
 *
 * Author: Adedara Samuel
 */
import { api } from "@/lib/api/client";
import { endpoints } from "@/lib/api/endpoints";
import type {
  ApiStaff,
  ApiAuditEntry,
  Page,
  StaffBody,
  StaffShifts,
  StaffStatus,
  StaffWork,
} from "@/types/api-models";

import { clean } from "./platform.service";

export interface StaffFilters {
  q?: string;
  roleId?: string;
  department?: string;
  status?: StaffStatus | "";
  page?: number;
  size?: number;
}

export const staffService = {
  list: (f: StaffFilters = {}) =>
    api.get<Page<ApiStaff>>(endpoints.staff.list, { params: clean(f) }),
  get: (id: string) => api.get<ApiStaff>(endpoints.staff.detail(id)),
  create: (body: StaffBody) => api.send<ApiStaff>("POST", endpoints.staff.list, body),
  update: (id: string, body: StaffBody) =>
    api.send<ApiStaff>("PATCH", endpoints.staff.detail(id), body),
  setStatus: (id: string, status: StaffStatus) =>
    api.send<ApiStaff>("PUT", endpoints.staff.status(id), { status }),
  /** Step 1 of the add dialog checks the email before moving on (§11.3 tip). */
  emailAvailable: (email: string) =>
    api.get<{ available: boolean }>(endpoints.staff.emailAvailable, { params: { email } }),
  work: (id: string, f: { page?: number; size?: number } = {}) =>
    api.get<StaffWork>(endpoints.staff.work(id), { params: clean(f) }),
  shifts: (id: string, f: { from?: string; to?: string } = {}) =>
    api.get<StaffShifts>(endpoints.staff.shifts(id), { params: clean(f) }),
  activity: (id: string, f: { page?: number; size?: number } = {}) =>
    api.get<Page<ApiAuditEntry>>(endpoints.staff.activity(id), { params: clean(f) }),
};
