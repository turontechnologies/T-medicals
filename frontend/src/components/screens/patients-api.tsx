"use client";

/**
 * Patients against the real API (contract §5): the list, and the profile with the
 * sections the server allows (`can`). Reuses the demo screens' layout and dialogs;
 * the demo versions stay in patients.tsx.
 *
 * Author: Adedara Samuel
 */
import { useQuery } from "@tanstack/react-query";
import Link from "next/link";

import { payBill } from "@/components/tm/api-payment";
import { type Column, DataTable, usePaging } from "@/components/tm/data-table";
import { Select } from "@/components/tm/fields";
import { Avatar, Badge, EmptyState, Icon, PatientCell } from "@/components/tm/icon";
import { PageSkeleton } from "@/components/tm/loading";
import { LoadError } from "@/components/tm/load-error";
import { ask } from "@/components/tm/overlay";
import { Screen } from "@/components/tm/screen";
import { routes } from "@/config/routes";
import {
  usePatient,
  usePatientActivity,
  usePatientBills,
  usePatients,
} from "@/hooks/queries/use-patients";
import { useDebounced } from "@/hooks/use-debounced";
import { ApiError } from "@/lib/api/api-error";
import { refHref } from "@/lib/api/refs";
import { runApi } from "@/lib/api/run";
import { queryKeys } from "@/lib/query/query-keys";
import * as C from "@/lib/tm/core";
import { date, dateTime, money, plural } from "@/lib/tm/format";
import { go } from "@/lib/tm/go";
import { useSticky } from "@/lib/tm/use-sticky";
import { patientsService } from "@/services/patients.service";
import type {
  ApiAuditEntry,
  ApiPatient,
  BillRow,
  PatientCan,
  PatientRow,
} from "@/types/api-models";

import { auditColumns, BackLink, DField, PageHeader, Panel, Tabs } from "./common";
import { bookDialog, registerDialog } from "./patient-dialogs";

const hospitalName = () => {
  const m = C.me();
  return m && m.kind === "staff" ? (m.hospital?.name ?? "your hospital") : "your hospital";
};

/* ------------------------------------------------------------------ */
/* Bill rows (also used by the finance screens)                        */
/* ------------------------------------------------------------------ */

export function apiBillColumns(compact = false): Column<BillRow>[] {
  return [
    {
      key: "id",
      label: "Bill",
      className: "nowrap",
      render: (b) => <b style={{ color: "var(--text)" }}>{b.id}</b>,
    },
    ...(compact
      ? []
      : [
          {
            key: "p",
            label: "Patient",
            render: (b: BillRow) => <PatientCell person={b.patient} />,
          },
        ]),
    { key: "s", label: "Service", className: "nowrap", render: (b) => b.service },
    { key: "t", label: "Billed", className: "num nowrap", render: (b) => money(b.totals.total) },
    { key: "pd", label: "Paid", className: "num nowrap", render: (b) => money(b.totals.net) },
    {
      key: "bal",
      label: "Balance",
      className: "num nowrap",
      render: (b) =>
        b.totals.balance ? <b className="text-danger">{money(b.totals.balance)}</b> : money(0),
    },
    {
      key: "st",
      label: "Status",
      className: "nowrap",
      render: (b) => (
        <>
          <Badge status={b.totals.status} />
          {b.refundStatus === "Requested" ? (
            <>
              {" "}
              <Badge status="Refund requested" tone="warning" />
            </>
          ) : null}
        </>
      ),
    },
    { key: "d", label: "Date", className: "nowrap", render: (b) => date(b.createdAt) },
  ];
}

/* ------------------------------------------------------------------ */
/* List                                                                */
/* ------------------------------------------------------------------ */

export function ApiPatientsScreen() {
  return (
    <Screen title="Patients" perm={["patients", 1]}>
      <PatientList />
    </Screen>
  );
}

function PatientList() {
  const [q, setQ] = useSticky("patients.q", "");
  const [status, setStatus] = useSticky("patients.status", "");
  const [sex, setSex] = useSticky("patients.sex", "");
  const search = useDebounced(q.trim());
  const paging = usePaging(`${search}|${status}|${sex}`);
  const list = usePatients({
    q: search,
    status: status as PatientRow["status"] | "",
    sex: sex as "Female" | "Male" | "",
    page: paging.apiPage,
    size: paging.size,
  });
  const total = list.data?.totalElements ?? 0;
  const filtered = !!(search || status || sex);
  const canPay = C.can("finance", 2);

  const columns: Column<PatientRow>[] = [
    { key: "n", label: "Patient", render: (p) => <PatientCell person={p} /> },
    { key: "a", label: "Sex / age", className: "nowrap", render: (p) => `${p.sex} · ${p.age}` },
    { key: "ph", label: "Phone", className: "nowrap", render: (p) => p.phone },
    {
      key: "h",
      label: "HMO",
      className: "nowrap",
      render: (p) => (p.hmo ? p.hmo.provider : <span className="text-3">Self-pay</span>),
    },
    {
      key: "lv",
      label: "Last visit",
      className: "nowrap",
      render: (p) =>
        p.lastVisitAt ? date(p.lastVisitAt) : <span className="text-3">No visits yet</span>,
    },
    {
      key: "s",
      label: "Status",
      className: "nowrap",
      render: (p) => (
        <>
          <Badge status={p.status} />
          {p.status === "Pending payment" && canPay && p.registrationBillId ? (
            <button
              className="btn btn--soft btn--sm"
              type="button"
              style={{ marginLeft: 6 }}
              onClick={() => payBill(p.registrationBillId!)}
            >
              Take {p.registrationBalance ? money(p.registrationBalance) : "fee"}
            </button>
          ) : null}
        </>
      ),
    },
  ];

  return (
    <>
      <PageHeader
        title="Patients"
        lede={
          list.isPending
            ? `Patients registered at ${hospitalName()}.`
            : filtered
              ? `${plural(total, "patient")} match.`
              : `${plural(total, "registered patient")} at ${hospitalName()}.`
        }
      >
        {C.can("patients", 2) ? (
          <button className="btn btn--primary" type="button" onClick={() => registerDialog()}>
            <Icon name="user-plus" className="icon--sm" />
            Register patient
          </button>
        ) : null}
      </PageHeader>
      <section className="panel">
        <div className="table-toolbar__filters">
          <div className="input-icon" style={{ flex: "0 1 340px", minWidth: 220 }}>
            <Icon name="search" className="icon--sm" />
            <input
              className="input"
              placeholder="Search name, patient ID or phone"
              value={q}
              onChange={(e) => setQ(e.target.value)}
            />
          </div>
          <Select
            style={{ width: "auto" }}
            aria-label="Status"
            value={status}
            onChange={setStatus}
            options={[
              { value: "", label: "All statuses" },
              "Active",
              "Pending payment",
              "Suspended",
            ]}
          />
          <Select
            style={{ width: "auto" }}
            aria-label="Sex"
            value={sex}
            onChange={setSex}
            options={[{ value: "", label: "Any sex" }, "Female", "Male"]}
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
            server={paging.server(total)}
            pageSizes={[10, 25, 50]}
            className="table--clickable"
            empty={
              filtered
                ? {
                    title: "No patients match",
                    text: "Try a different search, or register the patient.",
                  }
                : { title: "No patients yet", text: "Registered patients will appear here." }
            }
            onRowClick={(p) => go(routes.patient(p.id))}
            columns={columns}
          />
        </div>
      </section>
    </>
  );
}

/* ------------------------------------------------------------------ */
/* Profile                                                             */
/* ------------------------------------------------------------------ */

type PTab = "overview" | "history" | "bills" | "activity";

export function ApiPatientScreen({ id }: { id: string }) {
  const q = usePatient(id);
  const p = q.data?.patient;
  return (
    <Screen title={p?.name || "Patient"} perm={["patients", 1]}>
      {q.isPending ? (
        <PageSkeleton tiles={0} />
      ) : q.isError ? (
        ApiError.from(q.error).isNotFound ? (
          <div className="card">
            <EmptyState
              title="Patient not found"
              action={
                <Link className="btn btn--primary" href={routes.patients}>
                  Back to patients
                </Link>
              }
            />
          </div>
        ) : (
          <LoadError error={q.error} retry={() => q.refetch()} />
        )
      ) : p ? (
        <Profile p={p} can={q.data!.can} />
      ) : null}
    </Screen>
  );
}

function Profile({ p, can }: { p: ApiPatient; can: PatientCan }) {
  const [tabPick, setTab] = useSticky<PTab>(`patient.tab.${p.id}`, "overview");
  const tabs = (
    [
      ["overview", "Overview"],
      can.notes || can.prescriptions || can.lab ? ["history", "Medical history"] : null,
      can.bills ? ["bills", "Bills"] : null,
      can.activity ? ["activity", "Activity log"] : null,
    ] as ([PTab, string] | null)[]
  ).filter((x): x is [PTab, string] => !!x);
  const tab = tabs.some(([k]) => k === tabPick) ? tabPick : "overview";

  async function setStatus(to: "Active" | "Suspended") {
    let reason: string | undefined;
    if (to === "Suspended") {
      const a = await ask({
        title: `Suspend ${p.name}?`,
        text: "A suspended patient can’t be booked. Their records are kept.",
        label: "Reason",
        placeholder: "e.g. Duplicate record of HSH-000011",
        confirm: "Suspend patient",
        tone: "danger",
        required: true,
      });
      if (!a) return;
      reason = a.text;
    }
    await runApi(() => patientsService.setStatus(p.id, to, reason), {
      invalidate: [queryKeys.patients.all],
      success: to === "Suspended" ? `${p.name} is suspended.` : `${p.name} is reactivated.`,
    });
  }

  return (
    <>
      <BackLink href={routes.patients} />
      <section className="panel profile-head">
        <Avatar person={p} className="avatar--xl" />
        <div className="profile-head__main">
          <div className="row" style={{ "--gap": "10px" } as React.CSSProperties}>
            <h2 className="profile-head__name">{p.name}</h2>
            <Badge status={p.status} />
            {p.credit ? <span className="badge badge--info">{money(p.credit)} credit</span> : null}
          </div>
          <div className="profile-head__meta">
            {p.id} · {p.sex}, {p.age} years · {p.phone}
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
        <div className="profile-head__actions">
          {p.status === "Pending payment" && C.can("finance", 2) && p.registrationBillId ? (
            <button
              className="btn btn--primary"
              type="button"
              onClick={() => payBill(p.registrationBillId!)}
            >
              <Icon name="wallet" className="icon--sm" />
              Take registration fee
            </button>
          ) : null}
          {can.book ? (
            <button
              className="btn btn--primary"
              type="button"
              onClick={() =>
                bookDialog(p.id, { id: p.id, name: p.name, phone: p.phone, photo: p.photo })
              }
            >
              <Icon name="stethoscope" className="icon--sm" />
              Book consultation
            </button>
          ) : null}
          {can.edit ? (
            <button className="btn btn--secondary" type="button" onClick={() => registerDialog(p)}>
              <Icon name="edit" className="icon--sm" />
              Edit
            </button>
          ) : null}
          {can.suspend && p.status !== "Suspended" ? (
            <button
              className="btn btn--secondary"
              type="button"
              onClick={() => setStatus("Suspended")}
            >
              Suspend
            </button>
          ) : null}
          {can.suspend && p.status === "Suspended" ? (
            <button className="btn btn--primary" type="button" onClick={() => setStatus("Active")}>
              Reactivate
            </button>
          ) : null}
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
      <Tabs tabs={tabs} value={tab} onChange={setTab} />
      <div>
        {tab === "overview" ? <Overview p={p} /> : null}
        {tab === "history" ? <History id={p.id} /> : null}
        {tab === "bills" ? <Bills id={p.id} /> : null}
        {tab === "activity" ? <Activity id={p.id} /> : null}
      </div>
    </>
  );
}

/** Patient and next-of-kin details. The Super Admin record shows the hospital instead of who registered them. */
export function Overview({ p, hospital }: { p: ApiPatient; hospital?: string }) {
  return (
    <>
      <section className="detail-card">
        <div className="detail-card__head">
          <h3 className="detail-card__title">Patient Details</h3>
        </div>
        <div className="detail-card__body">
          <dl className="dgrid">
            <DField k="Patient ID">{p.id}</DField>
            <DField k="Name">{p.name}</DField>
            <DField k="Status">
              <Badge status={p.status} />
            </DField>
            <DField k="Sex">{p.sex}</DField>
            <DField k="Date of birth">
              {date(p.dob)} <span className="text-3">({p.age} years)</span>
            </DField>
            <DField k="Phone">{p.phone}</DField>
            <DField k="Email">{p.email}</DField>
            <DField k="Address">{p.address}</DField>
            <DField k="Registered">{dateTime(p.registeredAt || p.createdAt)}</DField>
            <DField k="Blood group">{p.blood}</DField>
            <DField k="Genotype">{p.genotype}</DField>
            <DField k="Allergies">{(p.allergies || []).join(", ") || "None known"}</DField>
            <DField k="Existing conditions">
              {(p.conditions || []).join(", ") || "None recorded"}
            </DField>
            <DField k="Current medications">
              {(p.medications || []).join(", ") || "None recorded"}
            </DField>
            <DField k="HMO">{p.hmo ? p.hmo.provider : "Self-pay"}</DField>
            <DField k="HMO number">{p.hmo ? p.hmo.number : ""}</DField>
            {hospital ? (
              <DField k="Hospital">{hospital}</DField>
            ) : (
              <DField k="Registered by">{p.createdBy?.name}</DField>
            )}
          </dl>
        </div>
      </section>
      <section className="detail-card">
        <div className="detail-card__head">
          <h3 className="detail-card__title">Next of Kin</h3>
        </div>
        <div className="detail-card__body">
          <dl className="dgrid">
            <DField k="Name">{p.nok?.name}</DField>
            <DField k="Relationship">{p.nok?.relationship}</DField>
            <DField k="Phone">{p.nok?.phone}</DField>
            {p.nok && (p.nok.email || p.nok.address) ? (
              <>
                <DField k="Email">{p.nok.email}</DField>
                <DField k="Address">{p.nok.address}</DField>
              </>
            ) : null}
          </dl>
        </div>
      </section>
    </>
  );
}

/** The timeline (§5.6): the server leaves out the events this user may not see. */
function History({ id }: { id: string }) {
  const q = useQuery({
    queryKey: queryKeys.patients.section(id, "history"),
    queryFn: () => patientsService.history(id),
  });
  const rows = (q.data ?? []).map((e, i) => ({ ...e, id: `${e.at}-${i}` }));
  return (
    <Panel>
      {q.isError ? <LoadError error={q.error} retry={() => q.refetch()} /> : null}
      <DataTable
        rows={rows}
        loading={q.isPending}
        pageSize={10}
        className="table--clickable"
        onRowClick={(e) => {
          const href = refHref(e.ref);
          if (href) go(href);
        }}
        empty={{
          title: "No history yet",
          text: "Consultations, prescriptions and results will build up here.",
        }}
        columns={[
          { key: "d", label: "Date", className: "nowrap", render: (e) => dateTime(e.at) },
          { key: "t", label: "Event", render: (e) => e.title },
          {
            key: "b",
            label: "By",
            className: "nowrap",
            render: (e) => e.by?.name ?? <span className="text-3">—</span>,
          },
        ]}
      />
    </Panel>
  );
}

function Bills({ id }: { id: string }) {
  const paging = usePaging(id);
  const q = usePatientBills(id, { page: paging.apiPage, size: paging.size }, true);
  return (
    <Panel>
      {q.isError ? <LoadError error={q.error} retry={() => q.refetch()} /> : null}
      <DataTable
        rows={q.data?.content ?? []}
        loading={q.isPending}
        server={paging.server(q.data?.totalElements ?? 0)}
        className="table--clickable"
        onRowClick={(b) => go(routes.bill(b.id))}
        empty={{ title: "No bills yet", text: "" }}
        columns={apiBillColumns(true)}
      />
    </Panel>
  );
}

function Activity({ id }: { id: string }) {
  const paging = usePaging(id, 15);
  const q = usePatientActivity(id, { page: paging.apiPage, size: paging.size }, true);
  return (
    <Panel>
      <h3 className="panel__title">Activity log</h3>
      <p className="text-2" style={{ fontSize: "var(--fs-sm)" }}>
        Every change to this patient’s records, with who made it.
      </p>
      {q.isError ? <LoadError error={q.error} retry={() => q.refetch()} /> : null}
      <div style={{ marginTop: 14 }}>
        <DataTable
          rows={q.data?.content ?? []}
          loading={q.isPending}
          server={paging.server(q.data?.totalElements ?? 0)}
          className="table--compact"
          columns={auditColumns<ApiAuditEntry>()}
        />
      </div>
    </Panel>
  );
}
