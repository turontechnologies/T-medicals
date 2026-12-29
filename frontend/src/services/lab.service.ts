/**
 * Laboratory API: lab requests, results and cancellations (contract §8), plus the lab
 * test price list the doctor picks from (§13.3).
 *
 * Author: Adedara Samuel
 */
import { api } from "@/lib/api/client";
import { endpoints } from "@/lib/api/endpoints";
import type {
  ApiLabTask,
  ApiLabTestDef,
  LabCounts,
  LabResultBody,
  LabTaskRow,
  LabView,
  Page,
} from "@/types/api-models";

import { clean } from "./platform.service";

export interface LabFilters {
  view?: LabView;
  q?: string;
  page?: number;
  size?: number;
}

export const labService = {
  tasks: (f: LabFilters = {}) =>
    api.get<Page<LabTaskRow>>(endpoints.laboratory.tasks, { params: clean(f) }),
  counts: () => api.get<LabCounts>(endpoints.laboratory.counts),
  task: (id: string) => api.get<ApiLabTask>(endpoints.laboratory.task(id)),
  start: (id: string) => api.send<ApiLabTask>("POST", endpoints.laboratory.start(id)),
  saveResult: (id: string, i: number, body: LabResultBody) =>
    api.send<ApiLabTask>("PUT", endpoints.laboratory.result(id, i), body),
  cancelTest: (id: string, i: number, reason: string, resolution: "refund" | "credit") =>
    api.send<ApiLabTask>("POST", endpoints.laboratory.cancelTest(id, i), { reason, resolution }),
  complete: (id: string) => api.send<ApiLabTask>("POST", endpoints.laboratory.complete(id)),

  /** Active lab tests, sorted by name. The doctor's picker sends size=100 (§13.3). */
  testCatalog: (f: { q?: string; size?: number } = { size: 100 }) =>
    api.get<Page<ApiLabTestDef>>(endpoints.settings.labTests, { params: clean(f) }),
};
