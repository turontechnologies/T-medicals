"use client";

/**
 * Consultation against the real API (contract §6): the queue, the consultation page,
 * and the consultation form. The form is the same one the demo uses (consultation.tsx);
 * only its data source differs (`apiSource` below).
 *
 * Notes:
 * - The form's drug list and lab test list load together when it opens (§7.9, §13.3)
 *   and are cached for a minute, so reopening it is instant.
 * - The server refuses an allergy clash outright, so the form blocks it instead of
 *   offering "Prescribe anyway".
 *
 * Author: Adedara Samuel
 */
import Link from "next/link";
import { useEffect, useState } from "react";

import { payBill } from "@/components/tm/api-payment";
import { type Column, DataTable, usePaging } from "@/components/tm/data-table";
import { Select } from "@/components/tm/fields";
import { Avatar, Badge, EmptyState, Icon, PatientCell } from "@/components/tm/icon";
import { PageSkeleton } from "@/components/tm/loading";
import { LoadError } from "@/components/tm/load-error";
import { toast } from "@/components/tm/overlay";
import { Screen } from "@/components/tm/screen";
import { routes } from "@/config/routes";
import {
  PICKER_DRUGS,
  PICKER_TESTS,
  useConsultation,
  useConsultationCounts,
  useConsultations,
} from "@/hooks/queries/use-clinical";
import { useDoctors, usePatientConsultations } from "@/hooks/queries/use-patients";
import { useDebounced } from "@/hooks/use-debounced";
import { ApiError } from "@/lib/api/api-error";
import { runApi } from "@/lib/api/run";
import { getQueryClient } from "@/lib/query/query-client";
import { queryKeys } from "@/lib/query/query-keys";
import * as C from "@/lib/tm/core";
import { ago, date, dateTime, money, plural, time } from "@/lib/tm/format";
import { go } from "@/lib/tm/go";
import { useSticky } from "@/lib/tm/use-sticky";
import { consultationsService } from "@/services/consultations.service";
import { labService } from "@/services/lab.service";
import { pharmacyService } from "@/services/pharmacy.service";
import type { ApiConsultation, ConsultationRow, ConsultationView } from "@/types/api-models";
import type { LabTestDef, Vitals } from "@/types/domain";

import { PageHeader, Panel, Tabs } from "./common";
import {
  F,
  fmtVal,
  LABELS,
  openConsultWizard,
  type StepKey,
  type WizardDrug,
  type WizardSource,
} from "./consultation";
import { bookDialog } from "./patient-dialogs";

/** Everything finishing or amending a consultation can change (contract §17). */
const CONSULT_KEYS = [
  queryKeys.consultations.all,
  queryKeys.pharmacyTasks.all,
  queryKeys.labTasks.all,
  queryKeys.patients.all,
  queryKeys.bills.all,
  queryKeys.dashboard.all,
];

/** True for callers the server shows every consultation to (§6, "Who sees what"). */
function seesAll() {
  const m = C.me();
  if (!m || m.kind !== "staff") return false;
  return m.role === "Global Admin" || C.level("consultation") < 3 || C.level("settings") >= 3;
}

const isMe = (id?: string | null) => !!id && id === C.me()?.id;

/* ------------------------------------------------------------------ */
/* The form's data source                                              */
/* ------------------------------------------------------------------ */

/** Set by "Start" in the queue, so the consultation page opens the form on arrival. */
const pending = { openFor: null as string | null };

const setDetail = (c: ApiConsultation) =>
  getQueryClient().setQueryData(queryKeys.consultations.detail(c.id), c);

function apiSource(c: ApiConsultation, drugs: WizardDrug[], tests: LabTestDef[]): WizardSource {
  return {
    patient: c.patient,
    drugs,
    drug: (id) => drugs.find((d) => d.id === id),
    labTests: tests,
    clashOverride: false, // §6.7: the server refuses a clash
    saveDraft: (notes, orders, quiet) => {
      void runApi(() => consultationsService.save(c.id, { ...notes, draft: orders }), {
        success: quiet ? false : "Draft saved.",
      }).then((r) => {
        if (r) setDetail(r);
        if (!quiet) getQueryClient().invalidateQueries({ queryKey: queryKeys.consultations.all });
      });
    },
    amend: async (notes) => {
      const out: { error?: string } = {};
      const r = await runApi(() => consultationsService.save(c.id, notes), {
        success: false,
        invalidate: CONSULT_KEYS,
        onFieldErrors: (f) => (out.error = Object.values(f)[0]),
        onError: (e) => (out.error = e.message),
      });
      return r ? null : (out.error ?? "The amendment wasn’t saved. Try again.");
    },
    complete: async (notes, prescription, tests) => {
      const { labNote, ...rest } = notes;
      const out: { fail?: { error: string; step?: StepKey } } = {};
      const r = await runApi(
        () => consultationsService.complete(c.id, { notes: rest, prescription, tests, labNote }),
        {
          success: false,
          invalidate: CONSULT_KEYS,
          onFieldErrors: (f) => {
            const k = Object.keys(f)[0];
            out.fail = {
              error: f[k],
              step: k.startsWith("prescription")
                ? "rx"
                : k.startsWith("tests")
                  ? "lab"
                  : k === "diagnosis"
                    ? "dx"
                    : undefined,
            };
          },
          onError: (e) =>
            (out.fail = {
              error: e.message,
              step: e.status === 409 && /allerg|clash/i.test(e.message) ? "rx" : undefined,
            }),
        },
      );
      return r
        ? { outcome: r.consultation.outcome ?? [] }
        : (out.fail ?? { error: "The consultation wasn’t completed. Try again." });
    },
  };
}

/** The drugs a doctor can pick, cached for a minute so reopening the form is instant. */
async function pickerDrugs(): Promise<WizardDrug[] | null> {
  try {
    const page = await getQueryClient().fetchQuery({
      queryKey: queryKeys.drugs.list(PICKER_DRUGS),
      queryFn: () => pharmacyService.drugs(PICKER_DRUGS),
      staleTime: 60_000,
    });
    return page.content
      .filter((d) => d.stockStatus !== "Expired")
      .map((d) => ({
        id: d.id,
        name: d.name,
        qty: d.qty,
        unit: d.unit,
        price: d.price,
        stock: d.stockStatus,
      }));
  } catch (e) {
    toast(ApiError.from(e).message, { tone: "danger" });
    return null;
  }
}

/** The lab tests a doctor can order (§13.3: active tests, `size=100`). */
async function pickerTests(): Promise<LabTestDef[] | null> {
  try {
    const page = await getQueryClient().fetchQuery({
      queryKey: queryKeys.settings.labTests(PICKER_TESTS),
      queryFn: () => labService.testCatalog(PICKER_TESTS),
      staleTime: 60_000,
    });
    return page.content.filter((x) => !x.archived);
  } catch (e) {
    toast(ApiError.from(e).message, { tone: "danger" });
    return null;
  }
}

/** Opens the consultation form (or the amendment form) for this consultation. */
async function openForm(c: ApiConsultation, amend = false) {
  // Both lists load at once, so a slow network pays one round trip, not two.
  const [drugs, tests] = amend ? [[], []] : await Promise.all([pickerDrugs(), pickerTests()]);
  if (!drugs || !tests) return;
  await openConsultWizard(c, apiSource(c, drugs, tests), amend);
}

/* ------------------------------------------------------------------ */
/* Queue                                                               */
/* ------------------------------------------------------------------ */

type QTab = "queue" | "unpaid" | "done";
const VIEW: Record<QTab, ConsultationView> = {
  queue: "queue",
  unpaid: "awaiting-payment",
  done: "completed-today",
};

export function ApiConsultationQueueScreen() {
  return (
    <Screen title="Consultation" perm={["consultation", 1]}>
      <Queue />
    </Screen>
  );
}

function Queue() {
  const all = seesAll();
  const doc = C.level("consultation") >= 3;
  const [tab, setTab] = useSticky<QTab>("consult.tab", "queue");
  const [docF, setDocF] = useSticky("consult.doc", "");
  const [q, setQ] = useState("");
  const search = useDebounced(q.trim());
  const doctorId = all && docF ? docF : undefined;
  const paging = usePaging(`${tab}|${doctorId}|${search}`);
  const list = useConsultations({
    view: VIEW[tab],
    doctorId,
    q: search || undefined,
    page: paging.apiPage,
    size: paging.size,
  });
  const counts = useConsultationCounts(doctorId).data;
  const doctors = useDoctors(all).data ?? [];
  const [starting, setStarting] = useState("");
  const rows = list.data?.content ?? [];
  const ready = counts?.resultsReady ?? [];

  async function start(id: string) {
    setStarting(id);
    const r = await runApi(() => consultationsService.start(id), {
      success: false,
      invalidate: [queryKeys.consultations.all],
    });
    setStarting("");
    if (!r) return;
    setDetail(r);
    pending.openFor = id;
    go(routes.consult(id));
  }

  const label = (t: string, n?: number) => (n == null ? t : `${t} (${n})`);
  const columns: Column<ConsultationRow>[] = [
    {
      key: "n",
      label: "#",
      className: "nowrap",
      width: "44px",
      render: (c) => (
        <span className="text-3">{(paging.page - 1) * paging.size + rows.indexOf(c) + 1}</span>
      ),
    },
    {
      key: "p",
      label: "Patient",
      render: (c) => (
        <>
          <PatientCell person={c.patient} sub={`${c.patient.sex}, ${c.patient.age}`} />
          {c.patient.allergies?.length ? (
            <span className="tag tag--danger tag--sm">
              <Icon name="alert-triangle" className="icon--sm" />
              Allergies
            </span>
          ) : null}
        </>
      ),
    },
    { key: "t", label: "Type", className: "nowrap", render: (c) => c.type.name },
    {
      key: "d",
      label: "Doctor",
      className: "nowrap",
      render: (c) =>
        isMe(c.doctor?.id) ? (
          <b>You</b>
        ) : (
          (c.doctor?.name ?? <span className="text-3">Any doctor</span>)
        ),
    },
    {
      key: "w",
      label: tab === "done" ? "Finished" : tab === "unpaid" ? "Booked" : "Waiting since",
      className: "nowrap",
      render: (c) =>
        tab === "done" && c.completedAt
          ? time(c.completedAt)
          : ago((tab === "unpaid" ? c.bookedAt : c.queuedAt) || c.bookedAt),
    },
    {
      key: "s",
      label: "Status",
      className: "nowrap",
      render: (c) => (
        <>
          <Badge status={c.status} />
          {c.outcome?.length ? (
            <div className="text-3" style={{ fontSize: "var(--fs-xs)" }}>
              → {c.outcome.join(" + ")}
            </div>
          ) : null}
        </>
      ),
    },
    {
      key: "x",
      label: "",
      className: "nowrap num",
      render: (c) =>
        c.can.pay && c.billId ? (
          <button
            className="btn btn--soft btn--sm"
            type="button"
            onClick={(e) => {
              e.stopPropagation();
              void payBill(c.billId!);
            }}
          >
            Take {money(c.balance)}
          </button>
        ) : c.can.start ? (
          <button
            className="btn btn--primary btn--sm"
            type="button"
            disabled={!!starting}
            onClick={(e) => {
              e.stopPropagation();
              void start(c.id);
            }}
          >
            {starting === c.id ? "Starting…" : "Start"}
          </button>
        ) : c.can.continue ? (
          <Link
            className="btn btn--secondary btn--sm"
            href={routes.consult(c.id)}
            onClick={() => (pending.openFor = c.id)}
          >
            Continue
          </Link>
        ) : null,
    },
  ];

  return (
    <>
      <PageHeader
        title="Consultation"
        lede={
          all
            ? "Every consultation in the hospital. Only paid consultations enter the queue."
            : "Patients booked with you, and anyone booked with “any doctor”."
        }
      >
        {C.can("consultation", 2) || C.can("patients", 2) ? (
          <button className="btn btn--primary" type="button" onClick={() => bookDialog()}>
            <Icon name="plus" className="icon--sm" />
            Book consultation
          </button>
        ) : null}
      </PageHeader>
      {doc && ready.length ? (
        <div className="callout">
          <Icon name="flask" className="icon--sm" />{" "}
          <span>
            <b>Results ready:</b>{" "}
            {ready.slice(0, 4).map((t, i) => (
              <span key={t.labTaskId}>
                {i ? ", " : ""}
                <Link href={routes.labTask(t.labTaskId)}>{t.patient.name}</Link>
              </span>
            ))}
            {ready.length > 4 ? ` and ${ready.length - 4} more` : ""}
          </span>
        </div>
      ) : null}
      <section className="panel">
        <div className="panel__title-row">
          <Tabs
            tabs={[
              ["queue", label("Queue", counts?.queue)],
              ["unpaid", label("Awaiting payment", counts?.awaitingPayment)],
              ["done", label("Completed today", counts?.completedToday)],
            ]}
            value={tab}
            onChange={setTab}
          />
          <div className="row" style={{ "--gap": "10px" } as React.CSSProperties}>
            <div className="input-icon" style={{ width: 240 }}>
              <Icon name="search" className="icon--sm" />
              <input
                className="input"
                placeholder="Search patient name or ID"
                aria-label="Search consultations"
                value={q}
                onChange={(e) => setQ(e.target.value)}
              />
            </div>
            {all ? (
              <Select
                aria-label="Doctor"
                style={{ width: "auto" }}
                value={docF}
                onChange={setDocF}
                options={[
                  { value: "", label: "All doctors" },
                  { value: "none", label: "Any doctor (unassigned)" },
                  ...doctors.map((s) => ({ value: s.id, label: s.name })),
                ]}
              />
            ) : null}
          </div>
        </div>
        {list.isError ? (
          <div style={{ marginTop: 16 }}>
            <LoadError error={list.error} retry={() => list.refetch()} />
          </div>
        ) : null}
        <div style={{ marginTop: 16 }}>
          <DataTable
            rows={rows}
            loading={list.isPending}
            server={paging.server(list.data?.totalElements ?? 0)}
            className="table--clickable"
            empty={
              search
                ? { title: "No match", text: `No consultation matches “${search}”.` }
                : tab === "queue"
                  ? {
                      title: "No one is waiting",
                      text: "Patients appear here once their consultation is paid.",
                    }
                  : { title: "Nothing here", text: "" }
            }
            onRowClick={(c) => go(routes.consult(c.id))}
            columns={columns}
          />
        </div>
      </section>
    </>
  );
}

/* ------------------------------------------------------------------ */
/* Consultation page                                                   */
/* ------------------------------------------------------------------ */

export function ApiConsultScreen({ id }: { id: string }) {
  const name = useConsultation(id).data?.patient.name;
  return (
    <Screen title={name ? `Consultation · ${name}` : "Consultation"} perm={["consultation", 1]}>
      <ConsultPage id={id} />
    </Screen>
  );
}

function ConsultPage({ id }: { id: string }) {
  const q = useConsultation(id);
  const c = q.data;
  const [busy, setBusy] = useState(false);

  // Arriving from "Start" or "Continue" in the queue opens the form straight away.
  useEffect(() => {
    if (!c || pending.openFor !== id) return;
    pending.openFor = null;
    if (c.can.continue) void openForm(c);
  }, [c, id]);

  if (q.isPending) return <PageSkeleton tiles={0} />;
  if (q.error instanceof ApiError && q.error.isNotFound)
    return (
      <div className="card">
        <EmptyState
          icon="stethoscope"
          title="Consultation not found"
          action={
            <Link className="btn btn--primary" href={routes.consultation}>
              Back to queue
            </Link>
          }
        >
          It may belong to another doctor, or the link is wrong.
        </EmptyState>
      </div>
    );
  if (q.isError || !c) return <LoadError error={q.error} retry={() => q.refetch()} />;

  const p = c.patient;
  const doc = C.level("consultation") >= 3;

  async function begin(form: () => Promise<void>) {
    setBusy(true);
    await form();
    setBusy(false);
  }
  async function start() {
    const r = await runApi(() => consultationsService.start(c!.id), {
      success: false,
      invalidate: [queryKeys.consultations.all],
    });
    if (!r) return;
    setDetail(r);
    await openForm(r);
  }

  const action = c.can.start ? (
    <button className="btn btn--primary" type="button" disabled={busy} onClick={() => begin(start)}>
      <Icon name="stethoscope" className="icon--sm" />
      {busy ? "Starting…" : "Start consultation"}
    </button>
  ) : c.can.amend ? (
    <button className="btn btn--secondary" type="button" onClick={() => openForm(c, true)}>
      <Icon name="edit" className="icon--sm" />
      Amend notes
    </button>
  ) : null;

  const head = (
    <>
      <Link className="back-link" href={routes.consultation}>
        <Icon name="arrow-left" className="icon--sm" />
        Back to queue
      </Link>
      <section className="panel profile-head profile-head--compact">
        <Avatar person={p} />
        <div className="profile-head__main">
          <div className="row" style={{ "--gap": "10px" } as React.CSSProperties}>
            <h2 className="profile-head__name">
              <Link href={routes.patient(p.id)}>{p.name}</Link>
            </h2>
            <Badge status={c.status} />
            {c.status === "In progress" && c.draft ? (
              <span className="badge">Draft saved {ago(c.draft.savedAt)}</span>
            ) : null}
          </div>
          <div className="profile-head__meta">
            {p.id} · {p.sex}, {p.age} · {c.type.name} consultation ·{" "}
            {c.doctor?.name ?? "Any doctor"} · {c.id}
          </div>
          <div className="tags">
            {p.allergies?.length ? (
              <span className="tag tag--danger">
                <Icon name="alert-triangle" className="icon--sm" />
                Allergic to {p.allergies.join(", ")}
              </span>
            ) : (
              <span className="tag">No known allergies</span>
            )}
          </div>
        </div>
        {action ? <div className="profile-head__actions">{action}</div> : null}
      </section>
    </>
  );

  const payment =
    c.billId && c.bill && c.bill.balance > 0 ? (
      <Panel>
        <div className="panel__title-row">
          <div>
            <h3 className="panel__title">Consultation fee</h3>
            <p className="text-2" style={{ fontSize: "var(--fs-sm)", marginTop: 2 }}>
              {c.type.name} consultation · {money(c.bill.total)} · Balance{" "}
              <b className="text-danger">{money(c.bill.balance)}</b>
            </p>
          </div>
          {c.can.pay ? (
            <button className="btn btn--primary" type="button" onClick={() => payBill(c.billId!)}>
              Take {money(c.bill.balance)}
            </button>
          ) : null}
        </div>
      </Panel>
    ) : null;

  if (c.status === "Awaiting payment")
    return (
      <>
        {head}
        <div className="callout callout--warning">
          <Icon name="lock" className="icon--sm" />{" "}
          <span>This consultation isn’t paid yet. The patient joins the queue once it is.</span>
        </div>
        {payment}
      </>
    );
  if (c.status === "Cancelled")
    return (
      <>
        {head}
        <div className="callout">
          <Icon name="x-circle" className="icon--sm" />{" "}
          <span>
            This consultation was cancelled{c.cancelledAt ? ` on ${dateTime(c.cancelledAt)}` : ""}.
          </span>
        </div>
      </>
    );
  if (!doc)
    // Front desk and others: logistics only, no clinical notes.
    return (
      <>
        {head}
        <div className="callout">
          <Icon name="lock" className="icon--sm" />{" "}
          <span>
            Clinical notes are only visible to doctors. Status: <b>{c.status}</b>
            {c.queuedAt ? ` · in queue since ${time(c.queuedAt)}` : ""}.
          </span>
        </div>
        {payment}
      </>
    );

  let body: React.ReactNode = null;
  if (c.status === "Waiting")
    body = (
      <div className="callout">
        <Icon name="clock" className="icon--sm" />{" "}
        <span>
          Paid and waiting{c.queuedAt ? ` since ${time(c.queuedAt)}` : ""}. Starting assigns the
          consultation to you and opens the consultation form.
        </span>
      </div>
    );
  else if (c.status === "In progress" && c.can.continue) {
    const dr = c.draft;
    const rxN = dr?.rx?.length || 0;
    const tN = dr?.tests?.length || 0;
    const sec: [string, unknown, string?][] = [
      ["Vital signs", c.vitals && Object.values(c.vitals).some(Boolean)],
      ["Clinical notes", c.complaint || c.history || c.exam],
      ["Diagnosis and plan", c.diagnosis],
      ["Prescription", rxN, rxN ? plural(rxN, "drug") : "None yet"],
      ["Investigations", tN, tN ? plural(tN, "test") : "None yet"],
    ];
    body = (
      <Panel>
        <div className="panel__title-row">
          <div>
            <h3 className="panel__title">Consultation in progress</h3>
            <p className="text-2" style={{ fontSize: "var(--fs-sm)", marginTop: 2 }}>
              {dr
                ? `Draft saved ${ago(dr.savedAt)}. Pick up where you left off.`
                : `Started ${c.startedAt ? ago(c.startedAt) : "just now"}. Nothing saved yet.`}
            </p>
          </div>
          <button
            className="btn btn--primary"
            type="button"
            disabled={busy}
            onClick={() => begin(() => openForm(c))}
          >
            {busy ? "Opening…" : "Continue consultation"}
          </button>
        </div>
        <ul className="progress-list">
          {sec.map(([l, done, note]) => (
            <li key={l} className={done ? "is-done" : undefined}>
              <span className="progress-list__dot">
                {done ? <Icon name="check" className="icon--sm" /> : null}
              </span>
              <b>{l}</b>
              {note ? <span className="text-3">{note}</span> : null}
            </li>
          ))}
        </ul>
      </Panel>
    );
  } else if (c.status === "In progress")
    body = (
      <>
        <div className="callout callout--warning">
          <Icon name="lock" className="icon--sm" />{" "}
          <span>
            {c.doctor?.name ?? "Another doctor"} is seeing this patient. You can read what’s been
            saved so far.
          </span>
        </div>
        <Details c={c} />
      </>
    );
  else if (c.status === "Completed")
    body = (
      <>
        <Details c={c} />
        {c.pharmacyTaskId || c.labTaskId ? (
          <Panel>
            <h3 className="panel__title">Referrals</h3>
            <div className="ref-list">
              {c.pharmacyTaskId ? (
                <Link className="ref" href={routes.pharmacyTask(c.pharmacyTaskId)}>
                  <Icon name="pill" />
                  <span>
                    <b>Pharmacy · {c.pharmacyTaskId}</b>
                    <small>Open the prescription to see what was dispensed.</small>
                  </span>
                  <Icon name="arrow-right" className="icon--sm" />
                </Link>
              ) : null}
              {c.labTaskId ? (
                <Link className="ref" href={routes.labTask(c.labTaskId)}>
                  <Icon name="flask" />
                  <span>
                    <b>Laboratory · {c.labTaskId}</b>
                    <small>Open the request to see the results.</small>
                  </span>
                  <Icon name="arrow-right" className="icon--sm" />
                </Link>
              ) : null}
            </div>
          </Panel>
        ) : null}
        {c.amendments?.length ? (
          <Panel>
            <h3 className="panel__title">Amendments</h3>
            <ul className="amend-list">
              {c.amendments.map((a, i) => (
                <li key={i}>
                  <b>{a.by.name}</b> · {dateTime(a.at)}
                  {a.changes.map((ch, j) => (
                    <div key={j}>
                      <span className="text-3">{LABELS[ch.field] || ch.field}:</span>{" "}
                      <s className="text-3">{fmtVal(ch.from)}</s> → {fmtVal(ch.to)}
                    </div>
                  ))}
                </li>
              ))}
            </ul>
          </Panel>
        ) : null}
      </>
    );

  return (
    <>
      {head}
      {body}
      <Panel>
        <div className="panel__title-row">
          <h3 className="panel__title">Recent history</h3>
          <Link
            className="link-cta"
            href={routes.patient(p.id)}
            style={{ fontSize: "var(--fs-sm)" }}
          >
            Full record <Icon name="arrow-right" className="icon--sm" />
          </Link>
        </div>
        <div style={{ marginTop: 14 }}>
          <History patientId={p.id} currentId={c.id} />
        </div>
      </Panel>
    </>
  );
}

/** Everything recorded at the consultation, in one card. */
function Details({ c }: { c: ApiConsultation }) {
  const V: Vitals = c.vitals || {};
  const unit = (v: unknown, u: string) =>
    v ? (
      <>
        {String(v)} <span className="text-3">{u}</span>
      </>
    ) : null;
  return (
    <section className="detail-card">
      <div className="detail-card__head">
        <h3 className="detail-card__title">Consultation Details</h3>
        {c.amendments?.length ? (
          <span className="text-2" style={{ fontSize: "var(--fs-sm)" }}>
            Amended {plural(c.amendments.length, "time")}
          </span>
        ) : null}
      </div>
      <div className="detail-card__body">
        <dl className="dgrid">
          <F k="Patient">{c.patient.name}</F>
          <F k="Doctor">{c.doctor?.name}</F>
          <F k="Consultation type">{c.type.name}</F>
          <F k="Started">{c.startedAt ? dateTime(c.startedAt) : null}</F>
          <F k="Completed">{c.completedAt ? dateTime(c.completedAt) : null}</F>
          <F k="Follow-up date">{c.followUp ? date(c.followUp) : null}</F>
        </dl>
        <div className="dsection-label">Vital signs</div>
        <dl className="dgrid dgrid--4">
          <F k="Blood pressure">{unit(V.bp, "mmHg")}</F>
          <F k="Temperature">{unit(V.temp, "°C")}</F>
          <F k="Pulse">{unit(V.pulse, "bpm")}</F>
          <F k="Weight">{unit(V.weight, "kg")}</F>
        </dl>
        <div className="dsection-label">Notes</div>
        <dl className="dgrid">
          <F k="Presenting complaint">{c.complaint}</F>
          <F k="History">{c.history}</F>
          <F k="Examination">{c.exam}</F>
          <F k="Diagnosis">{c.diagnosis ? <span className="dx">{c.diagnosis}</span> : null}</F>
          <F k="Notes and advice" cls="dgrid__span2">
            {c.notes}
          </F>
        </dl>
      </div>
    </section>
  );
}

/** The patient's other consultations, newest first; a row opens it. */
function History({ patientId, currentId }: { patientId: string; currentId: string }) {
  const paging = usePaging(patientId, 5);
  const q = usePatientConsultations(patientId, { page: paging.apiPage, size: paging.size }, true);
  const rows = (q.data?.content ?? []).filter((r) => r.id !== currentId);
  return (
    <DataTable
      rows={rows}
      loading={q.isPending}
      server={paging.server(q.data?.totalElements ?? 0)}
      className="table--clickable table--compact"
      onRowClick={(r) => go(routes.consult(r.id))}
      empty={{ title: "First visit", text: "Past consultations for this patient will show here." }}
      columns={[
        {
          key: "d",
          label: "Date",
          className: "nowrap",
          render: (r) => date(r.completedAt || r.bookedAt),
        },
        {
          key: "dx",
          label: "Diagnosis",
          render: (r) => (
            <b style={{ color: "var(--text)", fontWeight: 600 }}>{r.diagnosis || "—"}</b>
          ),
        },
        {
          key: "doc",
          label: "Doctor",
          className: "nowrap",
          render: (r) => r.doctor?.name ?? <span className="text-3">Any doctor</span>,
        },
        {
          key: "s",
          label: "Status",
          className: "nowrap",
          render: (r) => <Badge status={r.status} />,
        },
      ]}
    />
  );
}
