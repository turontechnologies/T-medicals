/**
 * Platform (Super Admin) API: hospitals (contract §16.2).
 *
 * Author: Adedara Samuel
 */
import { api } from "@/lib/api/client";
import { endpoints } from "@/lib/api/endpoints";
import type { Page } from "@/types/api-models";
import type { ApiHospital, HospitalBody } from "@/types/api-models";
import type { HospitalStatus } from "@/types/domain";

export interface HospitalFilters {
  q?: string;
  status?: HospitalStatus | "";
  page?: number;
  size?: number;
}

export const platformService = {
  hospitals: (f: HospitalFilters = {}) =>
    api.get<Page<ApiHospital>>(endpoints.platform.hospitals, { params: clean(f) }),
  hospital: (id: string) => api.get<ApiHospital>(endpoints.platform.hospital(id)),
  onboard: (body: HospitalBody) =>
    api.send<ApiHospital>("POST", endpoints.platform.hospitals, body),
  update: (id: string, body: HospitalBody) =>
    api.send<ApiHospital>("PATCH", endpoints.platform.hospital(id), body),
  setStatus: (id: string, status: HospitalStatus) =>
    api.send<ApiHospital>("PUT", endpoints.platform.hospitalStatus(id), { status }),
};

/** Drop empty filters so the query string stays clean (and the server never sees status=""). */
export function clean<T extends object>(o: T): Partial<T> {
  return Object.fromEntries(
    Object.entries(o).filter(([, v]) => v !== "" && v !== undefined && v !== null),
  ) as Partial<T>;
}
