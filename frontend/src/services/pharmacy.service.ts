/**
 * Pharmacy API: prescription tasks and drug inventory (contract §7).
 *
 * Author: Adedara Samuel
 */
import { api } from "@/lib/api/client";
import { endpoints } from "@/lib/api/endpoints";
import type {
  ApiDrug,
  ApiPharmacyTask,
  DrugBody,
  DrugSummary,
  Page,
  PharmacyCounts,
  PharmacyTaskRow,
  PharmacyView,
} from "@/types/api-models";
import type { StockStatus } from "@/types/domain";

import { clean } from "./platform.service";

export interface DrugFilters {
  q?: string;
  category?: string;
  stock?: StockStatus | "";
  inStock?: boolean;
  page?: number;
  size?: number;
}

export const pharmacyService = {
  tasks: (f: { view?: PharmacyView; q?: string; page?: number; size?: number } = {}) =>
    api.get<Page<PharmacyTaskRow>>(endpoints.pharmacy.tasks, { params: clean(f) }),
  counts: () => api.get<PharmacyCounts>(endpoints.pharmacy.counts),
  task: (id: string) => api.get<ApiPharmacyTask>(endpoints.pharmacy.task(id)),
  setBillQty: (id: string, i: number, billQty: number, reason: string) =>
    api.send<ApiPharmacyTask>("PUT", endpoints.pharmacy.billQuantity(id, i), { billQty, reason }),
  proposeSubstitute: (id: string, i: number, drugId: string, reason: string) =>
    api.send<ApiPharmacyTask>("POST", endpoints.pharmacy.substitution(id, i), { drugId, reason }),
  decideSubstitute: (id: string, i: number, approve: boolean) =>
    api.send<ApiPharmacyTask>("POST", endpoints.pharmacy.substitutionDecision(id, i), { approve }),
  dispense: (id: string, quantities: Record<number, number>) =>
    api.send<ApiPharmacyTask>("POST", endpoints.pharmacy.dispense(id), { quantities }),
  cancel: (id: string, reason: string) =>
    api.send<ApiPharmacyTask>("POST", endpoints.pharmacy.cancel(id), { reason }),

  drugs: (f: DrugFilters = {}) =>
    api.get<Page<ApiDrug>>(endpoints.pharmacy.drugs, { params: clean(f) }),
  drugSummary: () => api.get<DrugSummary>(endpoints.pharmacy.drugSummary),
  drug: (id: string) => api.get<ApiDrug>(endpoints.pharmacy.drug(id)),
  saveDrug: (body: DrugBody, id?: string) =>
    id
      ? api.send<ApiDrug>("PUT", endpoints.pharmacy.drug(id), body)
      : api.send<ApiDrug>("POST", endpoints.pharmacy.drugs, body),
  restock: (id: string, qty: number, expiry: string, batch?: string) =>
    api.send<ApiDrug>("POST", endpoints.pharmacy.restock(id), { qty, expiry, batch }),
};
