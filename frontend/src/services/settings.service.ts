/**
 * Hospital settings API (contract §13): hospital details, fees (registration, consultation
 * types, lab tests), roles and modules, and the Users tab's account actions.
 *
 * Author: Adedara Samuel
 */
import { api } from "@/lib/api/client";
import { endpoints } from "@/lib/api/endpoints";
import type {
  ApiConsultType,
  ApiLabTestDef,
  ApiModuleDef,
  ApiRole,
  ApiStaff,
  FeesSummary,
  HospitalBody,
  HospitalSettings,
  Page,
  RoleBody,
  SettingsUser,
} from "@/types/api-models";
import type { AccountStatus } from "@/types/domain";

import { clean } from "./platform.service";

const S = endpoints.settings;

export const settingsService = {
  /* §13.1–13.2 Hospital information */
  hospital: () => api.get<HospitalSettings>(S.hospital),
  saveHospital: (body: HospitalBody) => api.send<HospitalSettings>("PATCH", S.hospital, body),

  /* §13.3 Fees */
  fees: () => api.get<FeesSummary>(S.fees),
  setRegistrationFee: (amount: number) =>
    api.send<{ registration: number }>("PUT", S.registrationFee, { amount }),
  addConsultType: (b: { name: string; fee: number; description: string }) =>
    api.send<ApiConsultType>("POST", S.consultTypes, b),
  saveConsultType: (id: string, b: Partial<{ name: string; fee: number; description: string }>) =>
    api.send<ApiConsultType>("PATCH", S.consultType(id), b),
  archiveConsultType: (id: string, archived: boolean) =>
    api.send<ApiConsultType>("PUT", S.consultTypeArchived(id), { archived }),
  labTests: (f: { q?: string; archived?: boolean; page?: number; size?: number } = {}) =>
    api.get<Page<ApiLabTestDef>>(S.labTests, { params: clean(f) }),
  addLabTest: (b: { name: string; price: number; unit: string; range: string }) =>
    api.send<ApiLabTestDef>("POST", S.labTests, b),
  saveLabTest: (
    id: string,
    b: Partial<{ name: string; price: number; unit: string; range: string }>,
  ) => api.send<ApiLabTestDef>("PATCH", S.labTest(id), b),
  archiveLabTest: (id: string, archived: boolean) =>
    api.send<ApiLabTestDef>("PUT", S.labTestArchived(id), { archived }),

  /* §13.4 Roles */
  roles: () => api.get<ApiRole[]>(S.roles),
  modules: () => api.get<ApiModuleDef[]>(S.modules),
  addRole: (b: RoleBody) => api.send<ApiRole>("POST", S.roles, b),
  saveRole: (id: string, b: RoleBody) => api.send<ApiRole>("PUT", S.role(id), b),
  deleteRole: (id: string) => api.send<void>("DELETE", S.role(id)),

  /* §13.5 Users and accounts */
  users: (f: { q?: string; status?: AccountStatus | ""; page?: number; size?: number } = {}) =>
    api.get<Page<SettingsUser>>(S.users, { params: clean(f) }),
  setUserRole: (id: string, roleId: string) =>
    api.send<ApiStaff>("PUT", S.userRole(id), { roleId }),
  setUserAccount: (id: string, status: "Active" | "Disabled") =>
    api.send<ApiStaff>("PUT", S.userAccount(id), { status }),
  resendInvite: (id: string) => api.send<void>("POST", S.userInvite(id)),
  sendPasswordReset: (id: string) => api.send<void>("POST", S.userPasswordReset(id)),
};
