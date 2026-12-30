"use client";

/**
 * Super Admin screens against the real API (contract §16). Each one keeps the design's
 * layout from admin.tsx and takes its figures from the server:
 * - Dashboard: GET /platform/dashboard (§16.1)
 * - Hospital page and its tabs: /platform/hospitals/{id}, /overview and the tab lists (§16.2, §16.3)
 * - Read-only patient record with its visit and bill popups (§16.4); every opening is logged
 * - Finance with the commission chart and CSV export (§16.5)
 * - Settings: platform info and commission, users, roles, audit log (§16.6–16.9)
 *
 * Author: Adedara Samuel
 */
import { useQuery } from "@tanstack/react-query";
import Link from "next/link";
import { type FormEvent, type ReactNode, useState } from "react";

import { AreaChart, BarChart, Donut } from "@/components/tm/charts";
import { DataTable, usePaging } from "@/components/tm/data-table";
import { Select } from "@/components/tm/fields";
import { Avatar, Badge, EmptyState, Icon } from "@/components/tm/icon";
import { PageSkeleton } from "@/components/tm/loading";
import { LoadError } from "@/components/tm/load-error";
import { confirm, Modal, ModalHead, openDialog, toast } from "@/components/tm/overlay";
import { roleDialog } from "@/components/tm/perm-checklist";
import { Screen } from "@/components/tm/screen";
import { routes } from "@/config/routes";
import {
  useHospital,
  useHospitalOverview,
  useHospitals,
  useHospitalTab,
  usePlatformAudit,
  usePlatformDashboard,
  usePlatformFinance,
  usePlatformPatient,
  usePlatformRoles,
  usePlatformSeries,
  usePlatformSettings,
  usePlatformUsers,
} from "@/hooks/queries/use-platform";
import { useDebounced } from "@/hooks/use-debounced";
import { ApiError } from "@/lib/api/api-error";
import { runApi } from "@/lib/api/run";
import { getQueryClient } from "@/lib/query/query-client";
import { queryKeys } from "@/lib/query/query-keys";
import * as C from "@/lib/tm/core";
import { cx } from "@/lib/tm/cx";
import { ago, date, dateTime, greeting, money, plural } from "@/lib/tm/format";
import { go } from "@/lib/tm/go";
import { setSticky, useSticky } from "@/lib/tm/use-sticky";
import { platformService, type TabRows } from "@/services/platform.service";
import type {
  ApiBill,
  ApiConsultation,
  ApiHospital,
  ApiPlatformRole,
  ApiSuperAdmin,
  ConsultationRow,
  FinanceGranularity,
  PlatformAuditEntry,
  PlatformSettings,
} from "@/types/api-models";
import type { Commission, Hospital, HospitalStatus } from "@/types/domain";

import {
  apiHospCols,
  confirmSuspend,
  CURRENCIES,
  EMAIL,
  HospitalHead,
  HospitalNotFound,
  HospLogo,
  hospTab,
  type HTab,
  HTABS,
  Kpi,
  onboardDialog,
  type RevPeriod,
  Search,
  Segmented,
  statusToast,
  TabDetails,
  Tile,
} from "./admin";
import {
  auditColumns,
  BackLink,
  DField,
  PageHeader,
  Panel,
  ResultValue,
  Tabs,
  VitalsRow,
} from "./common";
import { SplitSection } from "./patient-dialogs";
import { apiBillColumns, Overview } from "./patients-api";

const PLATFORM = [queryKeys.platform.all];
const lvl = (a: Parameters<typeof C.areaLevel>[0]) => C.areaLevel(a);

/** Field errors as one line: the first message. */
const firstError = (e: ApiError) => (e.isValidation ? Object.values(e.fieldErrors!)[0] : e.message);

/* ------------------------------------------------------------------ */
/* Dashboard (§16.1)                                                   */
/* ------------------------------------------------------------------ */

const PERIOD_LABEL: Record<RevPeriod, string> = {
  month: "This month",
  year: "This year",
  all: "All time",
};

export function ApiAdminDashboard() {
  const [rev, setRev] = useSticky<RevPeriod>("sa.rev", "month");
  const q = usePlatformDashboard(rev);
  const d = q.data;
  const canOnboard = lvl("hospitals") >= 2;
  // Colours follow the hospital, not its rank, so they don't swap when the period changes.
  const order = (d?.revenueByHospital ?? []).map((r) => r.hospitalId).sort();
  const colour = (id: string) => `--series-${(order.indexOf(id) % 5) + 1}`;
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
      {q.isError ? <LoadError error={q.error} retry={() => q.refetch()} /> : null}
      {d?.pendingActivation.length ? (
        <div className="callout callout--warning">
          <Icon name="clock" className="icon--sm" />{" "}
          <span>
            {plural(d.pendingActivation.length, "hospital")} waiting for activation:{" "}
            {d.pendingActivation.map((h, i) => (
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
          value={d ? d.hospitals.registered : "…"}
          sub={d ? `${d.hospitals.pending} pending · ${d.hospitals.suspended} suspended` : ""}
          icon="hospital"
        />
        <Tile
          label="Active hospitals"
          value={d ? d.hospitals.active : "…"}
          sub={d ? `${d.hospitals.activePercent}% of registered` : ""}
          icon="check-circle"
          cls="chip-icon--info"
        />
        <Tile
          label="Patients on the platform"
          value={d ? d.patients.total.toLocaleString() : "…"}
          sub={d ? `${d.patients.registeredToday} registered today` : ""}
          icon="users"
          cls="chip-icon--violet"
        />
        <Tile
          label="Our revenue this month"
          value={d ? money(d.revenueThisMonth) : "…"}
          sub={d?.commissionText ?? ""}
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
              rows={d?.topHospitals ?? []}
              loading={q.isPending}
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
              options={(Object.keys(PERIOD_LABEL) as RevPeriod[]).map((k) => [k, PERIOD_LABEL[k]])}
            />
          </div>
          <Donut
            centerLabel={PERIOD_LABEL[rev]}
            items={(d?.revenueByHospital ?? []).map((r) => ({
              label: r.name,
              value: r.value,
              color: colour(r.hospitalId),
            }))}
          />
        </Panel>
      </div>
    </>
  );
}

/* ------------------------------------------------------------------ */
/* Hospital page and tabs (§16.2, §16.3)                               */
/* ------------------------------------------------------------------ */

export function ApiHospitalScreen({ id }: { id: string }) {
  const q = useHospital(id);
  const [tab, setTab] = useSticky<HTab>(`sa.htab.${id}`, "details");
  const [busy, setBusy] = useState(false);
  const h = q.data;

  async function status(to: HospitalStatus) {
    if (!h || (to === "Suspended" && !(await confirmSuspend(h.name)))) return;
    setBusy(true);
    await runApi(() => platformService.setStatus(h.id, to), {
      invalidate: PLATFORM,
      success: (x) => statusToast(x.name, to, h.status === "Pending"),
    });
    setBusy(false);
  }

  // Tabs this Super Admin may open (§16.3: patients ≥ 1, finance ≥ 1 for transactions).
  const tabs = HTABS.filter(
    ([k]) =>
      (k !== "patients" || lvl("patients") >= 1) && (k !== "transactions" || lvl("finance") >= 1),
  );
  const current = tabs.some(([k]) => k === tab) ? tab : "details";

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
            canManage={lvl("hospitals") >= 2}
            canStatus={lvl("hospitals") >= 3}
            onStatus={status}
            adminCount={h.admins.length || 1}
          />
          <Tabs tabs={tabs} value={current} onChange={setTab} />
          <div className="stack" style={{ "--gap": "20px" } as React.CSSProperties}>
            {current === "details" ? (
              <TabDetails h={h as unknown as Hospital} apiAdmins={h.admins} apiStats={h.stats} />
            ) : null}
            {current === "patients" ? <PatientsTab h={h} /> : null}
            {current === "staff" ? <StaffTab h={h} /> : null}
            {current === "transactions" ? <TxTab h={h} /> : null}
            {current === "logs" ? <LogsTab h={h} /> : null}
          </div>
        </>
      ) : null}
    </Screen>
  );
}

/** One tab's list: filters sent to the server, server paging (§16.3). */
function useTab<K extends keyof TabRows>(
  h: ApiHospital,
  tab: K,
  f: Record<string, string>,
  size = 10,
) {
  const q = useDebounced((f.q ?? "").trim());
  const billId = useDebounced((f.billId ?? "").trim());
  const rest = { ...f, q, billId };
  const paging = usePaging(JSON.stringify(rest), size);
  const list = useHospitalTab(h.id, tab, { ...rest, page: paging.apiPage, size: paging.size });
  return { list, paging };
}

function TabList<T>({
  list,
  paging,
  children,
}: {
  list: { isError: boolean; error: unknown; refetch: () => unknown; data?: { content: T[] } };
  paging: unknown;
  children: ReactNode;
}) {
  void paging;
  return (
    <>
      {list.isError ? (
        <div style={{ marginTop: 14 }}>
          <LoadError error={list.error} retry={() => list.refetch()} />
        </div>
      ) : null}
      <div style={{ marginTop: 14 }}>{children}</div>
    </>
  );
}

const n = (x: number | undefined) => (x === undefined ? "…" : x.toLocaleString());

function PatientsTab({ h }: { h: ApiHospital }) {
  const ov = useHospitalOverview(h.id).data?.patients;
  const [f, setF] = useSticky("sa.hpat", { q: "", st: "" });
  const { list, paging } = useTab(h, "patients", { q: f.q, status: f.st });
  return (
    <>
      <div className="kpis kpis--4">
        <Kpi label="Total patients" value={n(ov?.total)} />
        <Kpi label="Active" value={n(ov?.active)} />
        <Kpi
          label="Pending payment"
          value={n(ov?.pendingPayment)}
          sub="Registration fee not paid"
        />
        <Kpi label="Suspended" value={n(ov?.suspended)} />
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
        <TabList list={list} paging={paging}>
          <DataTable
            rows={list.data?.content ?? []}
            loading={list.isPending}
            server={paging.server(list.data?.totalElements ?? 0)}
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
              { key: "a", label: "Age", className: "num nowrap", render: (p) => p.age },
              { key: "ph", label: "Phone", className: "nowrap", render: (p) => p.phone },
              {
                key: "r",
                label: "Registered",
                className: "nowrap",
                render: (p) => date(p.registeredAt),
              },
              {
                key: "st",
                label: "Status",
                className: "nowrap",
                render: (p) => <Badge status={p.status} />,
              },
            ]}
          />
        </TabList>
      </Panel>
    </>
  );
}

function StaffTab({ h }: { h: ApiHospital }) {
  const ov = useHospitalOverview(h.id).data?.staff;
  const [q, setQ] = useState("");
  const { list, paging } = useTab(h, "staff", { q });
  return (
    <>
      <div className="kpis kpis--4">
        <Kpi label="Staff" value={n(ov?.total)} />
        <Kpi label="Active accounts" value={n(ov?.activeAccounts)} />
        <Kpi label="Doctors" value={n(ov?.doctors)} />
        <Kpi label="Invited or disabled" value={n(ov?.invitedOrDisabled)} />
      </div>
      <Panel>
        <div className="table-toolbar__filters">
          <Search value={q} onChange={setQ} placeholder="Search name, ID or email" />
        </div>
        <TabList list={list} paging={paging}>
          <DataTable
            rows={list.data?.content ?? []}
            loading={list.isPending}
            server={paging.server(list.data?.totalElements ?? 0)}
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
              { key: "r", label: "Role", className: "nowrap", render: (s) => s.role?.name },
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
        </TabList>
      </Panel>
    </>
  );
}

function TxTab({ h }: { h: ApiHospital }) {
  const ov = useHospitalOverview(h.id).data?.transactions;
  const [f, setF] = useSticky("sa.htx", { q: "", b: "", m: "" });
  const { list, paging } = useTab(h, "transactions", { q: f.q, billId: f.b, method: f.m });
  const m = (x: number | undefined) => (x === undefined ? "…" : money(x));
  return (
    <>
      <div className="kpis kpis--4">
        <Kpi label="Collected this month" value={m(ov?.collectedThisMonth)} />
        <Kpi label="Collected all time" value={m(ov?.collectedAllTime)} />
        <Kpi
          label="Our commission this month"
          value={m(ov?.commissionThisMonth)}
          sub={ov?.commissionText}
        />
        <Kpi label="Refunds this month" value={m(ov?.refundsThisMonth)} />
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
        <TabList list={list} paging={paging}>
          <DataTable
            rows={list.data?.content ?? []}
            loading={list.isPending}
            server={paging.server(list.data?.totalElements ?? 0)}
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
                    {x.patientName}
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
        </TabList>
      </Panel>
    </>
  );
}

function LogsTab({ h }: { h: ApiHospital }) {
  const ov = useHospitalOverview(h.id).data?.activity;
  const [q, setQ] = useState("");
  const { list, paging } = useTab(h, "audit", { q }, 15);
  return (
    <>
      <div className="kpis kpis--4">
        <Kpi label="Events this month" value={n(ov?.eventsThisMonth)} />
        <Kpi
          label="Last activity"
          value={ov ? (ov.lastActivityAt ? ago(ov.lastActivityAt) : "—") : "…"}
        />
        <Kpi label="People active this month" value={n(ov?.peopleActiveThisMonth)} />
        <Kpi
          label="Record views by T-Medical"
          value={n(ov?.recordViewsByTMedical)}
          sub="Patient records opened by Super Admin"
        />
      </div>
      <Panel>
        <div className="table-toolbar__filters">
          <Search value={q} onChange={setQ} placeholder="Search action, person or record" />
        </div>
        <TabList list={list} paging={paging}>
          <DataTable
            rows={list.data?.content ?? []}
            loading={list.isPending}
            server={paging.server(list.data?.totalElements ?? 0)}
            className="table--compact"
            empty={{ title: "No activity", text: "" }}
            columns={auditColumns<PlatformAuditEntry>()}
          />
        </TabList>
      </Panel>
    </>
  );
}

/* ------------------------------------------------------------------ */
/* Patient record, read-only (§16.4)                                   */
/* ------------------------------------------------------------------ */

type PTab = "overview" | "history" | "bills";

export function ApiAdminPatientScreen({ id }: { id: string }) {
  const q = usePlatformPatient(id);
  const r = q.data;
  const p = r?.patient;
  // "Back" returns to the hospital's Patients tab.
  if (r) hospTab(r.hospital.id, "patients");
  const back = r ? routes.admin.hospital(r.hospital.id) : routes.admin.hospitals;
  const [tabPick, setTab] = useSticky<PTab>(`patient.tab.${id}`, "overview");
  const tab: PTab = (["overview", "history", "bills"] as PTab[]).includes(tabPick)
    ? tabPick
    : "overview";

  if (q.isPending)
    return (
      <Screen title="Patient">
        <PageSkeleton tiles={0} />
      </Screen>
    );
  if (q.isError || !r || !p)
    return (
      <Screen title="Patient">
        {ApiError.from(q.error).isNotFound ? (
          <div className="card">
            <EmptyState
              title="Patient not found"
              action={
                <Link className="btn btn--primary" href={back}>
                  Back
                </Link>
              }
            />
          </div>
        ) : (
          <LoadError error={q.error} retry={() => q.refetch()} />
        )}
      </Screen>
    );

  // The visits table: Prescription and Tests come from the record's own lists (§16.4).
  const rxOf = (cid: string) => r.prescriptions.find((x) => x.consultationId === cid);
  const labOf = (cid: string) => r.labRequests.find((x) => x.consultationId === cid);
  const visits = r.consultations
    .filter((c) => c.status !== "Awaiting payment")
    .sort((a, b) => (b.completedAt || b.bookedAt).localeCompare(a.completedAt || a.bookedAt));

  return (
    <Screen title={p.name}>
      <BackLink href={back} />
      <section className="panel profile-head">
        <Avatar person={p} className="avatar--xl" />
        <div className="profile-head__main">
          <div className="row" style={{ "--gap": "10px" } as React.CSSProperties}>
            <h2 className="profile-head__name">{p.name}</h2>
            <Badge status={p.status} />
            {p.credit ? <span className="badge badge--info">{money(p.credit)} credit</span> : null}
          </div>
          <div className="profile-head__meta">
            {p.id} · {p.sex}, {p.age} years · {p.phone} · {r.hospital.name}
          </div>
          <div className="tags">
            {p.blood ? (
              <span className="tag">
                <Icon name="droplet" className="icon--sm" />
                {p.blood}
              </span>
            ) : null}
            {p.genotype ? <span className="tag">Genotype {p.genotype}</span> : null}
            {(p.allergies || []).length ? (
              <span className="tag tag--danger">
                <Icon name="alert-triangle" className="icon--sm" />
                Allergic to {p.allergies!.join(", ")}
              </span>
            ) : (
              <span className="tag">No known allergies</span>
            )}
            {p.hmo ? (
              <span className="tag">
                <Icon name="shield" className="icon--sm" />
                {p.hmo.provider}
              </span>
            ) : (
              <span className="tag">Self-pay</span>
            )}
          </div>
        </div>
      </section>
      {p.status === "Pending payment" ? (
        <div className="callout callout--warning">
          <Icon name="alert" className="icon--sm" />{" "}
          <span>
            Registration isn’t complete. The registration fee must be paid before this patient can
            be booked.
          </span>
        </div>
      ) : null}
      {p.status === "Suspended" ? (
        <div className="callout callout--danger">
          <Icon name="alert" className="icon--sm" />{" "}
          <span>This record is suspended{p.suspendedReason ? `: ${p.suspendedReason}` : ""}.</span>
        </div>
      ) : null}
      <Tabs
        tabs={[
          ["overview", "Overview"],
          ["history", "Medical history"],
          ["bills", "Bills"],
        ]}
        value={tab}
        onChange={setTab}
      />
      <div>
        {tab === "overview" ? <Overview p={p} hospital={r.hospital.name} /> : null}
        {tab === "history" ? (
          <Panel>
            <DataTable
              rows={visits}
              pageSize={10}
              className="table--clickable"
              onRowClick={(c) => visitModal(p.id, c)}
              empty={{
                title: "No visits yet",
                text: "Consultations, prescriptions and results will build up here.",
              }}
              columns={[
                {
                  key: "d",
                  label: "Date",
                  className: "nowrap",
                  render: (c) => date(c.completedAt || c.bookedAt),
                },
                {
                  key: "id",
                  label: "Visit",
                  className: "nowrap",
                  render: (c) => <b style={{ color: "var(--text)" }}>{c.id}</b>,
                },
                { key: "t", label: "Type", className: "nowrap", render: (c) => c.type.name },
                {
                  key: "doc",
                  label: "Doctor",
                  className: "nowrap",
                  render: (c) => c.doctor?.name ?? "Any doctor",
                },
                { key: "dx", label: "Diagnosis", render: (c) => c.diagnosis || "—" },
                {
                  key: "rx",
                  label: "Prescription",
                  className: "nowrap",
                  render: (c) => {
                    const x = rxOf(c.id);
                    return x ? (
                      plural(x.drugs.length, "item")
                    ) : (
                      <span className="text-3">None</span>
                    );
                  },
                },
                {
                  key: "lab",
                  label: "Tests",
                  className: "nowrap",
                  render: (c) => {
                    const x = labOf(c.id);
                    return x ? (
                      plural(x.tests.length, "test")
                    ) : (
                      <span className="text-3">None</span>
                    );
                  },
                },
                {
                  key: "s",
                  label: "Status",
                  className: "nowrap",
                  render: (c) => <Badge status={c.status} />,
                },
              ]}
            />
          </Panel>
        ) : null}
        {tab === "bills" ? (
          <Panel>
            <DataTable
              rows={r.bills}
              pageSize={10}
              className="table--clickable"
              onRowClick={(b) => billModal(p.id, b.id)}
              empty={{ title: "No bills yet", text: "" }}
              columns={apiBillColumns(true)}
            />
          </Panel>
        ) : null}
      </div>
    </Screen>
  );
}

function InfoModal({
  title,
  sub,
  done,
  children,
}: {
  title: ReactNode;
  sub?: ReactNode;
  done: () => void;
  children: ReactNode;
}) {
  return (
    <Modal className="modal modal--lg" onClose={done}>
      <ModalHead title={title} sub={sub} onClose={done} />
      <div className="modal__body">{children}</div>
      <div className="modal__foot">
        <button className="btn btn--secondary" type="button" onClick={done}>
          Close
        </button>
      </div>
    </Modal>
  );
}

/** Each popup is fetched (and logged) once per opening. */
const once = { staleTime: Infinity, gcTime: 0, refetchOnWindowFocus: false } as const;

function visitModal(pid: string, row: ConsultationRow) {
  return openDialog((done) => <VisitModal pid={pid} row={row} done={() => done(undefined)} />);
}

function VisitModal({ pid, row, done }: { pid: string; row: ConsultationRow; done: () => void }) {
  const q = useQuery({
    queryKey: queryKeys.platform.patientItem(pid, "consultation", row.id),
    queryFn: () => platformService.consultation(pid, row.id),
    ...once,
  });
  const c: ApiConsultation | undefined = q.data;
  const rx = useQuery({
    queryKey: queryKeys.platform.patientItem(pid, "prescription", c?.pharmacyTaskId ?? ""),
    queryFn: () => platformService.prescription(pid, c!.pharmacyTaskId!),
    enabled: !!c?.pharmacyTaskId,
    ...once,
  });
  const lab = useQuery({
    queryKey: queryKeys.platform.patientItem(pid, "lab", c?.labTaskId ?? ""),
    queryFn: () => platformService.labRequest(pid, c!.labTaskId!),
    enabled: !!c?.labTaskId,
    ...once,
  });
  return (
    <InfoModal
      title={`${row.type.name} consultation`}
      sub={`${date(row.completedAt || row.bookedAt)} · ${row.id}`}
      done={done}
    >
      {q.isPending ? (
        <p className="text-3">Loading…</p>
      ) : q.isError || !c ? (
        <LoadError error={q.error} retry={() => q.refetch()} />
      ) : (
        <>
          <dl className="dgrid">
            <DField k="Date" empty="—">
              {dateTime(c.completedAt || c.bookedAt)}
            </DField>
            <DField k="Type" empty="—">
              {c.type.name}
            </DField>
            <DField k="Status" empty="—">
              <Badge status={c.status} />
            </DField>
            <DField k="Doctor" empty="—">
              {c.doctor ? c.doctor.name : "Any doctor"}
            </DField>
            <DField k="Follow-up" empty="—">
              {c.followUp ? date(c.followUp) : ""}
            </DField>
            <DField k="Visit" empty="—">
              {c.id}
            </DField>
          </dl>
          {c.vitals && c.vitals.bp ? (
            <>
              <div className="dsection-label">Vitals</div>
              <VitalsRow c={c as never} />
            </>
          ) : null}
          <div className="dsection-label">Clinical notes</div>
          <dl className="dgrid" style={{ gridTemplateColumns: "minmax(0,1fr)" }}>
            <DField k="Complaint" empty="—">
              {c.complaint}
            </DField>
            <DField k="History" empty="—">
              {c.history}
            </DField>
            <DField k="Examination" empty="—">
              {c.exam}
            </DField>
            <DField k="Diagnosis" empty="—">
              {c.diagnosis}
            </DField>
            <DField k="Notes" empty="—">
              {c.notes}
            </DField>
          </dl>
          {(c.amendments || []).length ? (
            <p className="text-3" style={{ fontSize: "var(--fs-xs)", marginTop: 10 }}>
              Amended {plural(c.amendments.length, "time")}, last by{" "}
              {c.amendments[c.amendments.length - 1].by.name}
            </p>
          ) : null}
          {rx.data ? (
            <>
              <div className="dsection-label">
                Prescription · <Badge status={rx.data.status} />
              </div>
              <table className="pay-lines">
                <tbody>
                  {rx.data.items.map((i, k) => (
                    <tr key={k}>
                      <td>
                        <b>{i.name}</b>
                        <div className="text-3">
                          {i.dose}, {i.freq.toLowerCase()}, {i.duration}
                        </div>
                      </td>
                      <td>
                        {i.dispensed}/{i.billQty} dispensed
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </>
          ) : rx.isError ? (
            <LoadError error={rx.error} retry={() => rx.refetch()} />
          ) : null}
          {lab.data ? (
            <>
              <div className="dsection-label">
                Laboratory · <Badge status={lab.data.status} />
              </div>
              <table className="pay-lines">
                <tbody>
                  {lab.data.tests.map((x, k) => (
                    <tr key={k}>
                      <td>
                        <b>{x.name}</b>
                        {x.result && x.result.comment ? (
                          <div className="text-3">{x.result.comment}</div>
                        ) : null}
                      </td>
                      <td>
                        <ResultValue x={x} />
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </>
          ) : lab.isError ? (
            <LoadError error={lab.error} retry={() => lab.refetch()} />
          ) : null}
        </>
      )}
    </InfoModal>
  );
}

function billModal(pid: string, billId: string) {
  return openDialog((done) => <BillModal pid={pid} billId={billId} done={() => done(undefined)} />);
}

function BillModal({ pid, billId, done }: { pid: string; billId: string; done: () => void }) {
  const q = useQuery({
    queryKey: queryKeys.platform.patientItem(pid, "bill", billId),
    queryFn: () => platformService.bill(pid, billId),
    ...once,
  });
  const b: ApiBill | undefined = q.data;
  const t = b?.totals;
  return (
    <InfoModal
      title={`Bill ${billId}`}
      sub={
        b && t ? (
          <>
            {b.service} · {date(b.createdAt)} · <Badge status={t.status} />
          </>
        ) : undefined
      }
      done={done}
    >
      {q.isPending ? (
        <p className="text-3">Loading…</p>
      ) : q.isError || !b || !t ? (
        <LoadError error={q.error} retry={() => q.refetch()} />
      ) : (
        <>
          <table className="pay-lines">
            <tbody>
              {b.lines.map((l, i) => (
                <tr key={i}>
                  <td>
                    {l.desc}
                    {l.qty > 1 ? <span className="text-3"> × {l.qty}</span> : null}
                  </td>
                  <td>{money(l.amount)}</td>
                </tr>
              ))}
              <tr>
                <td>
                  <b>Total</b>
                </td>
                <td>
                  <b>{money(t.total)}</b>
                </td>
              </tr>
              <tr>
                <td>Paid</td>
                <td>{money(t.paid)}</td>
              </tr>
              {t.refunded ? (
                <tr>
                  <td>Refunded</td>
                  <td>−{money(t.refunded)}</td>
                </tr>
              ) : null}
              <tr>
                <td>
                  <b>Balance</b>
                </td>
                <td>
                  <b className={t.balance ? "text-danger" : undefined}>{money(t.balance)}</b>
                </td>
              </tr>
            </tbody>
          </table>
          <div className="dsection-label">Payments on this bill</div>
          <DataTable
            rows={b.transactions}
            pageSize={6}
            className="table--compact"
            empty={{ title: "No payments yet", text: "" }}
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
              { key: "d", label: "Date", className: "nowrap", render: (x) => dateTime(x.at) },
              {
                key: "m",
                label: "Method",
                className: "nowrap",
                render: (x) => (
                  <>
                    {x.method}
                    {x.reference ? (
                      <div className="text-3" style={{ fontSize: "var(--fs-xs)" }}>
                        {x.reference}
                      </div>
                    ) : null}
                  </>
                ),
              },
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
                key: "by",
                label: "Received by",
                className: "nowrap",
                render: (x) => x.recordedBy?.name,
              },
            ]}
          />
        </>
      )}
    </InfoModal>
  );
}

/* ------------------------------------------------------------------ */
/* Finance (§16.5)                                                     */
/* ------------------------------------------------------------------ */

export function ApiAdminFinanceScreen() {
  const fin = usePlatformFinance();
  const [kind, setKind] = useSticky<FinanceGranularity>("sa.fin.api", "monthly");
  const s = usePlatformSeries(kind);
  const [busy, setBusy] = useState(false);
  const d = fin.data;
  const pts = s.data?.points ?? [];
  const top = d?.topThisYear ?? [];

  async function exportCsv() {
    setBusy(true);
    await runApi(() => platformService.exportCsv(), { success: "Exported." });
    setBusy(false);
  }

  return (
    <Screen title="Finance">
      <PageHeader
        title="Finance"
        lede={
          d ? (
            <>
              {d.commissionLong}{" "}
              {lvl("settings") >= 3 ? (
                <Link href={routes.admin.settings} onClick={() => setSticky("sa.stab", "platform")}>
                  Change commission
                </Link>
              ) : null}
            </>
          ) : (
            " "
          )
        }
      >
        {lvl("finance") >= 2 ? (
          <button className="btn btn--secondary" type="button" disabled={busy} onClick={exportCsv}>
            <Icon name="download" className="icon--sm" />
            {busy ? "Exporting…" : "Export CSV"}
          </button>
        ) : null}
      </PageHeader>
      {fin.isError ? <LoadError error={fin.error} retry={() => fin.refetch()} /> : null}
      <div className="kpis kpis--4">
        <Kpi label="Our revenue this month" value={d ? money(d.kpis.month) : "…"} />
        <Kpi label="Our revenue this year" value={d ? money(d.kpis.year) : "…"} />
        <Kpi label="Our revenue all time" value={d ? money(d.kpis.allTime) : "…"} />
        <Kpi
          label="Hospital collections this month"
          value={d ? money(d.kpis.hospitalCollectionsThisMonth) : "…"}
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
                ["monthly", "Monthly"],
              ]}
            />
          </div>
          {s.isError ? <LoadError error={s.error} retry={() => s.refetch()} /> : null}
          <AreaChart
            className="chart--sm"
            labels={pts.map((x) => x.label)}
            tipFormat={(l) => pts.find((x) => x.label === l)?.tip || l}
            ariaLabel="Commission received over time"
            series={[
              {
                key: "fee",
                name: "Commission",
                color: "--series-1",
                values: pts.map((x) => x.value),
              },
            ]}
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
            labels={top.map((r) => r.code)}
            tipLabels={top.map((r) => r.name)}
            ariaLabel="Commission by hospital this year"
            series={[
              {
                key: "y",
                name: "Commission this year",
                color: "--series-1",
                values: top.map((r) => r.value),
              },
            ]}
          />
        </Panel>
      </div>
      <Panel>
        <h3 className="panel__title">By hospital</h3>
        <div style={{ marginTop: 14 }}>
          <DataTable
            rows={d?.byHospital ?? []}
            loading={fin.isPending}
            rowId={(r) => r.hospital.id}
            pageSize={10}
            className="table--clickable"
            onRowClick={(r) => {
              hospTab(r.hospital.id, "transactions");
              go(routes.admin.hospital(r.hospital.id));
            }}
            columns={[
              {
                key: "h",
                label: "Hospital",
                render: (r) => (
                  <div className="member-cell">
                    <HospLogo h={r.hospital as unknown as Hospital} className="hosp-logo--sm" />
                    <b style={{ color: "var(--text)" }}>{r.hospital.name}</b>
                  </div>
                ),
              },
              {
                key: "c",
                label: "Collected this month",
                className: "num nowrap",
                render: (r) => money(r.collectedThisMonth),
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
              {
                key: "a",
                label: "All time",
                className: "num nowrap",
                render: (r) => money(r.allTime),
              },
              {
                key: "s",
                label: "Status",
                className: "nowrap",
                render: (r) => <Badge status={r.hospital.status} />,
              },
            ]}
          />
        </div>
      </Panel>
    </Screen>
  );
}

/* ------------------------------------------------------------------ */
/* Settings (§16.6–16.9)                                               */
/* ------------------------------------------------------------------ */

type STab = "platform" | "users" | "roles" | "audit";

export function ApiAdminSettingsScreen() {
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

function PlatformInfo() {
  const q = usePlatformSettings();
  if (q.isPending) return <PageSkeleton tiles={0} />;
  if (q.isError || !q.data) return <LoadError error={q.error} retry={() => q.refetch()} />;
  // Remount the forms when the saved values change, so they start from the server's copy.
  return <PlatformForms key={JSON.stringify(q.data)} P={q.data} />;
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

function PlatformForms({ P }: { P: PlatformSettings }) {
  const canInfo = lvl("settings") >= 2;
  const canFee = lvl("settings") >= 3;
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
  const [bad, setBad] = useState<string[]>([]);
  const [err, setErr] = useState("");
  const [busy, setBusy] = useState(false);
  const cm0 = P.commission;
  const [cm, setCm] = useState({
    type: cm0.type,
    rate: cm0.rate ? String(cm0.rate) : "",
    cap: cm0.cap ? String(cm0.cap) : "",
    fixed: cm0.fixed ? String(cm0.fixed) : "",
    appliesTo: cm0.appliesTo,
    settlement: cm0.settlement,
  });
  const [cerr, setCerr] = useState("");
  const [cbusy, setCbusy] = useState(false);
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
        className={cx("input", bad.includes(k) && "is-invalid")}
        type={type}
        placeholder={ph}
        value={v[k]}
        readOnly={!canInfo}
        onChange={(e) => setV({ ...v, [k]: e.target.value })}
      />
    </label>
  );

  async function saveInfo(e: FormEvent) {
    e.preventDefault();
    if (v.supportEmail.trim() && !EMAIL.test(v.supportEmail.trim())) {
      setBad(["supportEmail"]);
      return setErr("Check the support email address.");
    }
    // Send only what changed (§16.6: fields left out stay as they are).
    const body = Object.fromEntries(
      (Object.keys(v) as PKey[])
        .map((k) => [k, v[k].trim()] as const)
        .filter(([k, x]) => x !== (P[k] ?? "")),
    );
    setBad([]);
    setErr("");
    if (!Object.keys(body).length) return toast("Platform info saved.");
    setBusy(true);
    await runApi(() => platformService.saveSettings(body), {
      invalidate: PLATFORM,
      success: "Platform info saved.",
      onFieldErrors: (fe) => {
        setBad(Object.keys(fe));
        setErr(Object.values(fe)[0]);
      },
      onError: (x) => setErr(x.message),
    });
    setBusy(false);
  }

  async function saveCommission(e: FormEvent) {
    e.preventDefault();
    const rate = +cm.rate;
    const fx = +cm.fixed;
    if (!fixed && !(rate > 0 && rate <= 100)) return setCerr("Enter a rate between 0 and 100%.");
    if (fixed && !(fx > 0)) return setCerr("Enter the fee per payment.");
    setCerr("");
    setCbusy(true);
    const body: Commission = {
      type: cm.type,
      rate: fixed ? cm0.rate : rate,
      cap: fixed ? cm0.cap : +cm.cap || 0,
      fixed: fixed ? fx : cm0.fixed,
      appliesTo: cm.appliesTo,
      settlement: cm.settlement,
    };
    await runApi(() => platformService.saveCommission(body), {
      invalidate: PLATFORM,
      success: "Commission saved. It applies to new payments.",
      onError: (x) => setCerr(firstError(x)),
    });
    setCbusy(false);
  }

  return (
    <div className="stack" style={{ "--gap": "20px" } as React.CSSProperties}>
      <Panel>
        <form noValidate onSubmit={saveInfo}>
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
                  disabled={!canInfo}
                  onChange={(x) => setV({ ...v, currency: x })}
                  options={CURRENCIES}
                />
              </label>
              <label className="field">
                <span className="field__label">Time zone</span>
                <Select
                  value={v.timezone}
                  disabled={!canInfo}
                  onChange={(x) => setV({ ...v, timezone: x })}
                  options={["Africa/Lagos", "Africa/Accra", "Africa/Nairobi"]}
                />
              </label>
            </div>
          </SplitSection>
          <span className="field__error">{err}</span>
          {canInfo ? (
            <div className="form-actions">
              <button className="btn btn--primary" type="submit" disabled={busy}>
                {busy ? "Saving…" : "Save platform info"}
              </button>
            </div>
          ) : null}
        </form>
      </Panel>
      <Panel>
        <form noValidate onSubmit={saveCommission}>
          <h3 className="panel__title">Commission settings</h3>
          <p className="text-2" style={{ fontSize: "var(--fs-sm)", marginTop: 2 }}>
            What T-Medical earns on the money hospitals receive.
          </p>
          <fieldset disabled={!canFee} style={{ border: 0, padding: 0, margin: "20px 0 0" }}>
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
                    disabled={!canFee}
                    onChange={(x) => setCm({ ...cm, appliesTo: x as Commission["appliesTo"] })}
                    options={["All hospital payments", "Online payments only"]}
                  />
                </label>
                <label className="field">
                  <span className="field__label">Settlement</span>
                  <Select
                    value={cm.settlement}
                    disabled={!canFee}
                    onChange={(x) => setCm({ ...cm, settlement: x as Commission["settlement"] })}
                    options={["Daily", "Weekly", "Monthly"]}
                  />
                </label>
              </div>
            </SplitSection>
          </fieldset>
          <span className="field__error">{cerr}</span>
          {canFee ? (
            <div className="form-actions">
              <button className="btn btn--primary" type="submit" disabled={cbusy}>
                {cbusy ? "Saving…" : "Save commission"}
              </button>
            </div>
          ) : null}
        </form>
      </Panel>
    </div>
  );
}

function PlatformUsers() {
  const manage = lvl("settings") >= 3;
  const paging = usePaging("sa.users", 10);
  const q = usePlatformUsers({ page: paging.apiPage, size: paging.size });
  const me = C.me();

  async function setStatus(u: ApiSuperAdmin, to: "Active" | "Disabled") {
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
    await runApi(() => platformService.setUserStatus(u.id, to), {
      invalidate: PLATFORM,
      success: `${u.name} ${to === "Active" ? "enabled" : "disabled"}.`,
    });
  }
  // Server messages: "Invite sent to …" / "Password reset link sent to …".
  const resend = (u: ApiSuperAdmin) => runApi(() => platformService.resendInvite(u.id));
  const reset = (u: ApiSuperAdmin) => runApi(() => platformService.sendPasswordReset(u.id));

  return (
    <Panel>
      <div className="panel__title-row">
        <div>
          <h3 className="panel__title">Platform users</h3>
          <p className="text-2" style={{ fontSize: "var(--fs-sm)", marginTop: 2 }}>
            People at T-Medical who can sign in to this admin.
          </p>
        </div>
        {manage ? (
          <button className="btn btn--primary" type="button" onClick={() => userDialog()}>
            <Icon name="user-plus" className="icon--sm" />
            Add user
          </button>
        ) : null}
      </div>
      {q.isError ? (
        <div style={{ marginTop: 16 }}>
          <LoadError error={q.error} retry={() => q.refetch()} />
        </div>
      ) : null}
      <div style={{ marginTop: 16 }}>
        <DataTable
          rows={q.data?.content ?? []}
          loading={q.isPending}
          server={paging.server(q.data?.totalElements ?? 0)}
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
            { key: "r", label: "Role", className: "nowrap", render: (u) => u.role.name },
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
              render: (u) => <Badge status={u.status} />,
            },
            ...(manage
              ? [
                  {
                    key: "x",
                    label: "",
                    className: "nowrap",
                    render: (u: ApiSuperAdmin) => (
                      <>
                        <button
                          className="btn btn--ghost btn--sm"
                          type="button"
                          onClick={() => userDialog(u)}
                        >
                          Edit
                        </button>
                        {u.status === "Invited" ? (
                          <button
                            className="btn btn--ghost btn--sm"
                            type="button"
                            onClick={() => resend(u)}
                          >
                            Resend invite
                          </button>
                        ) : null}
                        {u.status === "Active" && u.id !== me?.id ? (
                          <button
                            className="btn btn--ghost btn--sm"
                            type="button"
                            onClick={() => reset(u)}
                          >
                            Reset password
                          </button>
                        ) : null}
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
                ]
              : []),
          ]}
        />
      </div>
    </Panel>
  );
}

function userDialog(u?: ApiSuperAdmin) {
  return openDialog((done) => <UserDialog u={u} done={() => done(undefined)} />);
}

function UserDialog({ u, done }: { u?: ApiSuperAdmin; done: () => void }) {
  const roles = usePlatformRoles();
  const list = roles.data ?? [];
  const [v, setV] = useState({
    name: u?.name || "",
    email: u?.email || "",
    phone: u?.phone || "",
    roleId: u?.role.id || "",
  });
  const roleId = v.roleId || list.find((r) => !r.locked)?.id || list[0]?.id || "";
  const [bad, setBad] = useState<string[]>([]);
  const [err, setErr] = useState("");
  const [busy, setBusy] = useState(false);

  async function submit(e: FormEvent) {
    e.preventDefault();
    const miss = (["name", "email"] as const).filter((k) => !v[k].trim());
    const wrong = v.email.trim() && !EMAIL.test(v.email.trim()) ? ["email"] : [];
    setBad([...miss, ...wrong]);
    if (miss.length) return setErr("Fill in the highlighted fields.");
    if (wrong.length) return setErr("Check the highlighted email address.");
    if (!roleId) return setErr("Choose a role.");
    setErr("");
    setBusy(true);
    const body = u
      ? // PATCH: only what changed. The email can't change (§16.7).
        Object.fromEntries(
          (
            [
              ["name", v.name.trim(), u.name],
              ["phone", v.phone.trim(), u.phone || ""],
              ["roleId", roleId, u.role.id],
            ] as const
          )
            .filter(([, x, was]) => x !== was)
            .map(([k, x]) => [k, x]),
        )
      : {
          name: v.name.trim(),
          email: v.email.trim().toLowerCase(),
          phone: v.phone.trim(),
          roleId,
        };
    const r = await runApi(
      () => (u ? platformService.saveUser(u.id, body) : platformService.addUser(body)),
      {
        invalidate: PLATFORM,
        success: u ? "User updated." : "Invitation sent.",
        onFieldErrors: (fe) => {
          setBad(Object.keys(fe));
          setErr(Object.values(fe)[0]);
        },
        onError: (x) => {
          setErr(x.message);
          if (/email/i.test(x.message)) setBad(["email"]);
        },
      },
    );
    setBusy(false);
    if (r) done();
  }

  return (
    <Modal className="modal modal--md" onClose={done}>
      <form noValidate style={{ display: "contents" }} onSubmit={submit}>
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
                readOnly={!!u}
                title={u ? "The email can’t change. It’s what they sign in with." : undefined}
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
              value={roleId}
              invalid={bad.includes("roleId")}
              onChange={(x) => setV({ ...v, roleId: x })}
              placeholder={roles.isPending ? "Loading roles…" : "Choose a role"}
              options={list.map((r) => ({
                value: r.id,
                label: r.description ? `${r.name} · ${r.description}` : r.name,
              }))}
            />
          </label>
          <span className="field__error">{err}</span>
        </div>
        <div className="modal__foot">
          <button className="btn btn--secondary" type="button" onClick={done}>
            Cancel
          </button>
          <button className="btn btn--primary" type="submit" disabled={busy}>
            {busy ? "Saving…" : u ? "Save changes" : "Send invitation"}
          </button>
        </div>
      </form>
    </Modal>
  );
}

/** Save a role from the checklist dialog: errors are thrown so the dialog shows them. */
async function saveRole(
  r: ApiPlatformRole | undefined,
  v: { name: string; description: string; perms: Record<string, number> },
) {
  try {
    await (r ? platformService.saveRole(r.id, v) : platformService.addRole(v));
    await getQueryClient().invalidateQueries({ queryKey: queryKeys.platform.all });
    toast(r ? "Role saved." : `${v.name} created.`);
  } catch (e) {
    throw new Error(firstError(ApiError.from(e)));
  }
}

function roleEditor(r?: ApiPlatformRole) {
  roleDialog({
    title: r ? `Edit ${r.name}` : "Create a platform role",
    sub: "Choose what T-Medical team members with this role can see and do.",
    areas: C.PLATFORM_AREAS,
    role: r,
    onSave: (v) => saveRole(r, v),
  });
}

function PlatformRoles() {
  const manage = lvl("settings") >= 3;
  const q = usePlatformRoles();

  async function del(r: ApiPlatformRole) {
    if (
      !(await confirm({
        title: `Delete ${r.name}?`,
        text: "This can’t be undone.",
        confirmLabel: "Delete role",
        tone: "danger",
      }))
    )
      return;
    await runApi(() => platformService.deleteRole(r.id), {
      invalidate: PLATFORM,
      success: `${r.name} deleted.`,
    });
  }

  return (
    <Panel>
      <div className="panel__title-row">
        <div>
          <h3 className="panel__title">Platform roles</h3>
          <p className="text-2" style={{ fontSize: "var(--fs-sm)", marginTop: 2 }}>
            What each T-Medical team member can do. Hospital roles are managed by each hospital.
          </p>
        </div>
        {manage ? (
          <button className="btn btn--primary" type="button" onClick={() => roleEditor()}>
            <Icon name="plus" className="icon--sm" />
            Add role
          </button>
        ) : null}
      </div>
      {q.isError ? (
        <div style={{ marginTop: 16 }}>
          <LoadError error={q.error} retry={() => q.refetch()} />
        </div>
      ) : null}
      <div style={{ marginTop: 16 }}>
        <DataTable
          rows={q.data ?? []}
          loading={q.isPending}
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
              render: (r) => {
                const on = C.PLATFORM_AREAS.filter((a) => r.perms[a.key]);
                return (
                  <div className="tags" style={{ margin: 0 }}>
                    {on.length ? (
                      on.map((a) => (
                        <span key={a.key} className="tag">
                          {a.label}: {a.levels[r.perms[a.key]]}
                        </span>
                      ))
                    ) : (
                      <span className="text-3">No access</span>
                    )}
                  </div>
                );
              },
            },
            {
              key: "u",
              label: "Users",
              className: "num nowrap",
              render: (r) => r.userCount ?? 0,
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
                ) : manage ? (
                  <>
                    <button
                      className="btn btn--ghost btn--sm"
                      type="button"
                      onClick={() => roleEditor(r)}
                    >
                      Edit
                    </button>
                    <button
                      className="btn btn--ghost btn--sm"
                      type="button"
                      style={{ color: "var(--danger)" }}
                      disabled={!!r.userCount}
                      title={
                        r.userCount ? "People still have this role. Move them first." : undefined
                      }
                      onClick={() => del(r)}
                    >
                      Delete
                    </button>
                  </>
                ) : null,
            },
          ]}
        />
      </div>
    </Panel>
  );
}

function AuditLogs() {
  const [f, setF] = useSticky("sa.audit", { q: "", h: "", k: "" });
  const hs = useHospitals({ size: 100 });
  const q = useDebounced(f.q.trim());
  const filters = { q, where: f.h, kind: f.k as "super" | "views" | "" };
  const paging = usePaging(JSON.stringify(filters), 20);
  const list = usePlatformAudit({ ...filters, page: paging.apiPage, size: paging.size });
  const cols = auditColumns<PlatformAuditEntry>();
  cols.splice(2, 0, {
    key: "h",
    label: "Where",
    className: "nowrap",
    render: (a) =>
      a.hospitalName ? (
        <span title={a.hospitalName}>
          {hs.data?.content.find((x) => x.name === a.hospitalName)?.code ?? a.hospitalName}
        </span>
      ) : (
        <span className="text-3">Platform</span>
      ),
  });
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
            ...(hs.data?.content ?? []).map((h) => ({ value: h.id, label: h.name })),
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
      {list.isError ? (
        <div style={{ marginTop: 14 }}>
          <LoadError error={list.error} retry={() => list.refetch()} />
        </div>
      ) : null}
      <div style={{ marginTop: 14 }}>
        <DataTable
          rows={list.data?.content ?? []}
          loading={list.isPending}
          server={paging.server(list.data?.totalElements ?? 0)}
          className="table--compact"
          empty={{ title: "No matching events", text: "" }}
          columns={cols}
        />
      </div>
    </Panel>
  );
}
