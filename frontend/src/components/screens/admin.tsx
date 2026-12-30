"use client";

/**
 * T-Medical platform (Super Admin): dashboard, hospital management (onboard,
 * edit, activate/suspend, per-hospital patients/staff/transactions/logs),
 * read-only patient records, platform finance (commission) and platform settings.
 *
 * Rules (docs/business-rules.md):
 * - Super Admin sees every hospital. Patient records are view-only and every view is logged.
 * - A new hospital starts "Pending"; activating it creates default roles and fees,
 *   the admin accounts, and emails each admin an invitation.
 * - Suspending a hospital blocks its staff from signing in; no data is deleted.
 * - T-Medical earns a commission on each payment (percent with optional cap, or a
 *   fixed fee), stored per transaction as `platformFee` (negative on refunds).
 *
 * Author: Adedara Samuel
 */
import Link from "next/link";
import { type ChangeEvent, type FormEvent, type ReactNode, useState } from "react";

import { AreaChart, BarChart, Donut } from "@/components/tm/charts";
import { DataTable, type Column, usePaging } from "@/components/tm/data-table";
import { Select } from "@/components/tm/fields";
import { Avatar, Badge, EmptyState, Icon } from "@/components/tm/icon";
import { PageSkeleton } from "@/components/tm/loading";
import { confirm, Modal, ModalHead, openDialog, toast } from "@/components/tm/overlay";
import { roleDialog } from "@/components/tm/perm-checklist";
import { ComingSoon, Screen } from "@/components/tm/screen";
import { areaAvailable, isApiMode } from "@/config/data-source";
import { routes } from "@/config/routes";
import { useHospital, useHospitals } from "@/hooks/queries/use-platform";
import { useDebounced } from "@/hooks/use-debounced";
import { ApiError, errorText } from "@/lib/api/api-error";
import { fieldKeys, runApi } from "@/lib/api/run";
import { queryKeys } from "@/lib/query/query-keys";
import { platformService } from "@/services/platform.service";
import type { ApiHospital } from "@/types/api-models";
import * as C from "@/lib/tm/core";
import { cx } from "@/lib/tm/cx";
import {
  ago,
  csv,
  date,
  dateTime,
  download,
  greeting,
  isToday,
  money,
  plural,
} from "@/lib/tm/format";
import { go } from "@/lib/tm/go";
import { setSticky, useSticky } from "@/lib/tm/use-sticky";
import { act, useTM } from "@/lib/tm/use-tm";
import type {
  AuditEntry,
  Commission,
  Hospital,
  HospitalAdminContact,
  HospitalStatus,
  PlatformArea,
  PlatformRole,
  SuperAdmin,
} from "@/types/domain";

import { auditColumns, PageHeader, Panel, Tabs } from "./common";
import { cropPhoto, SplitSection } from "./patient-dialogs";
import { PatientProfile } from "./patients";

/* ------------------------------------------------------------------ */
/* Helpers                                                             */
/* ------------------------------------------------------------------ */

const S = () => C.getState();
const monthStart = () => C.day(new Date(C.now().getFullYear(), C.now().getMonth(), 1));
const yearStart = () => C.day(new Date(C.now().getFullYear(), 0, 1));
const txOf = (h: string, from = "0000") =>
  S().transactions.filter(
    (t) => t.hospitalId === h && t.status === "Successful" && C.day(t.at) >= from,
  );
const collected = (h: string, from?: string) =>
  C.sum(txOf(h, from), (t) => (t.type === "Refund" ? -t.amount : t.amount));
const earned = (h: string, from?: string) => C.sum(txOf(h, from), (t) => t.platformFee || 0);
const colorOf = (h: Hospital) =>
  `--series-${(S().hospitals.findIndex((x) => x.id === h.id) % 5) + 1}`;
const hstats = (h: Hospital) => ({
  patients: S().patients.filter((p) => p.hospitalId === h.id).length,
  staff: S().staff.filter((s) => s.hospitalId === h.id && s.status === "Active").length,
  month: collected(h.id, monthStart()),
  visits: S().consultations.filter((c) => c.hospitalId === h.id && c.status === "Completed").length,
});
const commissionText = () => {
  const cm = S().platform.commission;
  return cm.type === "fixed"
    ? `${money(cm.fixed)} per payment`
    : `${cm.rate}% of each payment${cm.cap ? `, up to ${money(cm.cap)}` : ""}`;
};
const commissionLong = () => {
  const cm = S().platform.commission;
  const on = cm.appliesTo === "Online payments only" ? "every online payment" : "every payment";
  return cm.type === "fixed"
    ? `T-Medical earns a flat ${money(cm.fixed)} on ${on} hospitals receive.`
    : `T-Medical earns ${cm.rate}% of ${on} hospitals receive${cm.cap ? `, capped at ${money(cm.cap)} per payment` : ""}.`;
};

export type RevPeriod = "month" | "year" | "all";
const PERIODS: Record<RevPeriod, [string, () => string]> = {
  month: ["This month", monthStart],
  year: ["This year", yearStart],
  all: ["All time", () => "0000"],
};

export function HospLogo({ h, className = "" }: { h: Hospital; className?: string }) {
  return (
    <span className={cx("hosp-logo", className)}>
      {/* eslint-disable-next-line @next/next/no-img-element -- uploaded data URI */}
      {h.logo ? <img src={h.logo} alt="" /> : h.code}
    </span>
  );
}

export function Kpi({
  label,
  value,
  sub,
}: {
  label: ReactNode;
  value: ReactNode;
  sub?: ReactNode;
}) {
  return (
    <div className="kpi">
      <div className="kpi__label">{label}</div>
      <div className="kpi__value">{value}</div>
      {sub ? <div className="kpi__sub">{sub}</div> : null}
    </div>
  );
}

export function Segmented<K extends string>({
  name,
  value,
  onChange,
  options,
}: {
  name: string;
  value: K;
  onChange: (k: K) => void;
  options: [K, string][];
}) {
  return (
    <div className="segmented" role="radiogroup" aria-label="Period">
      {options.map(([k, l]) => (
        <span key={k} style={{ display: "contents" }}>
          <input
            type="radio"
            name={name}
            id={`${name}-${k}`}
            value={k}
            checked={value === k}
            onChange={() => onChange(k)}
          />
          <label htmlFor={`${name}-${k}`}>{l}</label>
        </span>
      ))}
    </div>
  );
}

export function Search({
  value,
  onChange,
  placeholder,
  icon = "search",
  width = 300,
}: {
  value: string;
  onChange: (v: string) => void;
  placeholder: string;
  icon?: "search" | "receipt";
  width?: number;
}) {
  return (
    <div
      className="input-icon"
      style={{ flex: `0 1 ${width}px`, minWidth: Math.min(200, width - 40) }}
    >
      <Icon name={icon} className="icon--sm" />
      <input
        className="input"
        placeholder={placeholder}
        value={value}
        onChange={(e) => onChange(e.target.value)}
      />
    </div>
  );
}

/** The design's hospital columns, from the server's `stats` (contract §16.2). */
export function apiHospCols(compact: boolean): Column<ApiHospital>[] {
  const st = (h: ApiHospital) => h.stats ?? { staff: 0 };
  return [
    {
      key: "n",
      label: "Hospital",
      render: (h) => (
        <div className="member-cell">
          <HospLogo h={h as unknown as Hospital} className="hosp-logo--sm" />
          <div className="member-cell__text">
            <b>{h.name}</b>
            <div className="member-cell__meta">
              {h.city}, {h.state}
            </div>
          </div>
        </div>
      ),
    },
    ...(compact
      ? []
      : [
          { key: "c", label: "Code", className: "nowrap", render: (h: ApiHospital) => h.code },
          {
            key: "t",
            label: "Type",
            className: "nowrap",
            render: (h: ApiHospital) => h.type || "",
          },
        ]),
    {
      key: "p",
      label: "Patients",
      className: "num nowrap",
      render: (h) => (st(h).patients ?? 0).toLocaleString(),
    },
    ...(compact
      ? []
      : [
          {
            key: "s",
            label: "Staff",
            className: "num nowrap",
            render: (h: ApiHospital) => st(h).staff,
          },
          {
            key: "r",
            label: "Collected this month",
            className: "num nowrap",
            render: (h: ApiHospital) => money(st(h).collectedThisMonth ?? 0),
          },
        ]),
    {
      key: "e",
      label: compact ? "Revenue" : "Our revenue this month",
      className: "num nowrap",
      render: (h) => money(st(h).commissionThisMonth ?? 0),
    },
    ...(compact
      ? []
      : [
          {
            key: "o",
            label: "Onboarded",
            className: "nowrap",
            render: (h: ApiHospital) => date(h.createdAt),
          },
        ]),
    { key: "st", label: "Status", className: "nowrap", render: (h) => <Badge status={h.status} /> },
  ];
}

function hospCols(compact: boolean): Column<Hospital>[] {
  return [
    {
      key: "n",
      label: "Hospital",
      render: (h) => (
        <div className="member-cell">
          <HospLogo h={h} className="hosp-logo--sm" />
          <div className="member-cell__text">
            <b>{h.name}</b>
            <div className="member-cell__meta">
              {h.city}, {h.state}
            </div>
          </div>
        </div>
      ),
    },
    ...(compact
      ? []
      : [
          { key: "c", label: "Code", className: "nowrap", render: (h: Hospital) => h.code },
          { key: "t", label: "Type", className: "nowrap", render: (h: Hospital) => h.type || "" },
        ]),
    { key: "p", label: "Patients", className: "num nowrap", render: (h) => hstats(h).patients },
    ...(compact
      ? []
      : [
          {
            key: "s",
            label: "Staff",
            className: "num nowrap",
            render: (h: Hospital) => hstats(h).staff,
          },
          {
            key: "r",
            label: "Collected this month",
            className: "num nowrap",
            render: (h: Hospital) => money(hstats(h).month),
          },
        ]),
    {
      key: "e",
      label: compact ? "Revenue" : "Our revenue this month",
      className: "num nowrap",
      render: (h) => money(earned(h.id, monthStart())),
    },
    ...(compact
      ? []
      : [
          {
            key: "o",
            label: "Onboarded",
            className: "nowrap",
            render: (h: Hospital) => date(h.createdAt),
          },
        ]),
    { key: "st", label: "Status", className: "nowrap", render: (h) => <Badge status={h.status} /> },
  ];
}

export const hospTab = (id: string, tab: HTab) => setSticky(`sa.htab.${id}`, tab);

/* ------------------------------------------------------------------ */
/* Dashboard                                                           */
/* ------------------------------------------------------------------ */

export function AdminDashboardScreen() {
  useTM();
  return (
    <Screen title="Dashboard">{isApiMode ? <ApiAdminDashboard /> : <AdminDashboard />}</Screen>
  );
}

/**
 * API mode dashboard, built from the hospitals list until GET /platform/dashboard (§16.1) ships:
 * hospital counts, the pending-activation callout and the hospitals panel.
 */
function ApiAdminDashboard() {
  const all = useHospitals({ size: 100 });
  const hs = all.data?.content ?? [];
  const total = all.data?.totalElements ?? 0;
  const active = hs.filter((h) => h.status === "Active").length;
  const pend = hs.filter((h) => h.status === "Pending");
  const suspended = hs.filter((h) => h.status === "Suspended").length;
  const canOnboard = C.areaLevel("hospitals") >= 2;
  return (
    <>
      <PageHeader title={greeting(C.me()?.name)} lede="Every hospital on T-Medical, at a glance.">
        {canOnboard ? (
          <button className="btn btn--primary" type="button" onClick={() => onboardDialog()}>
            <Icon name="plus" className="icon--sm" />
            Onboard hospital
          </button>
        ) : null}
      </PageHeader>
      {all.isError ? <LoadError error={all.error} retry={() => all.refetch()} /> : null}
      {pend.length ? (
        <div className="callout callout--warning">
          <Icon name="clock" className="icon--sm" />{" "}
          <span>
            {plural(pend.length, "hospital")} waiting for activation:{" "}
            {pend.map((h, i) => (
              <span key={h.id}>
                {i ? ", " : ""}
                <Link href={routes.admin.hospital(h.id)}>{h.name}</Link>
              </span>
            ))}
          </span>
        </div>
      ) : null}
      <div className="stat-tiles">
        <Tile
          label="Registered hospitals"
          value={all.isPending ? "…" : total}
          sub={`${pend.length} pending · ${suspended} suspended`}
          icon="hospital"
        />
        <Tile
          label="Active hospitals"
          value={all.isPending ? "…" : active}
          sub={`${Math.round((active / Math.max(1, total)) * 100)}% of registered`}
          icon="check-circle"
          cls="chip-icon--info"
        />
        <Tile
          label="Active staff"
          value={all.isPending ? "…" : C.sum(hs, (h) => h.stats?.staff ?? 0).toLocaleString()}
          sub="Across active hospitals"
          icon="users"
          cls="chip-icon--violet"
        />
      </div>
      <Panel>
        <div className="panel__title-row">
          <h3 className="panel__title">Hospitals</h3>
          <Link
            className="link-cta"
            href={routes.admin.hospitals}
            style={{ fontSize: "var(--fs-sm)" }}
          >
            Manage <Icon name="arrow-right" className="icon--sm" />
          </Link>
        </div>
        <div style={{ marginTop: 14 }}>
          <DataTable
            rows={hs}
            loading={all.isPending}
            pageSize={6}
            className="table--clickable table--fit"
            onRowClick={(h) => go(routes.admin.hospital(h.id))}
            columns={apiHospCols(true)}
            empty={{
              title: "No hospitals yet",
              text: "Onboard the first hospital to get started.",
            }}
          />
        </div>
      </Panel>
    </>
  );
}

/** A failed list or record load, with a retry button. */
export function LoadError({ error, retry }: { error: unknown; retry: () => void }) {
  return (
    <div className="callout callout--danger" role="alert">
      <Icon name="alert" className="icon--sm" /> <span>{errorText(error)}</span>
      <button
        className="btn btn--secondary btn--sm"
        type="button"
        style={{ marginLeft: "auto" }}
        onClick={retry}
      >
        Try again
      </button>
    </div>
  );
}

export function Tile({
  label,
  value,
  sub,
  icon,
  cls = "",
}: {
  label: string;
  value: ReactNode;
  sub: ReactNode;
  icon: "hospital" | "check-circle" | "users" | "wallet";
  cls?: string;
}) {
  return (
    <div className="stat-tile">
      <span className={cx("chip-icon", cls)}>
        <Icon name={icon} />
      </span>
      <div>
        <div className="stat-tile__label">{label}</div>
        <div className="stat-tile__value">{value}</div>
        <div className="stat-tile__sub">{sub}</div>
      </div>
    </div>
  );
}

function AdminDashboard() {
  const hs = S().hospitals;
  const active = hs.filter((h) => h.status === "Active");
  const pend = hs.filter((h) => h.status === "Pending");
  const [rev, setRev] = useSticky<RevPeriod>("sa.rev", "month");
  const from = PERIODS[rev][1]();
  return (
    <>
      <PageHeader title={greeting(C.me()?.name)} lede="Every hospital on T-Medical, at a glance.">
        <button className="btn btn--primary" type="button" onClick={() => onboardDialog()}>
          <Icon name="plus" className="icon--sm" />
          Onboard hospital
        </button>
      </PageHeader>
      {pend.length ? (
        <div className="callout callout--warning">
          <Icon name="clock" className="icon--sm" />{" "}
          <span>
            {plural(pend.length, "hospital")} waiting for activation:{" "}
            {pend.map((h, i) => (
              <span key={h.id}>
                {i ? ", " : ""}
                <Link href={routes.admin.hospital(h.id)}>{h.name}</Link>
              </span>
            ))}
          </span>
        </div>
      ) : null}
      <div className="stat-tiles">
        <Tile
          label="Registered hospitals"
          value={hs.length}
          sub={`${pend.length} pending · ${hs.filter((h) => h.status === "Suspended").length} suspended`}
          icon="hospital"
        />
        <Tile
          label="Active hospitals"
          value={active.length}
          sub={`${Math.round((active.length / Math.max(1, hs.length)) * 100)}% of registered`}
          icon="check-circle"
          cls="chip-icon--info"
        />
        <Tile
          label="Patients on the platform"
          value={S().patients.length.toLocaleString()}
          sub={`${S().patients.filter((p) => isToday(p.createdAt)).length} registered today`}
          icon="users"
          cls="chip-icon--violet"
        />
        <Tile
          label="Our revenue this month"
          value={money(C.sum(hs, (h) => earned(h.id, monthStart())))}
          sub={commissionText()}
          icon="wallet"
          cls="chip-icon--warning"
        />
      </div>
      <div className="dash-cols">
        <Panel>
          <div className="panel__title-row">
            <h3 className="panel__title">Hospitals</h3>
            <Link
              className="link-cta"
              href={routes.admin.hospitals}
              style={{ fontSize: "var(--fs-sm)" }}
            >
              Manage <Icon name="arrow-right" className="icon--sm" />
            </Link>
          </div>
          <div style={{ marginTop: 14 }}>
            <DataTable
              rows={hs}
              pageSize={6}
              className="table--clickable table--fit"
              onRowClick={(h) => go(routes.admin.hospital(h.id))}
              columns={hospCols(true)}
            />
          </div>
        </Panel>
        <Panel>
          <div className="chart-head">
            <div>
              <h3 className="panel__title">Revenue by hospital</h3>
              <p className="text-2" style={{ fontSize: "var(--fs-sm)", marginTop: 2 }}>
                Commission T-Medical has earned from each hospital
              </p>
            </div>
          </div>
          <div style={{ marginTop: 14 }}>
            <Segmented
              name="rev"
              value={rev}
              onChange={setRev}
              options={(Object.keys(PERIODS) as RevPeriod[]).map((k) => [k, PERIODS[k][0]])}
            />
          </div>
          <Donut
            centerLabel={PERIODS[rev][0]}
            items={hs
              .map((h) => ({ label: h.name, value: earned(h.id, from), color: colorOf(h) }))
              .sort((a, b) => b.value - a.value)}
          />
        </Panel>
      </div>
    </>
  );
}

/* ------------------------------------------------------------------ */
/* Hospitals                                                           */
/* ------------------------------------------------------------------ */

export function HospitalsScreen() {
  useTM();
  return isApiMode ? <ApiHospitalsScreen /> : <DemoHospitalsScreen />;
}

function ApiHospitalsScreen() {
  const [f, setF] = useSticky("sa.hosp", { q: "", st: "" });
  const q = useDebounced(f.q.trim());
  const paging = usePaging(`${q}|${f.st}`);
  const list = useHospitals({
    q,
    status: f.st as HospitalStatus | "",
    page: paging.apiPage,
    size: paging.size,
  });
  return (
    <Screen title="Hospital Management">
      <PageHeader
        title="Hospitals"
        lede="Each hospital works in its own space. Staff never see another hospital’s records."
      >
        {C.areaLevel("hospitals") >= 2 ? (
          <button className="btn btn--primary" type="button" onClick={() => onboardDialog()}>
            <Icon name="plus" className="icon--sm" />
            Onboard hospital
          </button>
        ) : null}
      </PageHeader>
      <section className="panel">
        <div className="table-toolbar__filters">
          <Search
            value={f.q}
            onChange={(v) => setF({ ...f, q: v })}
            placeholder="Search name, code or city"
          />
          <Select
            aria-label="Status"
            style={{ width: "auto" }}
            value={f.st}
            onChange={(v) => setF({ ...f, st: v })}
            options={[{ value: "", label: "All statuses" }, "Active", "Pending", "Suspended"]}
          />
        </div>
        {list.isError ? (
          <div style={{ marginTop: 16 }}>
            <LoadError error={list.error} retry={() => list.refetch()} />
          </div>
        ) : null}
        <div style={{ marginTop: 16 }}>
          <DataTable
            rows={list.data?.content ?? []}
            loading={list.isPending}
            server={paging.server(list.data?.totalElements ?? 0)}
            className="table--clickable"
            onRowClick={(h) => go(routes.admin.hospital(h.id))}
            columns={apiHospCols(false)}
            empty={{ title: "No hospitals match", text: "Try a different search or status." }}
          />
        </div>
      </section>
    </Screen>
  );
}

function DemoHospitalsScreen() {
  const [f, setF] = useSticky("sa.hosp", { q: "", st: "" });
  const q = f.q.toLowerCase();
  const rows = S().hospitals.filter(
    (h) =>
      (!q || (h.name + h.code + h.city).toLowerCase().includes(q)) && (!f.st || h.status === f.st),
  );
  return (
    <Screen title="Hospital Management">
      <PageHeader
        title="Hospitals"
        lede="Each hospital works in its own space. Staff never see another hospital’s records."
      >
        <button className="btn btn--primary" type="button" onClick={() => onboardDialog()}>
          <Icon name="plus" className="icon--sm" />
          Onboard hospital
        </button>
      </PageHeader>
      <section className="panel">
        <div className="table-toolbar__filters">
          <Search
            value={f.q}
            onChange={(v) => setF({ ...f, q: v })}
            placeholder="Search name, code or city"
          />
          <Select
            aria-label="Status"
            style={{ width: "auto" }}
            value={f.st}
            onChange={(v) => setF({ ...f, st: v })}
            options={[{ value: "", label: "All statuses" }, "Active", "Pending", "Suspended"]}
          />
        </div>
        <div style={{ marginTop: 16 }}>
          <DataTable
            rows={rows}
            resetKey={JSON.stringify(f)}
            pageSize={10}
            className="table--clickable"
            onRowClick={(h) => go(routes.admin.hospital(h.id))}
            columns={hospCols(false)}
            empty={{ title: "No hospitals match", text: "Try a different search or status." }}
          />
        </div>
      </section>
    </Screen>
  );
}

/* ---------- Hospital form (onboarding step 1, Edit details) ---------- */

const TYPES = [
  "General hospital",
  "Specialist hospital",
  "Clinic",
  "Teaching hospital",
  "Maternity",
];
export const CURRENCIES = [
  { value: "NGN", label: "NGN · Nigerian naira (₦)" },
  { value: "GHS", label: "GHS · Ghanaian cedi (GH₵)" },
  { value: "KES", label: "KES · Kenyan shilling (KSh)" },
  { value: "USD", label: "USD · US dollar ($)" },
];
export const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

type HKey =
  | "name"
  | "code"
  | "type"
  | "reg"
  | "beds"
  | "email"
  | "phone"
  | "website"
  | "address"
  | "city"
  | "state"
  | "currency";
type HForm = Record<HKey, string>;
const H_REQUIRED: HKey[] = ["name", "code", "reg", "email", "phone", "address", "city", "state"];

const toForm = (h?: Partial<Hospital>): HForm => ({
  name: h?.name || "",
  code: h?.code || "",
  type: h?.type || TYPES[0],
  reg: h?.reg || "",
  beds: h?.beds ? String(h.beds) : "",
  email: h?.email || "",
  phone: h?.phone || "",
  website: h?.website || "",
  address: h?.address || "",
  city: h?.city || "",
  state: h?.state || "",
  currency: h?.currency || "NGN",
});

/** The form as the API body (contract §16.2). `code` is set once, at onboarding. */
const hospitalBody = (v: HForm) => ({
  name: v.name.trim(),
  type: v.type,
  reg: v.reg.trim(),
  beds: +v.beds || 0,
  email: v.email.trim(),
  phone: v.phone.trim(),
  website: v.website.trim(),
  address: v.address.trim(),
  city: v.city.trim(),
  state: v.state.trim(),
  currency: v.currency,
});

/** Required/email checks; returns the invalid keys and a message. */
function checkHospital(v: HForm): [HKey[], string] {
  const miss = H_REQUIRED.filter((k) => !v[k].trim());
  if (miss.length) return [miss, "Fill in the highlighted fields."];
  if (!EMAIL.test(v.email.trim())) return [["email"], "Check the highlighted email address."];
  return [[], ""];
}

function HospitalFields({
  v,
  setV,
  bad,
  logo,
  setLogo,
  editing,
}: {
  v: HForm;
  setV: (v: HForm) => void;
  bad: string[];
  logo?: string;
  setLogo: (l: string) => void;
  editing?: boolean;
}) {
  const f = (k: HKey, label: string, ph: string, type = "text", req = true) => (
    <label className="field">
      <span className="field__label">
        {label} {req ? <span className="req">*</span> : <span className="text-3">(optional)</span>}
      </span>
      <input
        className={cx("input", bad.includes(k) && "is-invalid")}
        type={type}
        min={type === "number" ? 0 : undefined}
        placeholder={ph}
        value={v[k]}
        onChange={(e) => setV({ ...v, [k]: e.target.value })}
      />
    </label>
  );
  async function onLogo(e: ChangeEvent<HTMLInputElement>) {
    const file = e.target.files?.[0];
    if (!file) return;
    if (file.size > 2 * 1024 * 1024) return toast("Use a logo under 2 MB.", { tone: "danger" });
    if (file.type === "image/svg+xml") {
      const rd = new FileReader();
      rd.onload = () => setLogo(rd.result as string);
      rd.readAsDataURL(file);
      return;
    }
    setLogo(await cropPhoto(file));
  }
  return (
    <>
      <SplitSection
        title="Hospital details"
        text="Who the hospital is. The logo appears on receipts, bills and the hospital’s workspace."
      >
        <div className="logo-pick">
          <span className="hosp-logo hosp-logo--xl">
            {/* eslint-disable-next-line @next/next/no-img-element -- uploaded data URI */}
            {logo ? <img src={logo} alt="" /> : <Icon name="hospital" className="icon--lg" />}
          </span>
          <div>
            <label className="btn btn--secondary btn--sm">
              <Icon name="upload" className="icon--sm" />
              {logo ? "Change logo" : "Upload logo"}
              <input
                type="file"
                accept="image/png,image/jpeg,image/svg+xml"
                className="sr-only"
                onChange={onLogo}
              />
            </label>
            <p className="field__hint" style={{ marginTop: 6 }}>
              Square PNG, JPG or SVG, under 2 MB.
            </p>
          </div>
        </div>
        <div className="form-grid form-grid--2">
          {f("name", "Hospital name", "e.g. Riverside Specialist Hospital")}
          {editing ? (
            <div className="field">
              <span className="field__label">Short code</span>
              <div className="readout">{v.code}</div>
              <span className="field__hint">Used in patient IDs, so it can’t change.</span>
            </div>
          ) : (
            <label className="field">
              <span className="field__label">
                Short code <span className="req">*</span>
              </span>
              <input
                className={cx("input", bad.includes("code") && "is-invalid")}
                maxLength={4}
                style={{ textTransform: "uppercase" }}
                placeholder="RSH"
                value={v.code}
                onChange={(e) => setV({ ...v, code: e.target.value })}
              />
              <span className="field__hint">2 to 4 letters, used in patient IDs.</span>
            </label>
          )}
          <label className="field">
            <span className="field__label">
              Type <span className="req">*</span>
            </span>
            <Select value={v.type} onChange={(x) => setV({ ...v, type: x })} options={TYPES} />
          </label>
          {f("reg", "Registration / licence number", "e.g. LSMOH/HF/2024/0123")}
          {f("beds", "Number of beds", "e.g. 40", "number", false)}
        </div>
      </SplitSection>
      <SplitSection
        title="Contact"
        text="How T-Medical and patients reach the hospital. Shown on receipts."
      >
        <div className="form-grid form-grid--2">
          {f("email", "Hospital email", "e.g. info@hospital.ng", "email")}
          {f("phone", "Phone", "e.g. 0801 234 5678", "tel")}
        </div>
        {f("website", "Website", "e.g. https://hospital.ng", "url", false)}
      </SplitSection>
      <SplitSection
        title="Address and currency"
        text="Where the hospital is, and the currency its bills and payments use."
      >
        {f("address", "Street address", "Street address")}
        <div className="form-grid form-grid--2">
          {f("city", "City", "e.g. Ikeja")}
          {f("state", "State", "e.g. Lagos")}
        </div>
        <label className="field">
          <span className="field__label">
            Currency <span className="req">*</span>
          </span>
          <Select
            value={v.currency}
            onChange={(x) => setV({ ...v, currency: x })}
            options={CURRENCIES}
          />
        </label>
      </SplitSection>
    </>
  );
}

/* ---------- Onboarding wizard: 1 hospital details, 2 admins ---------- */

export function onboardDialog() {
  return openDialog((done) => <OnboardDialog done={() => done(undefined)} />);
}

type AdminDraft = { name: string; email: string; phone: string; title: string };

function OnboardDialog({ done }: { done: () => void }) {
  const [step, setStep] = useState<1 | 2>(1);
  const [v, setV] = useState<HForm>(toForm());
  const [logo, setLogo] = useState<string | undefined>();
  const [admins, setAdmins] = useState<AdminDraft[]>([
    { name: "", email: "", phone: "", title: "Hospital Administrator" },
  ]);
  const [bad, setBad] = useState<string[]>([]);
  const [err, setErr] = useState("");
  const [busy, setBusy] = useState(false);
  const setA = (i: number, k: keyof AdminDraft, x: string) =>
    setAdmins(admins.map((a, j) => (j === i ? { ...a, [k]: x } : a)));

  async function onboardApi() {
    setBusy(true);
    const h = await runApi(
      () =>
        platformService.onboard({
          ...hospitalBody(v),
          code: v.code,
          logo,
          admins: admins.map((a) => ({
            name: a.name.trim(),
            email: a.email.trim().toLowerCase(),
            phone: a.phone.trim(),
            title: a.title.trim() || "Hospital Administrator",
          })),
        }),
      {
        invalidate: [queryKeys.platform.all],
        success: (x) => `${x.name} added as Pending. Activate it to send the admin invitations.`,
        onFieldErrors: (fields) => {
          const keys = fieldKeys(fields, "admins");
          setBad(keys);
          setErr(Object.values(fields)[0]);
          // a hospital field failed: go back to step 1 so it is visible
          if (keys.some((k) => !/^\d+\./.test(k))) setStep(1);
        },
        onError: (e) => {
          setErr(e.message);
          if (e.status === 409 && /code/i.test(e.message)) {
            setBad(["code"]);
            setStep(1);
          }
        },
      },
    );
    setBusy(false);
    if (h) {
      done();
      go(routes.admin.hospital(h.id));
    }
  }

  function submit(e: FormEvent) {
    e.preventDefault();
    if (step === 1) {
      const [b, msg] = checkHospital(v);
      setBad(b);
      if (msg) return setErr(msg);
      const code = v.code.trim().toUpperCase();
      if (!/^[A-Z]{2,4}$/.test(code)) {
        setBad(["code"]);
        return setErr("Use 2 to 4 letters for the short code.");
      }
      if (!isApiMode && S().hospitals.some((h) => h.code === code)) {
        setBad(["code"]);
        return setErr(`The code ${code} is already used by another hospital.`);
      }
      setV({ ...v, code });
      setErr("");
      return setStep(2);
    }
    const b: string[] = [];
    admins.forEach((a, i) => {
      (["name", "email", "phone"] as const).forEach((k) => !a[k].trim() && b.push(`${i}.${k}`));
      if (a.email.trim() && !EMAIL.test(a.email.trim())) b.push(`${i}.email`);
    });
    setBad(b);
    if (b.length) return setErr("Fill in the highlighted fields.");
    const emails = admins.map((a) => a.email.trim().toLowerCase());
    if (new Set(emails).size !== emails.length)
      return setErr("Each admin needs a different email.");
    setErr("");
    if (isApiMode) return void onboardApi();
    const h = act(
      () =>
        C.onboardHospital({
          name: v.name.trim(),
          code: v.code,
          type: v.type,
          reg: v.reg.trim(),
          beds: +v.beds || 0,
          email: v.email.trim(),
          phone: v.phone.trim(),
          website: v.website.trim(),
          address: v.address.trim(),
          city: v.city.trim(),
          state: v.state.trim(),
          currency: v.currency,
          logo,
          admins: admins.map((a) => ({
            name: a.name.trim(),
            email: a.email.trim().toLowerCase(),
            phone: a.phone.trim(),
            title: a.title.trim() || "Hospital Administrator",
          })),
        }),
      (x: Hospital) => `${x.name} added as Pending. Activate it to send the admin invitations.`,
    );
    if (h) {
      done();
      go(routes.admin.hospital(h.id));
    }
  }

  return (
    <Modal className="modal modal--split" onClose={done}>
      <form noValidate style={{ display: "contents" }} onSubmit={submit}>
        <ModalHead
          title="Onboard a hospital"
          sub={
            step === 1
              ? "Step 1 of 2 · Who the hospital is"
              : "Step 2 of 2 · Who will run it on T-Medical"
          }
          onClose={done}
        />
        <div className="modal__body form-grid">
          <div className="wiz-steps">
            {(
              [
                ["Hospital details", 1],
                ["Hospital admins", 2],
              ] as const
            ).map(([l, n], i) => (
              <span key={n} style={{ display: "contents" }}>
                {i ? <span className="wiz-line" /> : null}
                <span className={cx("wiz-step", step === n && "is-current", step > n && "is-done")}>
                  <span className="wiz-step__n">{step > n ? <Icon name="check" /> : n}</span>
                  {l}
                </span>
              </span>
            ))}
          </div>
          {step === 1 ? (
            <HospitalFields v={v} setV={setV} bad={bad} logo={logo} setLogo={setLogo} />
          ) : (
            <>
              <SplitSection
                title="Hospital"
                text="You’re choosing who will run this hospital on T-Medical."
              >
                <div className="review-box">
                  <span className="hosp-logo">
                    {/* eslint-disable-next-line @next/next/no-img-element -- uploaded data URI */}
                    {logo ? <img src={logo} alt="" /> : v.code}
                  </span>
                  <div>
                    <b>{v.name}</b>
                    <div className="text-2" style={{ fontSize: "var(--fs-sm)" }}>
                      {v.type} · {v.city}, {v.state} · {v.currency}
                    </div>
                  </div>
                </div>
              </SplitSection>
              <SplitSection
                title="Hospital admins"
                text="Admins get full access to the hospital. Add at least one. When you activate the hospital, each admin is emailed a link to set their password."
              >
                {admins.map((a, i) => (
                  <div key={i} className="admin-block">
                    <div className="admin-block__head">
                      <span>
                        Admin {i + 1}
                        {i === 0 ? (
                          <span className="text-3" style={{ fontWeight: 500 }}>
                            {" "}
                            · required
                          </span>
                        ) : null}
                      </span>
                      {i ? (
                        <button
                          className="btn btn--ghost btn--sm"
                          type="button"
                          onClick={() => setAdmins(admins.filter((_, j) => j !== i))}
                        >
                          <Icon name="trash" className="icon--sm" />
                          Remove
                        </button>
                      ) : null}
                    </div>
                    <div className="form-grid form-grid--2">
                      {(
                        [
                          ["name", "Full name", "e.g. Adaobi Nwankwo", "text", true],
                          ["email", "Email", "e.g. adaobi@hospital.ng", "email", true],
                          ["phone", "Phone", "e.g. 0803 123 4567", "tel", true],
                          ["title", "Job title", "e.g. Hospital Administrator", "text", false],
                        ] as const
                      ).map(([k, l, ph, type, req]) => (
                        <label key={k} className="field">
                          <span className="field__label">
                            {l}{" "}
                            {req ? (
                              <span className="req">*</span>
                            ) : (
                              <span className="text-3">(optional)</span>
                            )}
                          </span>
                          <input
                            className={cx("input", bad.includes(`${i}.${k}`) && "is-invalid")}
                            type={type}
                            placeholder={ph}
                            value={a[k]}
                            onChange={(e) => setA(i, k, e.target.value)}
                          />
                        </label>
                      ))}
                    </div>
                  </div>
                ))}
                <button
                  className="link-cta"
                  type="button"
                  style={{ justifySelf: "start" }}
                  onClick={() =>
                    setAdmins([...admins, { name: "", email: "", phone: "", title: "" }])
                  }
                >
                  <Icon name="plus" className="icon--sm" />
                  Add another admin
                </button>
              </SplitSection>
            </>
          )}
          <span className="field__error">{err}</span>
        </div>
        <div className="modal__foot">
          {step === 1 ? (
            <>
              <button className="btn btn--secondary" type="button" onClick={done}>
                Cancel
              </button>
              <button className="btn btn--primary" type="submit">
                Continue <Icon name="arrow-right" className="icon--sm" />
              </button>
            </>
          ) : (
            <>
              <button className="btn btn--secondary" type="button" onClick={() => setStep(1)}>
                <Icon name="arrow-left" className="icon--sm" />
                Back
              </button>
              <button className="btn btn--primary" type="submit" disabled={busy}>
                {busy ? "Adding…" : "Add hospital"}
              </button>
            </>
          )}
        </div>
      </form>
    </Modal>
  );
}

export function editHospitalDialog(h: Hospital | ApiHospital) {
  return openDialog((done) => (
    <EditHospitalDialog h={h as Hospital} done={() => done(undefined)} />
  ));
}

function EditHospitalDialog({ h, done }: { h: Hospital; done: () => void }) {
  const [v, setV] = useState<HForm>(toForm(h));
  const [logo, setLogo] = useState<string | undefined>(h.logo);
  const [bad, setBad] = useState<string[]>([]);
  const [err, setErr] = useState("");
  const [busy, setBusy] = useState(false);

  async function saveApi() {
    setBusy(true);
    const r = await runApi(
      () => platformService.update(h.id, { ...hospitalBody(v), logo: logo ?? "" }),
      {
        invalidate: [queryKeys.platform.all],
        success: "Hospital details saved.",
        onFieldErrors: (fields) => {
          setBad(Object.keys(fields));
          setErr(Object.values(fields)[0]);
        },
        onError: (e) => setErr(e.message),
      },
    );
    setBusy(false);
    if (r) done();
  }

  return (
    <Modal className="modal modal--split" onClose={done}>
      <form
        noValidate
        style={{ display: "contents" }}
        onSubmit={(e) => {
          e.preventDefault();
          const [b, msg] = checkHospital(v);
          setBad(b);
          if (msg) return setErr(msg);
          setErr("");
          if (isApiMode) return void saveApi();
          const { code: _code, beds, ...rest } = v;
          void _code;
          if (
            act(
              () =>
                C.saveHospitalDetails(h.id, {
                  ...rest,
                  beds: +beds || 0,
                  logo,
                } as Partial<Hospital>),
              "Hospital details saved.",
            ) !== null
          )
            done();
        }}
      >
        <ModalHead
          title="Edit hospital details"
          sub={`${h.name} · Changes are recorded in the activity log.`}
          onClose={done}
        />
        <div className="modal__body form-grid">
          <HospitalFields v={v} setV={setV} bad={bad} logo={logo} setLogo={setLogo} editing />
          <span className="field__error">{err}</span>
        </div>
        <div className="modal__foot">
          <button className="btn btn--secondary" type="button" onClick={done}>
            Cancel
          </button>
          <button className="btn btn--primary" type="submit" disabled={busy}>
            {busy ? "Saving…" : "Save changes"}
          </button>
        </div>
      </form>
    </Modal>
  );
}

/* ---------- Hospital page ---------- */

export type HTab = "details" | "patients" | "staff" | "transactions" | "logs";
export const HTABS: [HTab, string][] = [
  ["details", "Hospital details"],
  ["patients", "Patients"],
  ["staff", "Staff"],
  ["transactions", "Transactions"],
  ["logs", "Activity Logs"],
];

export function HospitalScreen({ id }: { id: string }) {
  useTM();
  if (isApiMode) return <ApiHospitalScreen id={id} />;
  return (
    <Screen title={C.getState().hospitals.find((h) => h.id === id)?.name || "Hospital"}>
      <HospitalPage id={id} />
    </Screen>
  );
}

export function HospitalNotFound() {
  return (
    <div className="card">
      <EmptyState
        title="Hospital not found"
        action={
          <Link className="btn btn--primary" href={routes.admin.hospitals}>
            Back to hospitals
          </Link>
        }
      />
    </div>
  );
}

export const statusToast = (name: string, to: HospitalStatus, wasPending: boolean) =>
  to === "Active" && wasPending
    ? `${name} is active. Admin invitations have been sent.`
    : `${name} is now ${to.toLowerCase()}.`;

export const confirmSuspend = (name: string) =>
  confirm({
    title: `Suspend ${name}?`,
    text: "Its staff won’t be able to sign in until it’s reactivated. No data is deleted.",
    confirmLabel: "Suspend hospital",
    tone: "danger",
  });

/**
 * API mode hospital page (contract §16.2): details and admins (with their account status),
 * Edit details, Activate / Suspend / Reactivate. The patients, staff, transactions and
 * activity tabs come with §16.3 and show "coming soon" until then.
 */
function ApiHospitalScreen({ id }: { id: string }) {
  const q = useHospital(id);
  const [tab, setTab] = useSticky<HTab>(`sa.htab.${id}`, "details");
  const [busy, setBusy] = useState(false);
  const h = q.data;

  async function status(to: HospitalStatus) {
    if (!h || (to === "Suspended" && !(await confirmSuspend(h.name)))) return;
    setBusy(true);
    await runApi(() => platformService.setStatus(h.id, to), {
      invalidate: [queryKeys.platform.all],
      success: (x) => statusToast(x.name, to, h.status === "Pending"),
    });
    setBusy(false);
  }

  return (
    <Screen title={h?.name || "Hospital"}>
      {q.isPending ? (
        <PageSkeleton tiles={2} />
      ) : q.isError ? (
        ApiError.from(q.error).isNotFound ? (
          <HospitalNotFound />
        ) : (
          <LoadError error={q.error} retry={() => q.refetch()} />
        )
      ) : h ? (
        <>
          <HospitalHead
            h={h}
            busy={busy}
            canManage={C.areaLevel("hospitals") >= 2}
            onStatus={status}
            adminCount={h.admins.length || 1}
          />
          <Tabs tabs={HTABS} value={tab} onChange={setTab} />
          <div className="stack" style={{ "--gap": "20px" } as React.CSSProperties}>
            {tab === "details" ? (
              <TabDetails h={h as unknown as Hospital} apiAdmins={h.admins} apiStats={h.stats} />
            ) : (
              <ComingSoon title={HTABS.find(([k]) => k === tab)![1]} />
            )}
          </div>
        </>
      ) : null}
    </Screen>
  );
}

function HospitalPage({ id }: { id: string }) {
  const h = S().hospitals.find((x) => x.id === id);
  const [tab, setTab] = useSticky<HTab>(`sa.htab.${id}`, "details");
  if (!h) return <HospitalNotFound />;

  async function status(to: HospitalStatus) {
    if (to === "Suspended" && !(await confirmSuspend(h!.name))) return;
    const wasPending = h!.status === "Pending";
    act(() => C.setHospitalStatus(h!.id, to), statusToast(h!.name, to, wasPending));
  }

  return (
    <>
      <HospitalHead h={h} canManage onStatus={status} adminCount={(h.admins || [1]).length} />
      <Tabs tabs={HTABS} value={tab} onChange={setTab} />
      <div className="stack" style={{ "--gap": "20px" } as React.CSSProperties}>
        {tab === "details" ? <TabDetails h={h} /> : null}
        {tab === "patients" ? <TabPatients h={h} /> : null}
        {tab === "staff" ? <TabStaff h={h} /> : null}
        {tab === "transactions" ? <TabTx h={h} /> : null}
        {tab === "logs" ? <TabLogs h={h} /> : null}
      </div>
    </>
  );
}

/** Back link, profile head with the status actions, and the Pending / Suspended callouts. */
export function HospitalHead({
  h,
  canManage,
  busy = false,
  onStatus,
  adminCount,
}: {
  h: Hospital | ApiHospital;
  canManage: boolean;
  busy?: boolean;
  onStatus: (to: HospitalStatus) => void;
  adminCount: number;
}) {
  return (
    <>
      <Link className="back-link" href={routes.admin.hospitals}>
        <Icon name="arrow-left" className="icon--sm" />
        Back to hospitals
      </Link>
      <section className="panel profile-head">
        <HospLogo h={h as Hospital} className="hosp-logo--xl" />
        <div className="profile-head__main">
          <div className="row" style={{ "--gap": "10px" } as React.CSSProperties}>
            <h2 className="profile-head__name">{h.name}</h2>
            <Badge status={h.status} />
          </div>
          <div className="profile-head__meta">
            {h.code} · {h.type || ""} · {h.city}, {h.state}
          </div>
          <div className="tags">
            <span className="tag">
              <Icon name="mail" className="icon--sm" />
              {h.email}
            </span>
            <span className="tag">
              <Icon name="phone" className="icon--sm" />
              {h.phone}
            </span>
          </div>
        </div>
        {canManage ? (
          <div className="profile-head__actions">
            <button
              className="btn btn--secondary"
              type="button"
              disabled={busy}
              onClick={() => editHospitalDialog(h)}
            >
              <Icon name="edit" className="icon--sm" />
              Edit details
            </button>
            {h.status === "Pending" ? (
              <button
                className="btn btn--primary"
                type="button"
                disabled={busy}
                onClick={() => onStatus("Active")}
              >
                <Icon name="check" className="icon--sm" />
                Activate
              </button>
            ) : null}
            {h.status === "Active" ? (
              <button
                className="btn btn--danger"
                type="button"
                disabled={busy}
                onClick={() => onStatus("Suspended")}
              >
                Suspend
              </button>
            ) : null}
            {h.status === "Suspended" ? (
              <button
                className="btn btn--primary"
                type="button"
                disabled={busy}
                onClick={() => onStatus("Active")}
              >
                Reactivate
              </button>
            ) : null}
          </div>
        ) : null}
      </section>
      {h.status === "Pending" ? (
        <div className="callout callout--warning">
          <Icon name="clock" className="icon--sm" />{" "}
          <span>
            Not active yet. Activating creates {plural(adminCount, "admin account")} and emails each
            admin a sign-in link.
          </span>
        </div>
      ) : null}
      {h.status === "Suspended" ? (
        <div className="callout callout--danger">
          <Icon name="alert" className="icon--sm" />{" "}
          <span>
            Suspended. Staff can’t sign in until the hospital is reactivated. No data has been
            deleted.
          </span>
        </div>
      ) : null}
    </>
  );
}

export function Fact({ k, children }: { k: string; children?: ReactNode }) {
  return (
    <div>
      <dt>{k}</dt>
      <dd>{children || <span className="text-3">N/A</span>}</dd>
    </div>
  );
}

/**
 * In API mode `apiAdmins` carries each admin's `accountStatus` and `apiStats` the server's
 * figures (staff today; patients and collections when §16.3 adds them).
 */
export function TabDetails({
  h,
  apiAdmins,
  apiStats,
}: {
  h: Hospital;
  apiAdmins?: ApiHospital["admins"];
  apiStats?: ApiHospital["stats"];
}) {
  const api = !!apiAdmins;
  const st = api ? null : hstats(h);
  const admins: (HospitalAdminContact & { accountStatus?: string })[] = apiAdmins
    ? apiAdmins
    : h.admins && h.admins.length
      ? h.admins
      : [{ name: h.adminName, email: h.adminEmail, phone: h.adminPhone }];
  const ext = h.logo?.startsWith("data:image/svg") ? "svg" : "png";
  return (
    <>
      {st ? (
        <div className="kpis kpis--4">
          <Kpi label="Patients" value={st.patients.toLocaleString()} />
          <Kpi label="Active staff" value={st.staff} />
          <Kpi label="Consultations completed" value={st.visits.toLocaleString()} />
          <Kpi label="Collected this month" value={money(st.month)} />
        </div>
      ) : (
        <div className="kpis kpis--4">
          <Kpi label="Active staff" value={apiStats?.staff ?? 0} />
          {apiStats?.patients !== undefined ? (
            <Kpi label="Patients" value={apiStats.patients.toLocaleString()} />
          ) : null}
          {apiStats?.collectedThisMonth !== undefined ? (
            <Kpi label="Collected this month" value={money(apiStats.collectedThisMonth)} />
          ) : null}
        </div>
      )}
      <section className="detail-card">
        <div className="detail-card__head">
          <h3 className="detail-card__title">Hospital Details</h3>
        </div>
        <div className="detail-card__body">
          <dl className="dgrid">
            <Fact k="Hospital name">{h.name}</Fact>
            <Fact k="Short code">{h.code}</Fact>
            <Fact k="Status">
              <Badge status={h.status} />
            </Fact>
            <Fact k="Type">{h.type}</Fact>
            <Fact k="Registration number">{h.reg}</Fact>
            <Fact k="Beds">{h.beds ? String(h.beds) : ""}</Fact>
            <Fact k="Email">{h.email}</Fact>
            <Fact k="Phone">{h.phone}</Fact>
            <Fact k="Website">{h.website}</Fact>
            <Fact k="Address">{h.address}</Fact>
            <Fact k="City">{h.city}</Fact>
            <Fact k="State">{h.state}</Fact>
            <Fact k="Currency">
              {CURRENCIES.find((c) => c.value === (h.currency || "NGN"))?.label || "NGN"}
            </Fact>
            <Fact k="Onboarded">{dateTime(h.createdAt)}</Fact>
            <Fact k="Activated">{h.activatedAt ? dateTime(h.activatedAt) : "Not yet"}</Fact>
          </dl>
          <div className="dsection-label">Logo</div>
          {h.logo ? (
            <div className="file-row">
              {/* eslint-disable-next-line @next/next/no-img-element -- uploaded data URI */}
              <img src={h.logo} alt="" />
              <span className="file-row__name">
                {h.code.toLowerCase()}-logo.{ext}
              </span>
              <button
                className="icon-btn"
                type="button"
                aria-label="Download logo"
                onClick={async () =>
                  download(
                    `${h.code.toLowerCase()}-logo.${ext}`,
                    await (await fetch(h.logo!)).blob(),
                  )
                }
              >
                <Icon name="download" />
              </button>
            </div>
          ) : (
            <p className="text-3">No logo uploaded. Use Edit details to add one.</p>
          )}
        </div>
      </section>
      <section className="detail-card">
        <div className="detail-card__head">
          <h3 className="detail-card__title">Hospital Admins</h3>
          <span className="text-2" style={{ fontSize: "var(--fs-sm)" }}>
            Full access to this hospital
          </span>
        </div>
        <div className="detail-card__body" style={{ paddingTop: 8, paddingBottom: 8 }}>
          <DataTable
            rows={admins}
            rowId={(a) => a.email}
            pageSize={10}
            className="table--fit"
            columns={[
              {
                key: "n",
                label: "Name",
                render: (a) => (
                  <div className="member-cell">
                    <Avatar person={a} className="avatar--sm" />
                    <b style={{ color: "var(--text)" }}>{a.name}</b>
                  </div>
                ),
              },
              {
                key: "t",
                label: "Title",
                className: "nowrap",
                render: (a) => a.title || "Hospital Administrator",
              },
              { key: "e", label: "Email", render: (a) => a.email },
              { key: "p", label: "Phone", className: "nowrap", render: (a) => a.phone || "—" },
              {
                key: "s",
                label: "Account",
                className: "nowrap",
                render: (a) => {
                  const s = S().staff.find((x) => x.hospitalId === h.id && x.email === a.email);
                  return s ? (
                    <Badge status={s.account.status} />
                  ) : (
                    <Badge status="Not created" tone="" />
                  );
                },
              },
            ]}
          />
        </div>
      </section>
    </>
  );
}

function TabPatients({ h }: { h: Hospital }) {
  const all = S().patients.filter((p) => p.hospitalId === h.id);
  const cnt = (s: string) => all.filter((p) => p.status === s).length;
  const [f, setF] = useSticky("sa.hpat", { q: "", st: "" });
  const q = f.q.toLowerCase();
  return (
    <>
      <div className="kpis kpis--4">
        <Kpi label="Total patients" value={all.length} />
        <Kpi label="Active" value={cnt("Active")} />
        <Kpi
          label="Pending payment"
          value={cnt("Pending payment")}
          sub="Registration fee not paid"
        />
        <Kpi label="Suspended" value={cnt("Suspended")} />
      </div>
      <Panel>
        <div className="table-toolbar__filters">
          <Search
            value={f.q}
            onChange={(v) => setF({ ...f, q: v })}
            placeholder="Search name, ID or phone"
          />
          <Select
            aria-label="Status"
            style={{ width: "auto" }}
            value={f.st}
            onChange={(v) => setF({ ...f, st: v })}
            options={[
              { value: "", label: "All statuses" },
              "Active",
              "Suspended",
              { value: "Pending payment", label: "Pending Payment" },
            ]}
          />
          <span className="text-2" style={{ fontSize: "var(--fs-sm)", marginLeft: "auto" }}>
            <Icon name="eye" className="icon--sm" /> Opening a record is logged.
          </span>
        </div>
        <div style={{ marginTop: 14 }}>
          <DataTable
            rows={all.filter(
              (p) =>
                (!q || (p.name + p.id + p.phone).toLowerCase().includes(q)) &&
                (!f.st || p.status === f.st),
            )}
            resetKey={JSON.stringify(f)}
            pageSize={10}
            className="table--clickable"
            onRowClick={(p) => go(routes.admin.patient(p.id))}
            empty={{ title: "No patients match", text: "Try a different search or status." }}
            columns={[
              {
                key: "id",
                label: "Patient ID",
                className: "nowrap",
                render: (p) => <b style={{ color: "var(--text)" }}>{p.id}</b>,
              },
              {
                key: "n",
                label: "Patient name",
                render: (p) => (
                  <div className="member-cell">
                    <Avatar person={p} className="avatar--sm" />
                    <span style={{ color: "var(--text)", fontWeight: 600 }}>{p.name}</span>
                  </div>
                ),
              },
              { key: "s", label: "Sex", className: "nowrap", render: (p) => p.sex },
              { key: "a", label: "Age", className: "num nowrap", render: (p) => C.age(p.dob) },
              { key: "ph", label: "Phone", className: "nowrap", render: (p) => p.phone },
              {
                key: "r",
                label: "Registered",
                className: "nowrap",
                render: (p) => date(p.registeredAt || p.createdAt),
              },
              {
                key: "st",
                label: "Status",
                className: "nowrap",
                render: (p) => <Badge status={p.status} />,
              },
            ]}
          />
        </div>
      </Panel>
    </>
  );
}

function TabStaff({ h }: { h: Hospital }) {
  const all = S().staff.filter((s) => s.hospitalId === h.id);
  const [q, setQ] = useState("");
  const ql = q.toLowerCase();
  return (
    <>
      <div className="kpis kpis--4">
        <Kpi label="Staff" value={all.length} />
        <Kpi
          label="Active accounts"
          value={all.filter((s) => s.account.status === "Active").length}
        />
        <Kpi label="Doctors" value={all.filter((s) => s.roleId === `${h.id}-doctor`).length} />
        <Kpi
          label="Invited or disabled"
          value={all.filter((s) => s.account.status !== "Active").length}
        />
      </div>
      <Panel>
        <div className="table-toolbar__filters">
          <Search value={q} onChange={setQ} placeholder="Search name, ID or email" />
        </div>
        <div style={{ marginTop: 14 }}>
          <DataTable
            rows={all.filter((s) => !ql || (s.name + s.id + s.email).toLowerCase().includes(ql))}
            resetKey={q}
            pageSize={10}
            empty={{ title: "No staff yet", text: "Staff appear once the hospital adds them." }}
            columns={[
              {
                key: "id",
                label: "Staff ID",
                className: "nowrap",
                render: (s) => <b style={{ color: "var(--text)" }}>{s.id}</b>,
              },
              {
                key: "n",
                label: "Name",
                render: (s) => (
                  <div className="member-cell">
                    <Avatar person={s} className="avatar--sm" />
                    <div className="member-cell__text">
                      <b>{s.name}</b>
                      <div className="member-cell__meta">{s.email}</div>
                    </div>
                  </div>
                ),
              },
              { key: "t", label: "Job title", className: "nowrap", render: (s) => s.title },
              { key: "r", label: "Role", className: "nowrap", render: (s) => C.roleOf(s).name },
              { key: "d", label: "Department", render: (s) => (s.departments || []).join(", ") },
              {
                key: "l",
                label: "Last sign-in",
                className: "nowrap",
                render: (s) =>
                  s.account.lastSignIn ? (
                    ago(s.account.lastSignIn)
                  ) : (
                    <span className="text-3">Never</span>
                  ),
              },
              {
                key: "a",
                label: "Account",
                className: "nowrap",
                render: (s) => <Badge status={s.account.status} />,
              },
            ]}
          />
        </div>
      </Panel>
    </>
  );
}

function TabTx({ h }: { h: Hospital }) {
  const all = txOf(h.id).sort((a, b) => b.at.localeCompare(a.at));
  const m = txOf(h.id, monthStart());
  const [f, setF] = useSticky("sa.htx", { q: "", b: "", m: "" });
  const q = f.q.toLowerCase();
  const bq = f.b.trim().toLowerCase();
  return (
    <>
      <div className="kpis kpis--4">
        <Kpi label="Collected this month" value={money(collected(h.id, monthStart()))} />
        <Kpi label="Collected all time" value={money(collected(h.id))} />
        <Kpi
          label="Our commission this month"
          value={money(earned(h.id, monthStart()))}
          sub={commissionText()}
        />
        <Kpi
          label="Refunds this month"
          value={money(
            C.sum(
              m.filter((t) => t.type === "Refund"),
              (t) => t.amount,
            ),
          )}
        />
      </div>
      <Panel>
        <div className="table-toolbar__filters">
          <Search
            value={f.q}
            onChange={(v) => setF({ ...f, q: v })}
            placeholder="Search transaction or patient"
          />
          <Search
            value={f.b}
            onChange={(v) => setF({ ...f, b: v })}
            placeholder="Bill ID, e.g. BL-00057"
            icon="receipt"
            width={200}
          />
          <Select
            aria-label="Method"
            style={{ width: "auto" }}
            value={f.m}
            onChange={(v) => setF({ ...f, m: v })}
            options={[{ value: "", label: "All methods" }, ...C.METHODS]}
          />
        </div>
        <div style={{ marginTop: 14 }}>
          <DataTable
            rows={all.filter(
              (x) =>
                (!q ||
                  (x.id + x.patientId + C.patient(x.patientId).name).toLowerCase().includes(q)) &&
                (!bq || x.billId.toLowerCase().includes(bq)) &&
                (!f.m || x.method === f.m),
            )}
            resetKey={JSON.stringify(f)}
            pageSize={10}
            empty={{ title: "No transactions match", text: "" }}
            columns={[
              {
                key: "id",
                label: "Transaction",
                className: "nowrap",
                render: (x) => (
                  <>
                    <b style={{ color: "var(--text)" }}>{x.id}</b>
                    {x.type === "Refund" ? (
                      <>
                        {" "}
                        <Badge status="Refund" tone="info" />
                      </>
                    ) : null}
                  </>
                ),
              },
              {
                key: "b",
                label: "Bill ID",
                className: "nowrap",
                render: (x) => (
                  <button
                    className="link-cta"
                    type="button"
                    style={{ fontSize: "inherit", fontWeight: 600 }}
                    title="Show all transactions on this bill"
                    onClick={() => setF({ ...f, b: x.billId })}
                  >
                    {x.billId}
                  </button>
                ),
              },
              { key: "d", label: "Date", className: "nowrap", render: (x) => dateTime(x.at) },
              {
                key: "p",
                label: "Patient",
                className: "nowrap",
                render: (x) => (
                  <>
                    {C.patient(x.patientId).name}
                    <div className="text-3" style={{ fontSize: "var(--fs-xs)" }}>
                      {x.patientId}
                    </div>
                  </>
                ),
              },
              { key: "s", label: "Service", className: "nowrap", render: (x) => x.service },
              { key: "m", label: "Method", className: "nowrap", render: (x) => x.method },
              {
                key: "a",
                label: "Amount",
                className: "num nowrap",
                render: (x) => (
                  <b style={{ color: "var(--text)" }}>
                    {x.type === "Refund" ? "−" : ""}
                    {money(x.amount)}
                  </b>
                ),
              },
              {
                key: "f",
                label: "Commission",
                className: "num nowrap",
                render: (x) => (x.platformFee < 0 ? "−" : "") + money(Math.abs(x.platformFee || 0)),
              },
            ]}
          />
        </div>
      </Panel>
    </>
  );
}

function TabLogs({ h }: { h: Hospital }) {
  const all = S()
    .audit.filter((a) => a.hospitalId === h.id)
    .sort((a, b) => b.at.localeCompare(a.at));
  const views = all.filter((a) => /Super Admin/.test(a.action));
  const thisMonth = all.filter((a) => C.day(a.at) >= monthStart());
  const [q, setQ] = useState("");
  const ql = q.toLowerCase();
  return (
    <>
      <div className="kpis kpis--4">
        <Kpi label="Events this month" value={thisMonth.length.toLocaleString()} />
        <Kpi label="Last activity" value={all[0] ? ago(all[0].at) : "—"} />
        <Kpi label="People active this month" value={new Set(thisMonth.map((a) => a.by.id)).size} />
        <Kpi
          label="Record views by T-Medical"
          value={views.length}
          sub="Patient records opened by Super Admin"
        />
      </div>
      <Panel>
        <div className="table-toolbar__filters">
          <Search value={q} onChange={setQ} placeholder="Search action, person or record" />
        </div>
        <div style={{ marginTop: 14 }}>
          <DataTable
            rows={all.filter(
              (a) => !ql || (a.action + a.by.name + a.entityId).toLowerCase().includes(ql),
            )}
            resetKey={q}
            pageSize={15}
            className="table--compact"
            empty={{ title: "No activity", text: "" }}
            columns={auditColumns()}
          />
        </div>
      </Panel>
    </>
  );
}

/* ------------------------------------------------------------------ */
/* Patient record (read-only, every view logged)                       */
/* ------------------------------------------------------------------ */

/** Platform areas the backend hasn't built yet render "coming soon" in API mode (§16.4–16.9). */
function PlannedArea({
  area,
  title,
  children,
}: {
  area: PlatformArea;
  title: string;
  children: ReactNode;
}) {
  if (areaAvailable(area)) return children;
  return (
    <Screen title={title}>
      <ComingSoon title={title} />
    </Screen>
  );
}

export function AdminPatientScreen({ id }: { id: string }) {
  return (
    <PlannedArea area="patients" title="Patient record">
      <DemoAdminPatientScreen id={id} />
    </PlannedArea>
  );
}

export function AdminFinanceScreen() {
  return (
    <PlannedArea area="finance" title="Finance">
      <DemoAdminFinanceScreen />
    </PlannedArea>
  );
}

export function AdminSettingsScreen() {
  return (
    <PlannedArea area="settings" title="Settings">
      <DemoAdminSettingsScreen />
    </PlannedArea>
  );
}

function DemoAdminPatientScreen({ id }: { id: string }) {
  useTM();
  const p = C.patient(id);
  // "Back" returns to the hospital's Patients tab (idempotent, in-memory only).
  if (p) hospTab(p.hospitalId, "patients");
  return (
    <Screen title={p?.name || "Patient"}>
      <PatientProfile
        id={id}
        readOnly
        back={p ? routes.admin.hospital(p.hospitalId) : routes.admin.hospitals}
      />
    </Screen>
  );
}

/* ------------------------------------------------------------------ */
/* Platform finance                                                    */
/* ------------------------------------------------------------------ */

const MON = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"];
type FinKind = "daily" | "weekly" | "month";

/** Commission received per day (30), week (12) or month (12). */
function commissionSeries(kind: FinKind) {
  const now = C.now();
  const labels: string[] = [];
  const tips: string[] = [];
  const keys: [string, string][] = [];
  const tx = S().transactions.filter((t) => t.status === "Successful" && t.platformFee);
  if (kind === "daily")
    for (let i = 29; i >= 0; i--) {
      const d = new Date(now);
      d.setDate(d.getDate() - i);
      keys.push([C.day(d), C.day(d)]);
      labels.push(`${d.getDate()} ${MON[d.getMonth()]}`);
      tips.push(date(d));
    }
  if (kind === "weekly") {
    const mon = new Date(now);
    mon.setDate(mon.getDate() - ((mon.getDay() + 6) % 7));
    for (let i = 11; i >= 0; i--) {
      const a = new Date(mon);
      a.setDate(a.getDate() - i * 7);
      const b = new Date(a);
      b.setDate(b.getDate() + 6);
      keys.push([C.day(a), C.day(b)]);
      labels.push(`${a.getDate()} ${MON[a.getMonth()]}`);
      tips.push(`Week of ${date(a)}`);
    }
  }
  if (kind === "month")
    for (let i = 11; i >= 0; i--) {
      const a = new Date(now.getFullYear(), now.getMonth() - i, 1);
      const b = new Date(now.getFullYear(), now.getMonth() - i + 1, 0);
      keys.push([C.day(a), C.day(b)]);
      labels.push(MON[a.getMonth()]);
      tips.push(`${MON[a.getMonth()]} ${a.getFullYear()}`);
    }
  const values = keys.map(([a, b]) =>
    C.sum(
      tx.filter((t) => {
        const d = C.day(t.at);
        return d >= a && d <= b;
      }),
      (t) => t.platformFee,
    ),
  );
  return { labels, tips, values };
}

function DemoAdminFinanceScreen() {
  useTM();
  const hs = S().hospitals;
  const rows = hs.map((h) => ({
    h,
    collected: collected(h.id, monthStart()),
    month: earned(h.id, monthStart()),
    year: earned(h.id, yearStart()),
    all: earned(h.id),
  }));
  const [kind, setKind] = useSticky<FinKind>("sa.fin", "month");
  const s = commissionSeries(kind);
  const top = rows.slice().sort((a, b) => b.year - a.year);

  function exportCsv() {
    const tx = S().transactions.filter((t) => t.status === "Successful");
    if (
      download(
        `tmedical-commission-${C.day()}.csv`,
        csv.stringify([
          [
            "Transaction",
            "Date",
            "Hospital",
            "Service",
            "Type",
            "Method",
            "Amount (NGN)",
            "Commission (NGN)",
          ],
          ...tx.map((t) => [
            t.id,
            dateTime(t.at),
            C.hospital(t.hospitalId).name,
            t.service,
            t.type,
            t.method,
            t.type === "Refund" ? -t.amount : t.amount,
            t.platformFee || 0,
          ]),
        ]),
      )
    )
      toast("Exported.");
  }

  return (
    <Screen title="Finance">
      <PageHeader
        title="Finance"
        lede={
          <>
            {commissionLong()}{" "}
            <Link href={routes.admin.settings} onClick={() => setSticky("sa.stab", "platform")}>
              Change commission
            </Link>
          </>
        }
      >
        <button className="btn btn--secondary" type="button" onClick={exportCsv}>
          <Icon name="download" className="icon--sm" />
          Export CSV
        </button>
      </PageHeader>
      <div className="kpis kpis--4">
        <Kpi label="Our revenue this month" value={money(C.sum(rows, (r) => r.month))} />
        <Kpi label="Our revenue this year" value={money(C.sum(rows, (r) => r.year))} />
        <Kpi label="Our revenue all time" value={money(C.sum(rows, (r) => r.all))} />
        <Kpi
          label="Hospital collections this month"
          value={money(C.sum(rows, (r) => r.collected))}
          sub="What patients paid hospitals"
        />
      </div>
      <div className="chart-cols">
        <Panel>
          <div className="chart-head">
            <div>
              <h3 className="panel__title">Commission received</h3>
              <p className="text-2" style={{ fontSize: "var(--fs-sm)", marginTop: 2 }}>
                From all hospitals, after refunds
              </p>
            </div>
            <Segmented
              name="fin"
              value={kind}
              onChange={setKind}
              options={[
                ["daily", "Daily"],
                ["weekly", "Weekly"],
                ["month", "Monthly"],
              ]}
            />
          </div>
          <AreaChart
            className="chart--sm"
            labels={s.labels}
            tipFormat={(l) => s.tips[s.labels.indexOf(l)] || l}
            ariaLabel="Commission received over time"
            series={[{ key: "fee", name: "Commission", color: "--series-1", values: s.values }]}
          />
        </Panel>
        <Panel>
          <div className="chart-head">
            <div>
              <h3 className="panel__title">Top hospitals</h3>
              <p className="text-2" style={{ fontSize: "var(--fs-sm)", marginTop: 2 }}>
                Commission earned this year
              </p>
            </div>
          </div>
          <BarChart
            className="chart--sm"
            labels={top.map((r) => r.h.code)}
            tipLabels={top.map((r) => r.h.name)}
            ariaLabel="Commission by hospital this year"
            series={[
              {
                key: "y",
                name: "Commission this year",
                color: "--series-1",
                values: top.map((r) => r.year),
              },
            ]}
          />
        </Panel>
      </div>
      <Panel>
        <h3 className="panel__title">By hospital</h3>
        <div style={{ marginTop: 14 }}>
          <DataTable
            rows={rows}
            rowId={(r) => r.h.id}
            pageSize={10}
            className="table--clickable"
            onRowClick={(r) => {
              hospTab(r.h.id, "transactions");
              go(routes.admin.hospital(r.h.id));
            }}
            columns={[
              {
                key: "h",
                label: "Hospital",
                render: (r) => (
                  <div className="member-cell">
                    <HospLogo h={r.h} className="hosp-logo--sm" />
                    <b style={{ color: "var(--text)" }}>{r.h.name}</b>
                  </div>
                ),
              },
              {
                key: "c",
                label: "Collected this month",
                className: "num nowrap",
                render: (r) => money(r.collected),
              },
              {
                key: "m",
                label: "Our revenue this month",
                className: "num nowrap",
                render: (r) => money(r.month),
              },
              {
                key: "y",
                label: "This year",
                className: "num nowrap",
                render: (r) => money(r.year),
              },
              { key: "a", label: "All time", className: "num nowrap", render: (r) => money(r.all) },
              {
                key: "s",
                label: "Status",
                className: "nowrap",
                render: (r) => <Badge status={r.h.status} />,
              },
            ]}
          />
        </div>
      </Panel>
    </Screen>
  );
}

/* ------------------------------------------------------------------ */
/* Platform settings                                                   */
/* ------------------------------------------------------------------ */

type STab = "platform" | "users" | "roles" | "audit";

function DemoAdminSettingsScreen() {
  useTM();
  const [tab, setTab] = useSticky<STab>("sa.stab", "platform");
  return (
    <Screen title="Settings">
      <PageHeader
        title="Settings"
        lede="How T-Medical runs: platform details, commission, and the team that manages it."
      />
      <Tabs
        tabs={[
          ["platform", "Platform info"],
          ["users", "Users"],
          ["roles", "Roles"],
          ["audit", "Audit Logs"],
        ]}
        value={tab}
        onChange={setTab}
      />
      {tab === "platform" ? <PlatformInfo /> : null}
      {tab === "users" ? <PlatformUsers /> : null}
      {tab === "roles" ? <PlatformRoles /> : null}
      {tab === "audit" ? <AuditLogs /> : null}
    </Screen>
  );
}

type PKey =
  | "name"
  | "legalName"
  | "rcNumber"
  | "website"
  | "supportEmail"
  | "supportPhone"
  | "address"
  | "currency"
  | "timezone";

function PlatformInfo() {
  const P = S().platform;
  const [v, setV] = useState<Record<PKey, string>>({
    name: P.name,
    legalName: P.legalName,
    rcNumber: P.rcNumber,
    website: P.website,
    supportEmail: P.supportEmail,
    supportPhone: P.supportPhone,
    address: P.address,
    currency: P.currency,
    timezone: P.timezone,
  });
  const cm0 = P.commission;
  const [cm, setCm] = useState({
    type: cm0.type,
    rate: cm0.rate != null ? String(cm0.rate) : "",
    cap: cm0.cap ? String(cm0.cap) : "",
    fixed: cm0.fixed != null ? String(cm0.fixed) : "",
    appliesTo: cm0.appliesTo,
    settlement: cm0.settlement,
  });
  const [cerr, setCerr] = useState("");
  const fixed = cm.type === "fixed";
  const fee = (amt: number) => {
    let x = fixed ? Math.min(amt, +cm.fixed || 0) : Math.round((amt * (+cm.rate || 0)) / 100);
    if (!fixed && +cm.cap) x = Math.min(x, +cm.cap);
    return x;
  };
  const f = (k: PKey, label: string, ph: string, type = "text") => (
    <label className="field">
      <span className="field__label">{label}</span>
      <input
        className="input"
        type={type}
        placeholder={ph}
        value={v[k]}
        onChange={(e) => setV({ ...v, [k]: e.target.value })}
      />
    </label>
  );

  return (
    <div className="stack" style={{ "--gap": "20px" } as React.CSSProperties}>
      <Panel>
        <form
          noValidate
          onSubmit={(e) => {
            e.preventDefault();
            if (v.supportEmail.trim() && !EMAIL.test(v.supportEmail.trim()))
              return toast("Check the support email address.", { tone: "danger" });
            act(
              () =>
                C.savePlatform(
                  Object.fromEntries(Object.entries(v).map(([k, x]) => [k, x.trim()])),
                ),
              "Platform info saved.",
            );
          }}
        >
          <SplitSection
            title="Platform details"
            text="The company behind T-Medical. Shown on invoices and in emails to hospitals."
          >
            <div className="form-grid form-grid--2">
              {f("name", "Platform name", "e.g. T-Medical")}
              {f("legalName", "Registered company name", "e.g. T-Medical Technologies Ltd")}
              {f("rcNumber", "RC number", "e.g. RC 1234567")}
              {f("website", "Website", "e.g. https://tmedical.ng", "url")}
            </div>
          </SplitSection>
          <SplitSection
            title="Support contact"
            text="Where hospitals reach us. Appears in the footer of every hospital workspace."
          >
            <div className="form-grid form-grid--2">
              {f("supportEmail", "Support email", "e.g. support@tmedical.ng", "email")}
              {f("supportPhone", "Support phone", "e.g. 0700 000 0000", "tel")}
            </div>
            {f("address", "Office address", "Street, city")}
          </SplitSection>
          <SplitSection
            title="Region"
            text="Defaults for new hospitals. Each hospital can set its own currency when it’s onboarded."
          >
            <div className="form-grid form-grid--2">
              <label className="field">
                <span className="field__label">Default currency</span>
                <Select
                  value={v.currency}
                  onChange={(x) => setV({ ...v, currency: x })}
                  options={CURRENCIES}
                />
              </label>
              <label className="field">
                <span className="field__label">Time zone</span>
                <Select
                  value={v.timezone}
                  onChange={(x) => setV({ ...v, timezone: x })}
                  options={["Africa/Lagos", "Africa/Accra", "Africa/Nairobi"]}
                />
              </label>
            </div>
          </SplitSection>
          <div className="form-actions">
            <button className="btn btn--primary" type="submit">
              Save platform info
            </button>
          </div>
        </form>
      </Panel>
      <Panel>
        <form
          noValidate
          onSubmit={(e) => {
            e.preventDefault();
            const rate = +cm.rate;
            const fx = +cm.fixed;
            if (!fixed && !(rate > 0 && rate <= 100))
              return setCerr("Enter a rate between 0 and 100%.");
            if (fixed && !(fx > 0)) return setCerr("Enter the fee per payment.");
            setCerr("");
            act(
              () =>
                C.savePlatform({
                  commission: {
                    type: cm.type,
                    rate,
                    cap: +cm.cap || 0,
                    fixed: fx,
                    appliesTo: cm.appliesTo,
                    settlement: cm.settlement,
                  } as Commission,
                }),
              "Commission saved. It applies to new payments.",
            );
          }}
        >
          <h3 className="panel__title">Commission settings</h3>
          <p className="text-2" style={{ fontSize: "var(--fs-sm)", marginTop: 2 }}>
            What T-Medical earns on the money hospitals receive.
          </p>
          <div style={{ marginTop: 20 }}>
            <SplitSection
              title="How we charge"
              text="Choose a percentage of each payment or a flat fee per payment. Changes apply to new payments only; past transactions keep the fee they were charged."
            >
              <div className="field">
                <span className="field__label">Commission type</span>
                <div className="segmented" role="radiogroup" aria-label="Commission type">
                  <input
                    type="radio"
                    name="ctype"
                    id="ct-p"
                    checked={!fixed}
                    onChange={() => setCm({ ...cm, type: "percent" as Commission["type"] })}
                  />
                  <label htmlFor="ct-p">Percentage</label>
                  <input
                    type="radio"
                    name="ctype"
                    id="ct-f"
                    checked={fixed}
                    onChange={() => setCm({ ...cm, type: "fixed" as Commission["type"] })}
                  />
                  <label htmlFor="ct-f">Fixed fee</label>
                </div>
              </div>
              {!fixed ? (
                <div className="form-grid form-grid--2">
                  <label className="field">
                    <span className="field__label">Rate</span>
                    <div className="input-icon">
                      <input
                        className="input"
                        type="number"
                        min={0}
                        max={100}
                        step={0.1}
                        placeholder="e.g. 2.5"
                        value={cm.rate}
                        style={{ paddingLeft: 14, paddingRight: 34 }}
                        onChange={(e) => setCm({ ...cm, rate: e.target.value })}
                      />
                      <span className="input-prefix" style={{ left: "auto", right: 14 }}>
                        %
                      </span>
                    </div>
                  </label>
                  <label className="field">
                    <span className="field__label">
                      Cap per payment <span className="text-3">(optional)</span>
                    </span>
                    <div className="input-icon">
                      <span className="input-prefix">₦</span>
                      <input
                        className="input"
                        type="number"
                        min={0}
                        placeholder="No cap"
                        value={cm.cap}
                        style={{ paddingLeft: 34 }}
                        onChange={(e) => setCm({ ...cm, cap: e.target.value })}
                      />
                    </div>
                  </label>
                </div>
              ) : (
                <label className="field">
                  <span className="field__label">Fee per payment</span>
                  <div className="input-icon">
                    <span className="input-prefix">₦</span>
                    <input
                      className="input"
                      type="number"
                      min={0}
                      placeholder="e.g. 150"
                      value={cm.fixed}
                      style={{ paddingLeft: 34 }}
                      onChange={(e) => setCm({ ...cm, fixed: e.target.value })}
                    />
                  </div>
                </label>
              )}
              <div className="example-box">
                On a {money(10000)} payment, T-Medical earns <b>{money(fee(10000))}</b>. On{" "}
                {money(500000)}, it earns <b>{money(fee(500000))}</b>.
              </div>
            </SplitSection>
            <SplitSection
              title="Where it applies"
              text="Which payments carry the commission, and how often it’s settled from hospital collections."
            >
              <div className="form-grid form-grid--2">
                <label className="field">
                  <span className="field__label">Charge on</span>
                  <Select
                    value={cm.appliesTo}
                    onChange={(x) => setCm({ ...cm, appliesTo: x as Commission["appliesTo"] })}
                    options={["All hospital payments", "Online payments only"]}
                  />
                </label>
                <label className="field">
                  <span className="field__label">Settlement</span>
                  <Select
                    value={cm.settlement}
                    onChange={(x) => setCm({ ...cm, settlement: x as Commission["settlement"] })}
                    options={["Daily", "Weekly", "Monthly"]}
                  />
                </label>
              </div>
            </SplitSection>
          </div>
          <span className="field__error">{cerr}</span>
          <div className="form-actions">
            <button className="btn btn--primary" type="submit">
              Save commission
            </button>
          </div>
        </form>
      </Panel>
    </div>
  );
}

function PlatformUsers() {
  const us = S().superAdmins;
  const me = C.me();
  async function setStatus(u: SuperAdmin, to: "Active" | "Disabled") {
    if (
      to === "Disabled" &&
      !(await confirm({
        title: `Disable ${u.name}?`,
        text: "They won’t be able to sign in until you enable them again.",
        confirmLabel: "Disable",
        tone: "danger",
      }))
    )
      return;
    act(
      () => C.setPlatformUserStatus(u.id, to),
      `${u.name} ${to === "Active" ? "enabled" : "disabled"}.`,
    );
  }
  return (
    <Panel>
      <div className="panel__title-row">
        <div>
          <h3 className="panel__title">Platform users</h3>
          <p className="text-2" style={{ fontSize: "var(--fs-sm)", marginTop: 2 }}>
            People at T-Medical who can sign in to this admin.
          </p>
        </div>
        <button className="btn btn--primary" type="button" onClick={() => platformUserDialog()}>
          <Icon name="user-plus" className="icon--sm" />
          Add user
        </button>
      </div>
      <div style={{ marginTop: 16 }}>
        <DataTable
          rows={us}
          pageSize={10}
          columns={[
            {
              key: "n",
              label: "Name",
              render: (u) => (
                <div className="member-cell">
                  <Avatar person={u} className="avatar--sm" />
                  <div className="member-cell__text">
                    <b>
                      {u.name}
                      {u.id === me?.id ? (
                        <span className="text-3" style={{ fontWeight: 500 }}>
                          {" "}
                          (you)
                        </span>
                      ) : null}
                    </b>
                    <div className="member-cell__meta">{u.id}</div>
                  </div>
                </div>
              ),
            },
            { key: "e", label: "Email", render: (u) => u.email },
            { key: "p", label: "Phone", className: "nowrap", render: (u) => u.phone || "—" },
            {
              key: "r",
              label: "Role",
              className: "nowrap",
              render: (u) => C.platformRole(u.roleId).name,
            },
            {
              key: "l",
              label: "Last sign-in",
              className: "nowrap",
              render: (u) =>
                u.lastSignIn ? ago(u.lastSignIn) : <span className="text-3">Never</span>,
            },
            {
              key: "s",
              label: "Status",
              className: "nowrap",
              render: (u) => <Badge status={u.status || "Active"} />,
            },
            {
              key: "x",
              label: "",
              className: "nowrap",
              render: (u) => (
                <>
                  <button
                    className="btn btn--ghost btn--sm"
                    type="button"
                    onClick={() => platformUserDialog(u)}
                  >
                    Edit
                  </button>
                  {u.id === me?.id ? null : u.status === "Disabled" ? (
                    <button
                      className="btn btn--ghost btn--sm"
                      type="button"
                      onClick={() => setStatus(u, "Active")}
                    >
                      Enable
                    </button>
                  ) : (
                    <button
                      className="btn btn--ghost btn--sm"
                      type="button"
                      style={{ color: "var(--danger)" }}
                      onClick={() => setStatus(u, "Disabled")}
                    >
                      Disable
                    </button>
                  )}
                </>
              ),
            },
          ]}
        />
      </div>
    </Panel>
  );
}

function platformUserDialog(u?: SuperAdmin) {
  return openDialog((done) => <PlatformUserDialog u={u} done={() => done(undefined)} />);
}

function PlatformUserDialog({ u, done }: { u?: SuperAdmin; done: () => void }) {
  const roles = S().platformRoles;
  const [v, setV] = useState({
    name: u?.name || "",
    email: u?.email || "",
    phone: u?.phone || "",
    roleId: u?.roleId || roles[0]?.id || "",
  });
  const [bad, setBad] = useState<string[]>([]);
  const [err, setErr] = useState("");
  return (
    <Modal className="modal modal--md" onClose={done}>
      <form
        noValidate
        style={{ display: "contents" }}
        onSubmit={(e) => {
          e.preventDefault();
          const miss = (["name", "email"] as const).filter((k) => !v[k].trim());
          const wrong = v.email.trim() && !EMAIL.test(v.email.trim()) ? ["email"] : [];
          setBad([...miss, ...wrong]);
          if (miss.length) return setErr("Fill in the highlighted fields.");
          if (wrong.length) return setErr("Check the highlighted email address.");
          try {
            C.savePlatformUser({
              ...(u ? { id: u.id } : {}),
              name: v.name.trim(),
              email: v.email.trim().toLowerCase(),
              phone: v.phone.trim(),
              roleId: v.roleId,
            });
          } catch (er) {
            return setErr((er as Error).message);
          }
          done();
          toast(u ? "User updated." : "Invitation sent.");
        }}
      >
        <ModalHead
          title={u ? `Edit ${u.name}` : "Add a platform user"}
          sub={
            u
              ? "Changes are recorded in the audit log."
              : "They’ll get an email invitation to set their password."
          }
          onClose={done}
        />
        <div className="modal__body form-grid">
          <label className="field">
            <span className="field__label">Full name</span>
            <input
              className={cx("input", bad.includes("name") && "is-invalid")}
              placeholder="e.g. Kemi Adeleke"
              value={v.name}
              onChange={(e) => setV({ ...v, name: e.target.value })}
            />
          </label>
          <div className="form-grid form-grid--2">
            <label className="field">
              <span className="field__label">Email</span>
              <input
                className={cx("input", bad.includes("email") && "is-invalid")}
                type="email"
                placeholder="e.g. kemi@tmedical.ng"
                value={v.email}
                onChange={(e) => setV({ ...v, email: e.target.value })}
              />
            </label>
            <label className="field">
              <span className="field__label">
                Phone <span className="text-3">(optional)</span>
              </span>
              <input
                className="input"
                type="tel"
                placeholder="e.g. 0803 123 4567"
                value={v.phone}
                onChange={(e) => setV({ ...v, phone: e.target.value })}
              />
            </label>
          </div>
          <label className="field">
            <span className="field__label">Role</span>
            <Select
              value={v.roleId}
              onChange={(x) => setV({ ...v, roleId: x })}
              options={roles.map((r) => ({
                value: r.id,
                label: `${r.name} · ${r.description || ""}`,
              }))}
            />
          </label>
          <span className="field__error">{err}</span>
        </div>
        <div className="modal__foot">
          <button className="btn btn--secondary" type="button" onClick={done}>
            Cancel
          </button>
          <button className="btn btn--primary" type="submit">
            {u ? "Save changes" : "Send invitation"}
          </button>
        </div>
      </form>
    </Modal>
  );
}

function platformRoleDialog(r?: PlatformRole) {
  roleDialog({
    title: r ? `Edit ${r.name}` : "Create a platform role",
    sub: "Choose what T-Medical team members with this role can see and do.",
    areas: C.PLATFORM_AREAS,
    role: r,
    onSave: (v) => {
      C.savePlatformRole({ ...(r ? { id: r.id } : {}), ...v });
      toast(r ? "Role saved." : `${v.name} created.`);
    },
  });
}

function PlatformRoles() {
  return (
    <Panel>
      <div className="panel__title-row">
        <div>
          <h3 className="panel__title">Platform roles</h3>
          <p className="text-2" style={{ fontSize: "var(--fs-sm)", marginTop: 2 }}>
            What each T-Medical team member can do. Hospital roles are managed by each hospital.
          </p>
        </div>
        <button className="btn btn--primary" type="button" onClick={() => platformRoleDialog()}>
          <Icon name="plus" className="icon--sm" />
          Add role
        </button>
      </div>
      <div style={{ marginTop: 16 }}>
        <DataTable
          rows={S().platformRoles}
          pageSize={10}
          columns={[
            {
              key: "n",
              label: "Role",
              className: "nowrap",
              render: (r) => (
                <>
                  <b style={{ color: "var(--text)" }}>{r.name}</b>
                  {r.locked ? (
                    <>
                      {" "}
                      <Icon name="lock" className="icon--sm text-3" />
                    </>
                  ) : null}
                </>
              ),
            },
            { key: "d", label: "Description", render: (r) => r.description },
            {
              key: "a",
              label: "Access",
              render: (r) => (
                <div className="tags" style={{ margin: 0 }}>
                  {C.PLATFORM_AREAS.filter((a) => r.perms[a.key]).length ? (
                    C.PLATFORM_AREAS.filter((a) => r.perms[a.key]).map((a) => (
                      <span key={a.key} className="tag">
                        {a.label}: {a.levels[r.perms[a.key]!]}
                      </span>
                    ))
                  ) : (
                    <span className="text-3">No access</span>
                  )}
                </div>
              ),
            },
            {
              key: "u",
              label: "Users",
              className: "num nowrap",
              render: (r) => S().superAdmins.filter((u) => u.roleId === r.id).length,
            },
            {
              key: "x",
              label: "",
              className: "nowrap",
              render: (r) =>
                r.locked ? (
                  <span className="text-3" style={{ fontSize: "var(--fs-sm)" }}>
                    Fixed
                  </span>
                ) : (
                  <button
                    className="btn btn--ghost btn--sm"
                    type="button"
                    onClick={() => platformRoleDialog(r)}
                  >
                    Edit
                  </button>
                ),
            },
          ]}
        />
      </div>
    </Panel>
  );
}

function AuditLogs() {
  const [f, setF] = useSticky("sa.audit", { q: "", h: "", k: "" });
  const supers = new Set(S().superAdmins.map((u) => u.id));
  const q = f.q.toLowerCase();
  const cols = auditColumns();
  cols.splice(2, 0, {
    key: "h",
    label: "Where",
    className: "nowrap",
    render: (a: AuditEntry) =>
      a.hospitalId ? (
        S().hospitals.find((x) => x.id === a.hospitalId)?.code || ""
      ) : (
        <span className="text-3">Platform</span>
      ),
  });
  const rows = S()
    .audit.slice()
    .sort((a, b) => b.at.localeCompare(a.at))
    .filter(
      (a) =>
        (!q || (a.action + a.by.name + a.entityId).toLowerCase().includes(q)) &&
        (!f.h || (f.h === "platform" ? !a.hospitalId : a.hospitalId === f.h)) &&
        (!f.k || (f.k === "super" ? supers.has(a.by.id) : /Super Admin/.test(a.action))),
    );
  return (
    <Panel>
      <div className="table-toolbar__filters">
        <Search
          value={f.q}
          onChange={(v) => setF({ ...f, q: v })}
          placeholder="Search action, person or record"
        />
        <Select
          aria-label="Where"
          style={{ width: "auto" }}
          value={f.h}
          onChange={(v) => setF({ ...f, h: v })}
          options={[
            { value: "", label: "Everywhere" },
            { value: "platform", label: "T-Medical platform" },
            ...S().hospitals.map((h) => ({ value: h.id, label: h.name })),
          ]}
        />
        <Select
          aria-label="Kind"
          style={{ width: "auto" }}
          value={f.k}
          onChange={(v) => setF({ ...f, k: v })}
          options={[
            { value: "", label: "All actions" },
            { value: "super", label: "By T-Medical staff" },
            { value: "views", label: "Patient record views" },
          ]}
        />
      </div>
      <div style={{ marginTop: 14 }}>
        <DataTable
          rows={rows}
          resetKey={JSON.stringify(f)}
          pageSize={20}
          className="table--compact"
          empty={{ title: "No matching events", text: "" }}
          columns={cols}
        />
      </div>
    </Panel>
  );
}
