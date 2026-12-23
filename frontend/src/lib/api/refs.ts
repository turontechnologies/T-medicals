/**
 * The server links records with `{ type, id }` (contract §2) instead of URLs, so routes stay
 * a frontend concern. `refHref` turns one into the page to open.
 *
 * Author: Adedara Samuel
 */
import { routes } from "@/config/routes";
import type { RecordRef } from "@/types/api-models";

export function refHref(ref?: RecordRef | null): string | null {
  if (!ref) return null;
  const id = ref.id ?? "";
  switch (ref.type) {
    case "patient":
      return id ? routes.patient(id) : routes.patients;
    case "consultation":
      return id ? routes.consult(id) : routes.consultation;
    case "pharmacyTask":
      return id ? routes.pharmacyTask(id) : routes.pharmacy;
    case "labTask":
      return id ? routes.labTask(id) : routes.laboratory;
    case "bill":
      return id ? routes.bill(id) : routes.financeTransactions;
    case "inventory":
      return routes.pharmacyInventory;
    case "transactions":
      return routes.financeTransactions;
    case "roster":
      return routes.roster;
    case "staff":
      return id ? routes.staffMember(id) : routes.staff;
    default:
      return null;
  }
}
