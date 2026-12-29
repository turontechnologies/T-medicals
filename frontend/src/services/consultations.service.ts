/**
 * Consultations API (contract §6).
 *
 * Author: Adedara Samuel
 */
import { api } from "@/lib/api/client";
import { endpoints } from "@/lib/api/endpoints";
import type {
  ApiBill,
  ApiConsultation,
  ApiLabTask,
  ApiPharmacyTask,
  CompleteBody,
  ConsultationCounts,
  ConsultationPatch,
  ConsultationRow,
  ConsultationView,
  Page,
  StaffRef,
} from "@/types/api-models";

import { clean } from "./platform.service";

export interface ConsultationFilters {
  view?: ConsultationView;
  doctorId?: string;
  q?: string;
  from?: string;
  to?: string;
  page?: number;
  size?: number;
}

export const consultationsService = {
  list: (f: ConsultationFilters = {}) =>
    api.get<Page<ConsultationRow>>(endpoints.consultations.list, { params: clean(f) }),
  counts: (doctorId?: string) =>
    api.get<ConsultationCounts>(endpoints.consultations.counts, { params: clean({ doctorId }) }),
  doctors: () => api.get<StaffRef[]>(endpoints.consultations.doctors),
  book: (patientId: string, typeId: string, doctorId: string | null) =>
    api.send<{ consultation: ApiConsultation; bill: ApiBill }>(
      "POST",
      endpoints.consultations.list,
      {
        patientId,
        typeId,
        doctorId,
      },
    ),
  detail: (id: string) => api.get<ApiConsultation>(endpoints.consultations.detail(id)),
  start: (id: string) => api.send<ApiConsultation>("POST", endpoints.consultations.start(id)),
  save: (id: string, body: ConsultationPatch) =>
    api.send<ApiConsultation>("PATCH", endpoints.consultations.detail(id), body),
  complete: (id: string, body: CompleteBody) =>
    api.send<{
      consultation: ApiConsultation;
      pharmacyTask?: ApiPharmacyTask | null;
      labTask?: ApiLabTask | null;
    }>("POST", endpoints.consultations.complete(id), body),
};
