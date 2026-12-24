"use client";

/**
 * Consultation: the queue, the consultation page, and the consultation form
 * (a step-by-step wizard in a modal that saves a draft at every step).
 *
 * Rules the backend must keep (docs/business-rules.md):
 * - Only paid consultations enter the queue (status Waiting).
 * - Doctors see their own and unassigned consultations; admins/front desk see all.
 * - Completed notes are never overwritten: changes become signed amendments.
 * - Completing creates Pharmacy and/or Laboratory tasks, each with its own bill.
 *
 * Author: Adedara Samuel
 */
import Link from "next/link";
import { type ReactNode, useEffect, useState } from "react";

import { DataTable } from "@/components/tm/data-table";
import { Avatar, Badge, Icon, PatientCell } from "@/components/tm/icon";
import { confirm, Modal, openDialog, toast } from "@/components/tm/overlay";
import { openPay, PayBox } from "@/components/tm/payment";
import { Screen } from "@/components/tm/screen";
import { isApiMode } from "@/config/data-source";
import { routes } from "@/config/routes";
import { DatePicker, Select } from "@/components/tm/fields";
import * as C from "@/lib/tm/core";
import { cx } from "@/lib/tm/cx";
import { ago, date, dateTime, isToday, money, plural, time } from "@/lib/tm/format";
import { go } from "@/lib/tm/go";
import { useSticky } from "@/lib/tm/use-sticky";
import { act, useTM } from "@/lib/tm/use-tm";
import type {
  Consultation,
  LabTask,
  Patient,
  PrescriptionInput,
  StockStatus,
  Vitals,
} from "@/types/domain";

import { BackLink, PageHeader, Panel, staffName, Tabs, visibility, visitModal } from "./common";
import { ApiConsultationQueueScreen, ApiConsultScreen } from "./consultation-api";
import { bookDialog } from "./patient-dialogs";

/* ------------------------------------------------------------------ */
/* Queue                                                               */
/* ------------------------------------------------------------------ */

type QTab = "queue" | "unpaid" | "done";

/** Set by "Start" in the queue so the consultation page opens the form on arrival. */
let openWizardFor: string | null = null;

export function ConsultationQueueScreen() {
  useTM();
  if (isApiMode) return <ApiConsultationQueueScreen />;
  return (
    <Screen title="Consultation" perm={["consultation", 1]}>
      <Queue />
    </Screen>
  );
}

function Queue() {
  const S = C.getState();
  const m = C.me()!;
  const doc = C.level("consultation") >= 3;
  const all = C.byHosp(S.consultations);
  const seesAll = C.seesAllConsults();
  const [tab, setTab] = useSticky<QTab>("consult.tab", "queue");
  const [docF, setDocF] = useSticky("consult.doc", "");
  const filt = (c: Consultation) =>
    C.consultVisible(c) &&
    (!seesAll || !docF || (docF === "none" ? !c.doctorId : c.doctorId === docF));
  const queue = all
    .filter((c) => ["Waiting", "In progress"].includes(c.status) && filt(c))
    .sort((a, b) =>
      a.status === "In progress"
        ? -1
        : b.status === "In progress"
          ? 1
          : (a.queuedAt || "").localeCompare(b.queuedAt || ""),
    );
  const unpaid = all.filter((c) => c.status === "Awaiting payment" && filt(c));
  const doneToday = all.filter(
    (c) => c.status === "Completed" && isToday(c.completedAt) && filt(c),
  );
  const doctors = C.byHosp(S.staff).filter(
    (s) =>
      s.status === "Active" &&
      (C.roleOf(s).perms.consultation || 0) >= 3 &&
      s.departments.includes("Consultation"),
  );
  const ready = doc
    ? C.byHosp(S.labTasks).filter(
        (t) =>
          t.doctorId === m.id &&
          t.completedAt &&
          C.now().getTime() - new Date(t.completedAt).getTime() < 3 * 86400000,
      )
    : [];
  const rows = tab === "queue" ? queue : tab === "unpaid" ? unpaid : doneToday;

  function start(id: string) {
    if (act(() => C.startConsultation(id)) !== null) {
      openWizardFor = id;
      go(routes.consult(id));
    }
  }

  return (
    <>
      <PageHeader
        title="Consultation"
        lede={
          seesAll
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
      {ready.length ? (
        <div className="callout">
          <Icon name="flask" className="icon--sm" />{" "}
          <span>
            <b>Results ready:</b>{" "}
            {ready.slice(0, 4).map((t, i) => (
              <span key={t.id}>
                {i ? ", " : ""}
                <Link href={routes.labTask(t.id)}>{C.patient(t.patientId).name}</Link>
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
              ["queue", `Queue (${queue.length})`],
              ["unpaid", `Awaiting payment (${unpaid.length})`],
              ["done", `Completed today (${doneToday.length})`],
            ]}
            value={tab}
            onChange={setTab}
          />
          {seesAll ? (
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
        <div style={{ marginTop: 16 }}>
          <DataTable
            rows={rows}
            resetKey={tab + docF}
            pageSize={10}
            className="table--clickable"
            empty={
              tab === "queue"
                ? {
                    title: "No one is waiting",
                    text: "Patients appear here once their consultation is paid.",
                  }
                : { title: "Nothing here", text: "" }
            }
            onRowClick={(c) => go(routes.consult(c.id))}
            columns={[
              {
                key: "n",
                label: "#",
                className: "nowrap",
                width: "44px",
                render: (c) => <span className="text-3">{rows.indexOf(c) + 1}</span>,
              },
              {
                key: "p",
                label: "Patient",
                render: (c) => {
                  const p = C.patient(c.patientId);
                  return (
                    <>
                      <PatientCell person={p} sub={`${p.sex}, ${C.age(p.dob)}`} />
                      {(p.allergies || []).length ? (
                        <span className="tag tag--danger tag--sm">
                          <Icon name="alert-triangle" className="icon--sm" />
                          Allergies
                        </span>
                      ) : null}
                    </>
                  );
                },
              },
              {
                key: "t",
                label: "Type",
                className: "nowrap",
                render: (c) => C.consultType(c.typeId).name,
              },
              {
                key: "d",
                label: "Doctor",
                className: "nowrap",
                render: (c) => (c.doctorId === m.id ? <b>You</b> : staffName(c.doctorId)),
              },
              {
                key: "w",
                label: tab === "done" ? "Finished" : tab === "unpaid" ? "Booked" : "Waiting since",
                className: "nowrap",
                render: (c) =>
                  tab === "done"
                    ? time(c.completedAt!)
                    : ago((tab === "unpaid" ? c.bookedAt : c.queuedAt) || c.bookedAt),
              },
              {
                key: "s",
                label: "Status",
                className: "nowrap",
                render: (c) => (
                  <>
                    <Badge status={c.status} />
                    {c.outcome && c.outcome.length ? (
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
                  c.status === "Awaiting payment" ? (
                    C.can("finance", 2) && c.billId ? (
                      <button
                        className="btn btn--soft btn--sm"
                        type="button"
                        onClick={() => openPay(c.billId!)}
                      >
                        Take {money(C.totals(C.bill(c.billId)).balance)}
                      </button>
                    ) : null
                  ) : doc && c.status === "Waiting" ? (
                    <button
                      className="btn btn--primary btn--sm"
                      type="button"
                      onClick={() => start(c.id)}
                    >
                      Start
                    </button>
                  ) : doc && c.status === "In progress" && c.doctorId === m.id ? (
                    <Link className="btn btn--secondary btn--sm" href={routes.consult(c.id)}>
                      Continue
                    </Link>
                  ) : null,
              },
            ]}
          />
        </div>
      </section>
    </>
  );
}

/* ------------------------------------------------------------------ */
/* Consultation page                                                   */
/* ------------------------------------------------------------------ */

export const DX = [
  "Uncomplicated malaria",
  "Severe malaria",
  "Upper respiratory tract infection",
  "Lower respiratory tract infection",
  "Essential hypertension",
  "Type 2 diabetes mellitus",
  "Lower urinary tract infection",
  "Gastritis",
  "Gastroenteritis",
  "Enteric fever",
  "Iron deficiency anaemia",
  "Asthma",
  "Peptic ulcer disease",
  "Allergic rhinitis",
  "Healthy adult",
];
const FREQ = [
  "Once daily",
  "Twice daily",
  "Three times daily",
  "Four times daily",
  "At night",
  "When needed",
];
const ALLERGY_MAP: Record<string, string[]> = {
  penicillin: ["amoxicillin"],
  aspirin: ["aspirin"],
  codeine: ["codeine"],
  sulfa: ["sulfa", "co-trimoxazole"],
};
/** The allergy that a drug may trigger for this patient, if any. */
export const clash = (p: { allergies?: string[] | null }, drugName: string) =>
  (p.allergies || []).find((a) => {
    const k = a.toLowerCase();
    const n = drugName.toLowerCase();
    return (
      n.includes(k) ||
      Object.entries(ALLERGY_MAP).some(
        ([key, names]) => k.includes(key) && names.some((x) => n.includes(x)),
      )
    );
  });

export const LABELS: Record<string, string> = {
  vitals: "Vital signs",
  complaint: "Presenting complaint",
  history: "History",
  exam: "Examination",
  diagnosis: "Diagnosis",
  notes: "Notes and advice",
  followUp: "Follow-up",
};
export const fmtVal = (v: unknown) =>
  v == null || v === ""
    ? "—"
    : typeof v === "object"
      ? Object.entries(v as Record<string, unknown>)
          .filter(([, x]) => x)
          .map(([k, x]) => `${k} ${x}`)
          .join(", ") || "—"
      : String(v);

export function ConsultScreen({ id }: { id: string }) {
  useTM();
  if (isApiMode) return <ApiConsultScreen id={id} />;
  const c = C.consultation(id);
  return (
    <Screen
      title={c ? `Consultation · ${C.patient(c.patientId).name}` : "Consultation"}
      perm={["consultation", 1]}
    >
      <ConsultPage id={id} />
    </Screen>
  );
}

function ConsultPage({ id }: { id: string }) {
  const c = C.consultation(id);
  const m = C.me()!;
  const own = !!c && c.doctorId === m.id;

  // Arriving from "Start" in the queue opens the form straight away.
  useEffect(() => {
    if (openWizardFor !== id) return;
    openWizardFor = null;
    const cur = C.consultation(id);
    if (cur && cur.status === "In progress" && cur.doctorId === C.me()?.id)
      setTimeout(() => consultWizard(cur), 30);
  }, [id]);

  if (!c || c.hospitalId !== C.hospitalId())
    return (
      <div className="card">
        <div className="empty-state">
          <h2>Consultation not found</h2>
          <Link className="btn btn--primary" href={routes.consultation}>
            Back to queue
          </Link>
        </div>
      </div>
    );

  const p = C.patient(c.patientId);
  const doc = C.level("consultation") >= 3;
  const type = C.consultType(c.typeId);
  const canAmend = c.status === "Completed" && (own || C.seesAllConsults()) && doc;
  const action = !doc ? null : c.status === "Waiting" ? (
    <button
      className="btn btn--primary"
      type="button"
      onClick={() => {
        if (act(() => C.startConsultation(c.id)) !== null) consultWizard(C.consultation(c.id));
      }}
    >
      <Icon name="stethoscope" className="icon--sm" />
      Start consultation
    </button>
  ) : canAmend ? (
    <button className="btn btn--secondary" type="button" onClick={() => consultWizard(c, true)}>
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
            {p.id} · {p.sex}, {C.age(p.dob)} · {type.name} consultation · {staffName(c.doctorId)} ·{" "}
            {c.id}
          </div>
          <div className="tags">
            {(p.allergies || []).length ? (
              <span className="tag tag--danger">
                <Icon name="alert-triangle" className="icon--sm" />
                Allergic to {p.allergies!.join(", ")}
              </span>
            ) : (
              <span className="tag">No known allergies</span>
            )}
            {(p.conditions || []).map((x) => (
              <span key={x} className="tag">
                {x}
              </span>
            ))}
            {p.blood ? <span className="tag">{p.blood}</span> : null}
            {p.genotype ? <span className="tag">{p.genotype}</span> : null}
            {p.hmo ? <span className="tag">{p.hmo.provider}</span> : null}
          </div>
        </div>
        {action ? <div className="profile-head__actions">{action}</div> : null}
      </section>
    </>
  );

  if (c.status === "Awaiting payment")
    return (
      <>
        {head}
        <div className="callout callout--warning">
          <Icon name="lock" className="icon--sm" />{" "}
          <span>This consultation isn’t paid yet. The patient joins the queue once it is.</span>
        </div>
        {c.billId ? <PayBox billId={c.billId} /> : null}
      </>
    );
  if (!doc)
    // reception and others: logistics only, no clinical notes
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
        {c.billId ? <PayBox billId={c.billId} /> : null}
      </>
    );

  const rxTask = c.pharmacyTaskId ? C.pharmTask(c.pharmacyTaskId) : null;
  const labT = c.labTaskId ? C.labTask(c.labTaskId) : null;
  let body: ReactNode = null;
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
  if (c.status === "In progress" && own) {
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
          <button className="btn btn--primary" type="button" onClick={() => consultWizard(c)}>
            Continue consultation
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
  }
  if (c.status === "In progress" && !own)
    body = (
      <>
        <div className="callout callout--warning">
          <Icon name="lock" className="icon--sm" />{" "}
          <span>
            {staffName(c.doctorId)} is seeing this patient. You can read what’s been saved so far.
          </span>
        </div>
        <DetailsCard c={c} />
      </>
    );
  if (c.status === "Completed")
    body = (
      <>
        <DetailsCard c={c} />
        {rxTask || labT ? (
          <Panel>
            <h3 className="panel__title">Referrals</h3>
            <div className="ref-list">
              {rxTask ? (
                <Link className="ref" href={routes.pharmacyTask(rxTask.id)}>
                  <Icon name="pill" />
                  <span>
                    <b>Pharmacy · {rxTask.id}</b>
                    <small>{rxTask.items.map((i) => `${i.name} ×${i.qty}`).join(", ")}</small>
                  </span>
                  <Badge status={C.pharmStatus(rxTask)} />
                </Link>
              ) : null}
              {labT ? (
                <Link className="ref" href={routes.labTask(labT.id)}>
                  <Icon name="flask" />
                  <span>
                    <b>Laboratory · {labT.id}</b>
                    <small>{labT.tests.map((x) => x.name).join(", ")}</small>
                  </span>
                  <Badge status={C.labStatus(labT)} />
                </Link>
              ) : null}
            </div>
            {labT && labT.completedAt ? (
              <div style={{ marginTop: 14 }}>
                <ResultsTable t={labT} />
              </div>
            ) : null}
          </Panel>
        ) : null}
        {c.amendments.length ? (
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
          <HistoryTable p={p} current={c} />
        </div>
      </Panel>
    </>
  );
}

/** A <dt>/<dd> pair with a placeholder when empty. */
export function F({
  k,
  cls,
  empty = "N/A",
  children,
}: {
  k: string;
  cls?: string;
  empty?: string;
  children?: ReactNode;
}) {
  return (
    <div className={cls}>
      <dt>{k}</dt>
      <dd>{children || <span className="text-3">{empty}</span>}</dd>
    </div>
  );
}

/** Everything recorded at the consultation, in one card. */
function DetailsCard({ c }: { c: Consultation }) {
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
        {c.amendments.length ? (
          <span className="text-2" style={{ fontSize: "var(--fs-sm)" }}>
            Amended {plural(c.amendments.length, "time")}
          </span>
        ) : null}
      </div>
      <div className="detail-card__body">
        <dl className="dgrid">
          <F k="Patient">{C.patient(c.patientId).name}</F>
          <F k="Doctor">{staffName(c.doctorId)}</F>
          <F k="Consultation type">{C.consultType(c.typeId).name}</F>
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

/** Past visits for this patient; a row opens the visit. */
function HistoryTable({ p, current }: { p: Patient; current: Consultation }) {
  const rows = C.getState()
    .consultations.filter(
      (c) => c.patientId === p.id && c.status === "Completed" && c.id !== current.id,
    )
    .sort((a, b) => (b.completedAt || "").localeCompare(a.completedAt || ""));
  return (
    <DataTable
      rows={rows}
      pageSize={5}
      className="table--clickable table--compact"
      onRowClick={(c) => visitModal(c, visibility(false), false)}
      empty={{ title: "First visit", text: "Past consultations for this patient will show here." }}
      columns={[
        { key: "d", label: "Date", className: "nowrap", render: (c) => date(c.completedAt) },
        {
          key: "dx",
          label: "Diagnosis",
          render: (c) => (
            <b style={{ color: "var(--text)", fontWeight: 600 }}>{c.diagnosis || "—"}</b>
          ),
        },
        { key: "doc", label: "Doctor", className: "nowrap", render: (c) => staffName(c.doctorId) },
        {
          key: "rx",
          label: "Prescription",
          render: (c) =>
            c.pharmacyTaskId ? (
              C.pharmTask(c.pharmacyTaskId)
                .items.map((i) => i.name)
                .join(", ")
            ) : (
              <span className="text-3">None</span>
            ),
        },
        {
          key: "lab",
          label: "Results",
          render: (c) => {
            const t = c.labTaskId ? C.labTask(c.labTaskId) : null;
            if (!t) return <span className="text-3">None</span>;
            const done = t.tests.filter((x) => x.result);
            return done.length ? (
              done.map((x, i) => (
                <div key={i}>
                  {x.name}: {x.result!.value}
                  {x.result!.flag !== "Normal" ? (
                    <>
                      {" "}
                      <Badge status={x.result!.flag} />
                    </>
                  ) : null}
                </div>
              ))
            ) : (
              <Badge status={C.labStatus(t)} />
            );
          },
        },
      ]}
    />
  );
}

export function ResultsTable({ t }: { t: LabTask }) {
  return (
    <table className="mini-table result-table">
      <thead>
        <tr>
          <th>Test</th>
          <th>Result</th>
          <th>Reference</th>
          <th>Flag</th>
        </tr>
      </thead>
      <tbody>
        {t.tests.map((x, i) => (
          <tr key={i}>
            <td>
              <b>{x.name}</b>
            </td>
            <td>
              {x.result ? (
                <>
                  {x.result.value}
                  {x.result.comment ? (
                    <div className="text-3" style={{ fontSize: "var(--fs-xs)" }}>
                      {x.result.comment}
                    </div>
                  ) : null}
                </>
              ) : (
                <span className="text-3">{x.status === "Cancelled" ? "Cancelled" : "Pending"}</span>
              )}
            </td>
            <td className="text-3">
              {x.range} {x.unit || ""}
            </td>
            <td>{x.result ? <Badge status={x.result.flag} /> : null}</td>
          </tr>
        ))}
      </tbody>
    </table>
  );
}

/* ------------------------------------------------------------------ */
/* The consultation form (wizard)                                      */
/* ------------------------------------------------------------------ */

export type StepKey = "vitals" | "notes" | "dx" | "rx" | "lab" | "review";
type RxRow = { drugId: string; dose: string; freq: string; duration: string; qty: string | number };
export type WizardNotes = {
  vitals: Vitals;
  complaint: string;
  history: string;
  exam: string;
  diagnosis: string;
  notes: string;
  followUp: string;
};
export type WizardOrders = {
  rx: PrescriptionInput[];
  tests: string[];
  labNote: string;
  step: number;
};
export type WizardDrug = {
  id: string;
  name: string;
  qty: number;
  unit: string;
  price: number;
  stock: StockStatus;
};

/** What the form starts from: the saved notes and the draft orders. */
export type WizardStart = Partial<Omit<WizardNotes, "vitals">> & {
  vitals?: Vitals | null;
  draft?: Partial<WizardOrders> | null;
};

/**
 * Where the consultation form reads and writes. The demo store and the real API each
 * provide one, so both use the same form.
 */
export interface WizardSource {
  patient: {
    name: string;
    sex?: string;
    age: number | string;
    allergies?: string[] | null;
    photo?: string;
  };
  /** Drugs the doctor can pick. */
  drugs: WizardDrug[];
  drug: (id: string) => WizardDrug | undefined;
  /** The lab test list, or null to hide the Investigations step. */
  labTests: { id: string; name: string; price: number }[] | null;
  /** True when a doctor may prescribe through an allergy clash after confirming. */
  clashOverride: boolean;
  saveDraft: (notes: WizardNotes, orders: WizardOrders, quiet: boolean) => void;
  /** Resolves with an error message, or null when saved. */
  amend: (notes: WizardNotes) => Promise<string | null>;
  complete: (
    notes: WizardNotes & { labNote: string },
    prescription: PrescriptionInput[],
    tests: string[],
  ) => Promise<{ outcome: string[] } | { error: string; step?: StepKey }>;
}

const errText = (e: unknown) => (e as Error).message;

/** The demo store's side of the form. */
function demoSource(c: Consultation): WizardSource {
  const p = C.patient(c.patientId);
  const toDrug = (d: ReturnType<typeof C.drug>): WizardDrug => ({
    id: d.id,
    name: d.name,
    qty: d.qty,
    unit: d.unit,
    price: d.price,
    stock: C.stockStatus(d),
  });
  const drugs = C.byHosp(C.getState().drugs)
    .filter((d) => C.stockStatus(d) !== "Expired")
    .map(toDrug);
  return {
    patient: { ...p, age: C.age(p.dob) },
    drugs,
    drug: (id) => drugs.find((d) => d.id === id) ?? toDrug(C.drug(id)),
    labTests: C.fees().labTests.filter((t) => !t.archived),
    clashOverride: true,
    saveDraft: (notes, orders, quiet) => {
      try {
        C.saveConsultation(c.id, { ...notes, orders });
        if (!quiet) toast("Draft saved.");
      } catch (e) {
        toast(errText(e), { tone: "danger" });
      }
    },
    amend: async (notes) => {
      try {
        C.saveConsultation(c.id, notes);
        return null;
      } catch (e) {
        return errText(e);
      }
    },
    complete: async (notes, prescription, tests) => {
      try {
        return {
          outcome: C.completeConsultation(c.id, notes, { prescription, tests }).outcome || [],
        };
      } catch (e) {
        return { error: errText(e) };
      }
    },
  };
}

/** Each step saves to the draft. Closing keeps the draft; Continue consultation reopens it. */
export function consultWizard(c: Consultation, amend = false) {
  return openConsultWizard(c, demoSource(c), amend);
}

export function openConsultWizard(c: WizardStart, src: WizardSource, amend = false) {
  return openDialog((done) => (
    <ConsultWizard c={c} src={src} amend={amend} done={() => done(undefined)} />
  ));
}

function ConsultWizard({
  c,
  src,
  amend,
  done,
}: {
  c: WizardStart;
  src: WizardSource;
  amend: boolean;
  done: () => void;
}) {
  const p = src.patient;
  const ALL_STEPS: [StepKey, string][] = amend
    ? [
        ["vitals", "Vital signs"],
        ["notes", "Clinical notes"],
        ["dx", "Diagnosis and plan"],
        ["review", "Review"],
      ]
    : [
        ["vitals", "Vital signs"],
        ["notes", "Clinical notes"],
        ["dx", "Diagnosis and plan"],
        ["rx", "Prescription"],
        ["lab", "Investigations"],
        ["review", "Review"],
      ];
  const STEPS = src.labTests ? ALL_STEPS : ALL_STEPS.filter(([k]) => k !== "lab");
  const dft = c.draft;
  const [f, setF] = useState<WizardNotes>({
    vitals: { ...(c.vitals || {}) },
    complaint: c.complaint || "",
    history: c.history || "",
    exam: c.exam || "",
    diagnosis: c.diagnosis || "",
    notes: c.notes || "",
    followUp: c.followUp || "",
  });
  const [rx, setRx] = useState<RxRow[]>((dft?.rx || []).map((r) => ({ ...r })));
  const [tests, setTests] = useState<string[]>([...(dft?.tests || [])]);
  const [labNote, setLabNote] = useState(dft?.labNote || "");
  const [step, setStep] = useState(amend ? 0 : Math.min(dft?.step || 0, STEPS.length - 1));
  const [err, setErr] = useState("");
  const [busy, setBusy] = useState(false);

  const drugs = src.drugs;
  const labTests = src.labTests || [];
  const testOf = (id: string) => labTests.find((t) => t.id === id);
  const key = STEPS[step][0];
  const rxOk = rx.filter((r) => r.drugId && +r.qty > 0);
  const to = [rxOk.length && "Pharmacy", tests.length && "Laboratory"].filter(Boolean) as string[];
  const last = step === STEPS.length - 1;

  const saveDraft = (quiet: boolean, at = step) => {
    if (amend) return;
    src.saveDraft(
      f,
      { rx: rx.map((r) => ({ ...r, qty: +r.qty || 0 })), tests, labNote, step: at },
      quiet,
    );
  };
  const close = (quiet: boolean) => {
    saveDraft(quiet);
    done();
  };

  function check() {
    if (key === "dx" && !f.diagnosis.trim()) {
      setErr("Add a diagnosis or assessment to continue.");
      return false;
    }
    if (key === "rx") {
      const bad = rx.find(
        (r) => !r.drugId || !(+r.qty > 0) || !String(r.dose).trim() || !String(r.duration).trim(),
      );
      if (bad) {
        setErr("Finish each line: drug, dose, duration and quantity. Remove any you don’t need.");
        return false;
      }
    }
    return true;
  }
  const goTo = (i: number) => {
    setErr("");
    setStep(i);
    saveDraft(true, i);
  };

  async function finish() {
    if (busy) return;
    if (!f.diagnosis.trim()) return setErr("Add a diagnosis before finishing.");
    if (amend) {
      setBusy(true);
      const e = await src.amend(f);
      setBusy(false);
      if (e) return setErr(e);
      done();
      toast("Amendment saved.");
      return;
    }
    const allergic = rxOk.map((r) => src.drug(r.drugId)).find((dg) => dg && clash(p, dg.name));
    if (allergic && !src.clashOverride)
      return setErr(
        `${p.name} is allergic to ${clash(p, allergic.name)}. Remove ${allergic.name} or choose another drug.`,
      );
    if (
      allergic &&
      !(await confirm({
        title: `Prescribe ${allergic.name}?`,
        text: `${p.name} is allergic to ${clash(p, allergic.name)}. Only continue if you’ve confirmed it’s safe.`,
        confirmLabel: "Prescribe anyway",
        tone: "danger",
      }))
    )
      return;
    setBusy(true);
    const r = await src.complete(
      { ...f, labNote },
      rxOk.map((x) => ({ ...x, qty: +x.qty })),
      tests,
    );
    setBusy(false);
    if ("error" in r) {
      const at = r.step ? STEPS.findIndex(([k]) => k === r.step) : -1;
      if (at >= 0) setStep(at);
      return setErr(r.error);
    }
    done();
    toast(
      r.outcome.length
        ? `Consultation complete. Sent to ${r.outcome.join(" and ")}; bills are ready.`
        : "Consultation complete.",
    );
  }

  const ta = (
    k: "complaint" | "history" | "exam" | "notes",
    label: string,
    ph: string,
    rows = 3,
  ) => (
    <label className="field">
      <span className="field__label">{label}</span>
      <textarea
        className="input textarea"
        style={{ minHeight: rows * 28 }}
        placeholder={ph}
        value={f[k]}
        onChange={(e) => setF({ ...f, [k]: e.target.value })}
      />
    </label>
  );
  const vit = (k: string, label: string, unit: string, ph: string) => (
    <label className="field">
      <span className="field__label">{label}</span>
      <div className="input-icon">
        <input
          className="input"
          value={String(f.vitals[k] || "")}
          placeholder={ph}
          inputMode="decimal"
          style={{ paddingLeft: 14, paddingRight: 52 }}
          onChange={(e) => setF({ ...f, vitals: { ...f.vitals, [k]: e.target.value } })}
        />
        <span className="input-suffix">{unit}</span>
      </div>
    </label>
  );
  const setRow = (i: number, patch: Partial<RxRow>) =>
    setRx(rx.map((r, j) => (j === i ? { ...r, ...patch } : r)));

  let content: ReactNode;
  if (key === "vitals")
    content = (
      <>
        <p className="text-2" style={{ fontSize: "var(--fs-sm)" }}>
          Record what you measured. Leave anything you didn’t take blank.
        </p>
        <div className="form-grid form-grid--4">
          {vit("bp", "Blood pressure", "mmHg", "120/80")}
          {vit("temp", "Temperature", "°C", "36.8")}
          {vit("pulse", "Pulse", "bpm", "72")}
          {vit("weight", "Weight", "kg", "70")}
        </div>
      </>
    );
  else if (key === "notes")
    content = (
      <div className="form-grid">
        {ta("complaint", "Presenting complaint", "What brings the patient in, and for how long", 2)}
        {ta("history", "History", "Relevant history, medication, previous episodes")}
        {ta("exam", "Examination findings", "What you found on examination")}
      </div>
    );
  else if (key === "dx")
    content = (
      <div className="form-grid">
        <label className="field">
          <span className="field__label">
            Diagnosis / assessment <span className="req">*</span>
          </span>
          <input
            className="input"
            list="dx-list"
            value={f.diagnosis}
            placeholder="Type or pick from the list"
            onChange={(e) => setF({ ...f, diagnosis: e.target.value })}
          />
          <datalist id="dx-list">
            {DX.map((x) => (
              <option key={x} value={x} />
            ))}
          </datalist>
        </label>
        {ta(
          "notes",
          "Consultation notes and advice",
          "Advice given, plan, anything the next clinician should know",
        )}
        <label className="field" style={{ maxWidth: 260 }}>
          <span className="field__label">
            Follow-up date <span className="text-3">(optional)</span>
          </span>
          <DatePicker
            value={f.followUp}
            min={C.day()}
            placeholder="No follow-up"
            onChange={(x) => setF({ ...f, followUp: x })}
          />
        </label>
      </div>
    );
  else if (key === "rx")
    content = (
      <>
        <div className="panel__title-row">
          <p className="text-2" style={{ fontSize: "var(--fs-sm)" }}>
            Add each drug the patient should take. Leave empty if none are needed.
          </p>
          <button
            className="btn btn--secondary btn--sm"
            type="button"
            onClick={() =>
              setRx([...rx, { drugId: "", dose: "", freq: "Twice daily", duration: "", qty: 1 }])
            }
          >
            <Icon name="plus" className="icon--sm" />
            Add drug
          </button>
        </div>
        <div className="rx-rows">
          {rx.length ? (
            rx.map((r, i) => {
              const dg = r.drugId ? src.drug(r.drugId) : null;
              const warn = dg && clash(p, dg.name);
              const stt = dg?.stock;
              return (
                <div className="rx-row" key={i}>
                  <label className="field">
                    <span className="field__label">Drug</span>
                    <Select
                      value={r.drugId}
                      onChange={(x) => setRow(i, { drugId: x })}
                      placeholder="Choose a drug"
                      options={[
                        { value: "", label: "Choose a drug" },
                        ...drugs.map((x) => ({
                          value: x.id,
                          label: `${x.name} · ${x.qty} ${x.unit}${x.qty ? "" : " (out of stock)"}`,
                        })),
                      ]}
                    />
                  </label>
                  <label className="field">
                    <span className="field__label">Dose</span>
                    <input
                      className="input"
                      value={r.dose}
                      placeholder="e.g. 500mg"
                      onChange={(e) => setRow(i, { dose: e.target.value })}
                    />
                  </label>
                  <label className="field">
                    <span className="field__label">Frequency</span>
                    <Select
                      value={r.freq}
                      onChange={(x) => setRow(i, { freq: x })}
                      options={FREQ}
                    />
                  </label>
                  <label className="field">
                    <span className="field__label">Duration</span>
                    <input
                      className="input"
                      value={r.duration}
                      placeholder="e.g. 5 days"
                      onChange={(e) => setRow(i, { duration: e.target.value })}
                    />
                  </label>
                  <label className="field">
                    <span className="field__label">Quantity</span>
                    <input
                      className="input"
                      type="number"
                      min={1}
                      value={r.qty}
                      onChange={(e) => setRow(i, { qty: e.target.value })}
                    />
                  </label>
                  <button
                    className="icon-btn"
                    type="button"
                    aria-label="Remove drug"
                    onClick={() => setRx(rx.filter((_, j) => j !== i))}
                  >
                    <Icon name="trash" className="icon--sm" />
                  </button>
                  {warn ? (
                    <div className="rx-row__warn rx-row__warn--danger">
                      <Icon name="alert-triangle" className="icon--sm" /> {p.name} is allergic to{" "}
                      {warn}. Check before prescribing {dg!.name}.
                    </div>
                  ) : null}
                  {dg && stt && ["Out of stock", "Low stock"].includes(stt) ? (
                    <div className="rx-row__warn">
                      <Icon name="alert" className="icon--sm" /> {stt}: {dg.qty} {dg.unit} left.
                      Pharmacy may ask to substitute.
                    </div>
                  ) : null}
                  {dg ? (
                    <div className="rx-row__price">{money(dg.price * (+r.qty || 0))}</div>
                  ) : null}
                </div>
              );
            })
          ) : (
            <p className="text-2" style={{ marginTop: 10 }}>
              No drugs added.
            </p>
          )}
        </div>
      </>
    );
  else if (key === "lab")
    content = (
      <>
        <p className="text-2" style={{ fontSize: "var(--fs-sm)" }}>
          Tick the tests to request. Each is billed to the patient.{" "}
          <b>
            {tests.length
              ? `${plural(tests.length, "test")} · ${money(C.sum(tests, (t) => testOf(t)?.price || 0))}`
              : ""}
          </b>
        </p>
        <div className="test-chips">
          {labTests.map((t) => (
            <label className="test-chip" key={t.id}>
              <input
                type="checkbox"
                className="checkbox"
                checked={tests.includes(t.id)}
                onChange={(e) =>
                  setTests(e.target.checked ? [...tests, t.id] : tests.filter((x) => x !== t.id))
                }
              />
              <span>{t.name}</span>
              <small>{money(t.price)}</small>
            </label>
          ))}
        </div>
        <label className="field" style={{ marginTop: 14 }}>
          <span className="field__label">
            Note for the lab <span className="text-3">(optional)</span>
          </span>
          <input
            className="input"
            value={labNote}
            placeholder="e.g. Fasting since 10pm"
            onChange={(e) => setLabNote(e.target.value)}
          />
        </label>
      </>
    );
  else {
    const V = f.vitals;
    content = (
      <>
        <dl className="dgrid dgrid--4">
          <F k="Blood pressure" empty="Not recorded">
            {V.bp}
          </F>
          <F k="Temperature" empty="Not recorded">
            {V.temp ? `${V.temp} °C` : ""}
          </F>
          <F k="Pulse" empty="Not recorded">
            {V.pulse ? `${V.pulse} bpm` : ""}
          </F>
          <F k="Weight" empty="Not recorded">
            {V.weight ? `${V.weight} kg` : ""}
          </F>
        </dl>
        <div className="dsection-label">Notes</div>
        <dl className="dgrid">
          <F k="Presenting complaint" empty="Not recorded">
            {f.complaint}
          </F>
          <F k="History" empty="Not recorded">
            {f.history}
          </F>
          <F k="Examination" empty="Not recorded">
            {f.exam}
          </F>
          <F k="Diagnosis" empty="Not recorded">
            {f.diagnosis ? (
              <span className="dx">{f.diagnosis}</span>
            ) : (
              <span className="text-danger">Required</span>
            )}
          </F>
          <F k="Notes and advice" empty="Not recorded">
            {f.notes}
          </F>
          <F k="Follow-up" empty="Not recorded">
            {f.followUp ? date(f.followUp) : ""}
          </F>
        </dl>
        {amend ? null : (
          <>
            <div className="dsection-label">Referrals</div>
            {rxOk.length ? (
              <table className="pay-lines">
                <tbody>
                  {rxOk.map((r, i) => {
                    const dg = src.drug(r.drugId);
                    return (
                      <tr key={i}>
                        <td>
                          <b>{dg?.name ?? r.drugId}</b>
                          <div className="text-3">
                            {r.dose}, {r.freq.toLowerCase()}, {r.duration} · qty {r.qty}
                          </div>
                        </td>
                        <td>{money((dg?.price || 0) * +r.qty)}</td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            ) : (
              <p className="text-2">No prescription.</p>
            )}
            {tests.length ? (
              <table className="pay-lines" style={{ marginTop: 10 }}>
                <tbody>
                  {tests.map((t) => (
                    <tr key={t}>
                      <td>{testOf(t)?.name ?? t}</td>
                      <td>{money(testOf(t)?.price || 0)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            ) : (
              <p className="text-2" style={{ marginTop: 6 }}>
                No investigations.
              </p>
            )}
            <div className="callout" style={{ marginTop: 16 }}>
              <Icon name={to.length ? "arrow-right" : "check-circle"} className="icon--sm" />{" "}
              <span>
                {to.length ? (
                  <>
                    Completing sends this to <b>{to.join(" and ")}</b> and creates the bills for the
                    patient to pay.
                  </>
                ) : (
                  "No referral. The visit ends when you complete it."
                )}
              </span>
            </div>
          </>
        )}
      </>
    );
  }

  return (
    <Modal
      className="modal modal--xl consult-wiz"
      onClose={() => close(true)}
      closeOnBackdrop={false}
    >
      <div className="modal__head">
        <div className="member-cell">
          <Avatar person={p} />
          <div className="member-cell__text">
            <h2 className="modal__title">
              {amend ? "Amend consultation notes" : "Consultation"} · {p.name}
            </h2>
            <p className="modal__sub">
              {p.sex}, {p.age} ·{" "}
              {(p.allergies || []).length ? (
                <span className="text-danger">Allergic to {p.allergies!.join(", ")}</span>
              ) : (
                "No known allergies"
              )}
              {amend ? " · Changes are saved as a signed amendment" : ""}
            </p>
          </div>
        </div>
        <button
          className="icon-btn"
          type="button"
          aria-label={amend ? "Close" : "Save draft and close"}
          onClick={() => close(false)}
        >
          <Icon name="x" />
        </button>
      </div>
      <div className="cw-steps" role="tablist">
        {STEPS.map(([k, l], i) => (
          <button
            key={k}
            type="button"
            role="tab"
            className={cx("cw-step", i === step && "is-current", i < step && "is-done")}
            aria-selected={i === step}
            onClick={() => {
              if (i <= step || check()) goTo(i);
            }}
          >
            <span className="cw-step__n">{i < step ? <Icon name="check" /> : i + 1}</span>
            <span className="cw-step__l">{l}</span>
          </button>
        ))}
      </div>
      <div className="modal__body form-grid" key={key}>
        <h3 className="cw-title">{STEPS[step][1]}</h3>
        {content}
        <span className="field__error">{err}</span>
      </div>
      <div className="modal__foot" style={{ justifyContent: "space-between" }}>
        {amend ? (
          <button className="btn btn--secondary" type="button" onClick={done}>
            Cancel
          </button>
        ) : (
          <button className="btn btn--ghost" type="button" onClick={() => close(false)}>
            <Icon name="download" className="icon--sm" />
            Save draft and close
          </button>
        )}
        <div className="row" style={{ "--gap": "10px" } as React.CSSProperties}>
          {step ? (
            <button className="btn btn--secondary" type="button" onClick={() => goTo(step - 1)}>
              <Icon name="arrow-left" className="icon--sm" />
              Back
            </button>
          ) : null}
          {last ? (
            <button className="btn btn--primary" type="button" onClick={finish} disabled={busy}>
              {busy
                ? "Saving…"
                : amend
                  ? "Save amendment"
                  : to.length
                    ? `Complete and send to ${to.join(" and ")}`
                    : "Complete consultation"}
            </button>
          ) : (
            <button
              className="btn btn--primary"
              type="button"
              onClick={() => {
                if (check()) goTo(step + 1);
              }}
            >
              Next: {STEPS[step + 1][1]} <Icon name="arrow-right" className="icon--sm" />
            </button>
          )}
        </div>
      </div>
    </Modal>
  );
}
