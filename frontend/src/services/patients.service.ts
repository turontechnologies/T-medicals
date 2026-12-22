/**
 * Patients API (contract §5).
 *
 * Author: Adedara Samuel
 */
import { api } from "@/lib/api/client";
import { endpoints } from "@/lib/api/endpoints";
import type {
  ApiAuditEntry,
  ApiBill,
  ApiHistoryEvent,
  ApiPatient,
  BillRow,
  ConsultationRow,
  Page,
  PatientDetail,
  PatientInputBody,
  PatientRow,
  PharmacyTaskRow,
} from "@/types/api-models";
import type { PatientStatus } from "@/types/domain";

import { clean } from "./platform.service";

export interface PatientFilters {
  q?: string;
  status?: PatientStatus | "";
  sex?: "Female" | "Male" | "";
  page?: number;
  size?: number;
}

type Paging = { page?: number; size?: number };

export const patientsService = {
  list: (f: PatientFilters = {}) =>
    api.get<Page<PatientRow>>(endpoints.patients.list, { params: clean(f) }),
  register: (body: PatientInputBody) =>
    api.send<{ patient: ApiPatient; bill: ApiBill }>("POST", endpoints.patients.list, body),
  detail: (id: string) => api.get<PatientDetail>(endpoints.patients.detail(id)),
  update: (id: string, body: PatientInputBody) =>
    api.send<ApiPatient>("PATCH", endpoints.patients.detail(id), body),
  setStatus: (id: string, status: "Active" | "Suspended", reason?: string) =>
    api.send<ApiPatient>("PUT", endpoints.patients.status(id), { status, reason }),
  history: (id: string) => api.get<ApiHistoryEvent[]>(endpoints.patients.history(id)),
  consultations: (id: string, p: Paging = {}) =>
    api.get<Page<ConsultationRow>>(endpoints.patients.consultations(id), { params: p }),
  prescriptions: (id: string, p: Paging = {}) =>
    api.get<Page<PharmacyTaskRow>>(endpoints.patients.prescriptions(id), { params: p }),
  bills: (id: string, p: Paging = {}) =>
    api.get<Page<BillRow>>(endpoints.patients.bills(id), { params: p }),
  activity: (id: string, p: Paging = {}) =>
    api.get<Page<ApiAuditEntry>>(endpoints.patients.activity(id), { params: p }),
};
