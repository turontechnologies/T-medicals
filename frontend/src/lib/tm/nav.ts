/**
 * Role-based navigation: which menu items a signed-in person sees, where they
 * point, and which item is active for a given path.
 *
 * Author: Adedara Samuel
 */
import type { IconName } from "@/components/tm/icons";
import { routes } from "@/config/routes";

import * as C from "./core";

export interface NavItem {
  id: string;
  label: string;
  icon?: IconName;
  href: string;
  badge?: number | "";
  children?: NavItem[];
}

const queueBadge = () =>
  C.byHosp(C.getState().consultations).filter((c) => c.status === "Waiting" && C.consultVisible(c))
    .length || "";
const pharmBadge = () =>
  C.byHosp(C.getState().pharmacyTasks).filter((t) =>
    ["Processing", "Awaiting doctor"].includes(C.pharmStatus(t)),
  ).length || "";
const labBadge = () =>
  C.byHosp(C.getState().labTasks).filter(
    (t) => t.paidAt && !t.startedAt && C.labStatus(t) === "Pending",
  ).length || "";

export function navItems(): NavItem[] {
  const m = C.me();
  if (!m) return [];
  if (m.kind === "super")
    return [
      { id: "sa-dashboard", label: "Dashboard", icon: "dashboard", href: routes.admin.dashboard },
      {
        id: "hospitals",
        label: "Hospital Management",
        icon: "hospital",
        href: routes.admin.hospitals,
      },
      { id: "sa-finance", label: "Finance", icon: "wallet", href: routes.admin.finance },
      { id: "sa-settings", label: "Settings", icon: "settings", href: routes.admin.settings },
    ];
  const items: NavItem[] = [
    { id: "dashboard", label: "Dashboard", icon: "dashboard", href: routes.dashboard },
  ];
  if (C.can("patients"))
    items.push({ id: "patients", label: "Patients", icon: "users", href: routes.patients });
  if (C.can("consultation"))
    items.push({
      id: "consultation",
      label: "Consultation",
      icon: "stethoscope",
      href: routes.consultation,
      badge: queueBadge(),
    });
  if (C.can("pharmacy"))
    items.push({
      id: "pharmacy",
      label: "Pharmacy",
      icon: "pill",
      href: routes.pharmacy,
      children: [
        { id: "pharmacy", label: "Tasks", href: routes.pharmacy, badge: pharmBadge() },
        { id: "pharmacy-inventory", label: "Inventory", href: routes.pharmacyInventory },
      ],
    });
  if (C.can("laboratory"))
    items.push({
      id: "laboratory",
      label: "Laboratory",
      icon: "flask",
      href: routes.laboratory,
      badge: labBadge(),
    });
  if (C.can("finance"))
    items.push({
      id: "finance",
      label: "Finance",
      icon: "wallet",
      href: routes.finance,
      children: [
        { id: "finance", label: "Overview", href: routes.finance },
        { id: "finance-transactions", label: "Transactions", href: routes.financeTransactions },
      ],
    });
  if (C.can("staff"))
    items.push({ id: "staff", label: "Staff Records", icon: "user-check", href: routes.staff });
  if (C.can("roster"))
    items.push({ id: "roster", label: "Roster", icon: "calendar", href: routes.roster });
  if (C.can("settings"))
    items.push({ id: "settings", label: "Settings", icon: "settings", href: routes.settings });
  return items;
}

/** Which menu item a path belongs to. */
export function activeNav(path: string): string {
  if (path.startsWith("/admin/hospitals") || path.startsWith("/admin/patients")) return "hospitals";
  if (path.startsWith("/admin/finance")) return "sa-finance";
  if (path.startsWith("/admin/settings")) return "sa-settings";
  if (path.startsWith("/admin")) return "sa-dashboard";
  if (path.startsWith("/pharmacy/inventory")) return "pharmacy-inventory";
  if (path.startsWith("/finance/transactions") || path.startsWith("/finance/bills"))
    return "finance-transactions";
  const first = path.split("/")[1] || "dashboard";
  return first === "notifications" ? "" : first;
}

/** Hospital staff live at the root; T-Medical admins under /admin; notifications are for everyone. */
export const isAdminPath = (path: string) => path === "/admin" || path.startsWith("/admin/");
export const isSharedPath = (path: string) => path.startsWith("/notifications");

export const homeFor = (kind: "super" | "staff") =>
  kind === "super" ? routes.admin.dashboard : routes.dashboard;

/** The sidebar's "Switch role (preview)" list. */
export const DEMO: ["super" | "staff", string, string, string, IconName][] = [
  ["super", "SA-001", "Super Admin", "Manages hospitals on the platform", "hospital"],
  ["staff", "HSH-ST001", "Hospital Admin", "Global admin, sees everything", "shield"],
  ["staff", "HSH-ST002", "Receptionist", "Registers patients, books and takes payments", "users"],
  ["staff", "HSH-ST003", "Doctor", "Consultation queue and clinical notes", "stethoscope"],
  ["staff", "HSH-ST005", "Pharmacist", "Prescriptions, dispensing and stock", "pill"],
  ["staff", "HSH-ST006", "Lab Scientist", "Investigations and results", "flask"],
  ["staff", "HSH-ST007", "Accountant", "Bills, payments and refunds", "wallet"],
];
