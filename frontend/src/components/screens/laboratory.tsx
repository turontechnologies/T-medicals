"use client";

/**
 * Laboratory: request list and one request (start processing, enter results,
 * corrections that keep the earlier result on record, cancel a test, complete
 * and notify the doctor).
 *
 * Rules (docs/business-rules.md):
 * - Nothing starts until the bill is fully paid.
 * - A corrected result keeps the previous one, with who corrected it and why.
 * - A cancelled paid test is refunded (Finance approves) or kept as patient credit.
 *
 * Author: Adedara Samuel
 */
import Link from "next/link";
import { type FormEvent, useState } from "react";

import { DataTable } from "@/components/tm/data-table";
import { Select } from "@/components/tm/fields";
import { Badge, EmptyState, Icon, PatientCell } from "@/components/tm/icon";
import { ask } from "@/components/tm/overlay";
import { PayBox } from "@/components/tm/payment";
import { Screen } from "@/components/tm/screen";
import { isApiMode } from "@/config/data-source";
import { routes } from "@/config/routes";
import * as C from "@/lib/tm/core";
import { ago, date, dateTime, isToday, money, plural } from "@/lib/tm/format";
import { go } from "@/lib/tm/go";
import { useSticky } from "@/lib/tm/use-sticky";
import { act, useTM } from "@/lib/tm/use-tm";
import type { LabTask, LabTestOrder } from "@/types/domain";

import { PageHeader, Panel, Tabs } from "./common";
import { ApiLaboratoryScreen, ApiLabTaskScreen } from "./laboratory-api";
import { TaskHeader } from "./pharmacy";

type LTab = "processing" | "completed" | "history" | "pending";

export function LaboratoryScreen() {
  useTM();
  if (isApiMode) return <ApiLaboratoryScreen />;
  return (
    <Screen title="Laboratory" perm={["laboratory", 1]}>
      <List />
    </Screen>
  );
}

function List() {
  const all = C.byHosp(C.getState().labTasks);
  const groups: Record<LTab, LabTask[]> = {
    pending: all.filter((t) => C.labStatus(t) === "Pending"),
    processing: all.filter((t) => C.labStatus(t) === "Processing"),
    completed: all.filter((t) => C.labStatus(t) === "Completed" && isToday(t.completedAt)),
    history: all.filter(
      (t) =>
        (C.labStatus(t) === "Completed" && !isToday(t.completedAt)) ||
        C.labStatus(t) === "Cancelled",
    ),
  };
  groups.pending.sort(
    (a, b) => (b.paidAt ? 1 : 0) - (a.paidAt ? 1 : 0) || a.createdAt.localeCompare(b.createdAt),
  );
  const [tab, setTab] = useSticky<LTab>("lab.tab", "processing");
  const [q, setQ] = useSticky("lab.q", "");
  const ql = q.toLowerCase();
  const rows = groups[tab].filter(
    (t) =>
      !ql ||
      (C.patient(t.patientId).name + t.patientId + t.tests.map((x) => x.name).join(" "))
        .toLowerCase()
        .includes(ql),
  );
  const tabs: [LTab, string][] = [
    ["processing", "Processing"],
    ["completed", "Completed today"],
    ["history", "History"],
    ["pending", "Pending"],
  ];
  return (
    <>
      <PageHeader
        title="Laboratory"
        lede="Investigations requested by doctors. Nothing starts until it’s paid."
      />
      <section className="panel">
        <div className="panel__title-row">
          <Tabs
            tabs={tabs.map(([k, l]) => [k, `${l} (${groups[k].length})`])}
            value={tab}
            onChange={setTab}
          />
          <div className="input-icon" style={{ flex: "0 1 260px", minWidth: 200 }}>
            <Icon name="search" className="icon--sm" />
            <input
              className="input"
              placeholder="Search patient or test"
              value={q}
              onChange={(e) => setQ(e.target.value)}
            />
          </div>
        </div>
        <div style={{ marginTop: 16 }}>
          <DataTable
            rows={rows}
            resetKey={tab + q}
            pageSize={10}
            className="table--clickable"
            empty={{ title: "Nothing here", text: "" }}
            onRowClick={(t) => go(routes.labTask(t.id))}
            columns={[
              {
                key: "p",
                label: "Patient",
                render: (t) => <PatientCell person={C.patient(t.patientId)} />,
              },
              {
                key: "c",
                label: "Consultation",
                className: "nowrap",
                render: (t) => (
                  <>
                    {t.consultationId}
                    <div className="text-3" style={{ fontSize: "var(--fs-xs)" }}>
                      {C.staffMember(t.doctorId).name}
                    </div>
                  </>
                ),
              },
              {
                key: "i",
                label: "Investigations",
                render: (t) => (
                  <span style={{ fontSize: "var(--fs-sm)" }}>
                    {t.tests.map((x) => x.name).join(", ")}
                  </span>
                ),
              },
              {
                key: "d",
                label: "Requested",
                className: "nowrap",
                render: (t) => (tab === "history" ? date(t.createdAt) : ago(t.createdAt)),
              },
              {
                key: "b",
                label: "Bill",
                className: "num nowrap",
                render: (t) => money(C.totals(C.bill(t.billId!)).total),
              },
              {
                key: "ps",
                label: "Payment",
                className: "nowrap",
                render: (t) => <Badge status={C.totals(C.bill(t.billId!)).status} />,
              },
              {
                key: "s",
                label: "Status",
                className: "nowrap",
                render: (t) => {
                  const s = C.labStatus(t);
                  return s === "Pending" && t.paidAt ? (
                    <Badge status="Ready to start" tone="info" />
                  ) : (
                    <Badge status={s} />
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

/* ------------------------------------------------------------------ */
/* One lab request                                                     */
/* ------------------------------------------------------------------ */

export function LabTaskScreen({ id }: { id: string }) {
  useTM();
  if (isApiMode) return <ApiLabTaskScreen id={id} />;
  // Lab staff and doctors can open a request (doctors to read their patients' results).
  return (
    <Screen title={`Lab request ${id}`}>
      {C.can("laboratory") || C.can("consultation", 3) ? (
        <LabTaskPage id={id} />
      ) : (
        <div className="card">
          <EmptyState title="You don’t have access to this" />
        </div>
      )}
    </Screen>
  );
}

const fileName = (f: unknown) =>
  typeof f === "string"
    ? f
    : f && typeof f === "object" && "name" in f
      ? String((f as { name: string }).name)
      : "";

function LabTaskPage({ id }: { id: string }) {
  const t = C.labTask(id);
  if (!t || t.hospitalId !== C.hospitalId())
    return (
      <div className="card">
        <div className="empty-state">
          <h2>Lab request not found</h2>
          <Link className="btn btn--primary" href={routes.laboratory}>
            Back
          </Link>
        </div>
      </div>
    );
  const st = C.labStatus(t);
  const paid = C.isPaid(t.billId);
  const lab = C.can("laboratory", 2);
  const working = lab && st === "Processing";
  const [back, backLabel] = C.can("laboratory")
    ? [routes.laboratory, "Back to laboratory"]
    : [routes.consult(t.consultationId), "Back to consultation"];
  const left = t.tests.filter((x) => x.status === "Pending").length;

  async function cancelTest(i: number) {
    const x = t!.tests[i];
    const r = await ask({
      title: `Cancel ${x.name}?`,
      text: C.isPaid(t!.billId)
        ? `The patient paid ${money(x.price)} for this test.`
        : "It’ll be taken off the bill.",
      placeholder: "e.g. Reagent out of stock",
      confirm: "Cancel test",
      tone: "danger",
      optionsLabel: "If already paid",
      options: [
        { value: "refund", label: "Refund the patient (Finance approves)" },
        { value: "credit", label: "Keep it as credit on the patient’s account" },
      ],
    });
    if (r)
      act(
        () => C.cancelTest(t!.id, i, r.text, (r.option as "refund" | "credit") || "refund"),
        "Test cancelled.",
      );
  }

  return (
    <>
      <TaskHeader t={t} back={back} backLabel={backLabel} status={st} />
      {st === "Pending" && !paid ? (
        <div className="callout callout--warning">
          <Icon name="lock" className="icon--sm" />{" "}
          <span>Investigations can’t start until the bill is fully paid.</span>
        </div>
      ) : null}
      <PayBox billId={t.billId!} />
      {t.clinicalNote ? (
        <div className="callout">
          <Icon name="message" className="icon--sm" />{" "}
          <span>
            <b>Note from {C.staffMember(t.doctorId).name}:</b> {t.clinicalNote}
          </span>
        </div>
      ) : null}
      <Panel>
        <div className="panel__title-row">
          <h3 className="panel__title">Investigations</h3>
          {lab && st === "Pending" && paid ? (
            <button
              className="btn btn--primary"
              type="button"
              onClick={() => act(() => C.startLab(t.id), "Processing started.")}
            >
              <Icon name="flask" className="icon--sm" />
              Start processing
            </button>
          ) : null}
          {st === "Completed" ? (
            <span className="text-2" style={{ fontSize: "var(--fs-sm)" }}>
              Completed by {t.completedBy?.name} · {dateTime(t.completedAt)} · doctor notified
              in-app and by email
            </span>
          ) : null}
        </div>
        <div className="lab-tests">
          {t.tests.map((x, i) => (
            <div key={i} className={`lab-test lab-test--${x.status.toLowerCase()}`}>
              <div className="lab-test__head">
                <div>
                  <b>{x.name}</b>
                  <span className="text-3">
                    {" "}
                    · Reference {x.range} {x.unit || ""} · {money(x.price)}
                  </span>
                </div>
                {x.status === "Pending" ? (
                  <Badge status="Awaiting result" tone="" />
                ) : (
                  <Badge status={x.status} />
                )}
              </div>
              {x.result ? (
                <div className="lab-result">
                  <div>
                    <span>Result</span>
                    <b>{x.result.value}</b>
                  </div>
                  <div>
                    <span>Flag</span>
                    <Badge status={x.result.flag} />
                  </div>
                  <div>
                    <span>Recorded</span>
                    {x.result.by.name} · {dateTime(x.result.at)}
                  </div>
                  {x.result.comment ? (
                    <div style={{ gridColumn: "1/-1" }}>
                      <span>Comment</span>
                      {x.result.comment}
                    </div>
                  ) : null}
                  {x.result.file ? (
                    <div style={{ gridColumn: "1/-1" }}>
                      <span>Attachment</span>
                      <Icon name="paperclip" className="icon--sm" /> {fileName(x.result.file)}
                    </div>
                  ) : null}
                </div>
              ) : null}
              {x.previous.length ? (
                <details className="prev-results">
                  <summary>{plural(x.previous.length, "earlier result")} (corrected)</summary>
                  {x.previous.map((pv, k) => (
                    <div key={k}>
                      <s>{pv.value}</s> · {pv.by.name}, {dateTime(pv.at)} · corrected by{" "}
                      {pv.replacedBy.name}: {pv.reason}
                    </div>
                  ))}
                </details>
              ) : null}
              {x.cancelled ? (
                <p className="text-3" style={{ fontSize: "var(--fs-sm)" }}>
                  Cancelled by {x.cancelled.by.name}: {x.cancelled.reason} ·{" "}
                  {x.cancelled.resolution === "credit"
                    ? "kept as credit for the patient"
                    : "refund requested"}
                </p>
              ) : null}
              {working && x.status !== "Cancelled" ? (
                <ResultForm t={t} i={i} x={x} onCancel={() => cancelTest(i)} />
              ) : null}
              {lab && st === "Pending" && x.status === "Pending" ? (
                <div>
                  <button
                    className="btn btn--ghost btn--sm"
                    type="button"
                    onClick={() => cancelTest(i)}
                  >
                    Can’t do this test
                  </button>
                </div>
              ) : null}
            </div>
          ))}
        </div>
        {working ? (
          <div
            className="row"
            style={
              { justifyContent: "flex-end", marginTop: 16, "--gap": "10px" } as React.CSSProperties
            }
          >
            <span className="text-2" style={{ fontSize: "var(--fs-sm)" }}>
              {left ? `${plural(left, "test")} still need a result` : "All results recorded"}
            </span>
            <button
              className="btn btn--primary"
              type="button"
              disabled={!!left}
              onClick={() =>
                act(
                  () => C.completeLab(t.id),
                  `Results sent. ${C.staffMember(t.doctorId).name} was notified in-app and by email.`,
                )
              }
            >
              <Icon name="send" className="icon--sm" />
              Complete and notify doctor
            </button>
          </div>
        ) : null}
      </Panel>
    </>
  );
}

function ResultForm({
  t,
  i,
  x,
  onCancel,
}: {
  t: LabTask;
  i: number;
  x: LabTestOrder;
  onCancel: () => void;
}) {
  const [value, setValue] = useState("");
  const [flag, setFlag] = useState("Normal");
  const [comment, setComment] = useState("");
  const [file, setFile] = useState<File | null>(null);
  const [reason, setReason] = useState("");

  function submit(e: FormEvent) {
    e.preventDefault();
    if (!value.trim()) return;
    const r = act(
      () =>
        C.enterResult(
          t.id,
          i,
          {
            value: value.trim(),
            flag,
            comment: comment.trim(),
            file: file ? { name: file.name, size: file.size } : null,
          },
          reason.trim(),
        ),
      "Result saved.",
    );
    if (r !== null) {
      setValue("");
      setComment("");
      setFile(null);
      setReason("");
    }
  }

  return (
    <form className="result-form" onSubmit={submit}>
      <label className="field">
        <span className="field__label">{x.result ? "Corrected result" : "Result"}</span>
        <input
          className="input"
          required
          placeholder={x.unit ? `Value in ${x.unit}` : "e.g. Not seen"}
          value={value}
          onChange={(e) => setValue(e.target.value)}
        />
      </label>
      <label className="field">
        <span className="field__label">Flag</span>
        <Select value={flag} onChange={setFlag} options={["Normal", "High", "Low", "Abnormal"]} />
      </label>
      <label className="field">
        <span className="field__label">
          Comment <span className="text-3">(optional)</span>
        </span>
        <input className="input" value={comment} onChange={(e) => setComment(e.target.value)} />
      </label>
      <label className="field">
        <span className="field__label">
          Attach file <span className="text-3">(optional)</span>
        </span>
        <input
          className="input"
          type="file"
          accept="image/*,.pdf"
          style={{ paddingTop: 9 }}
          onChange={(e) => setFile(e.target.files?.[0] || null)}
        />
      </label>
      {x.result ? (
        <label className="field" style={{ gridColumn: "1/-1" }}>
          <span className="field__label">Why is this being corrected?</span>
          <input
            className="input"
            required
            placeholder="The earlier result stays on record"
            value={reason}
            onChange={(e) => setReason(e.target.value)}
          />
        </label>
      ) : null}
      <div className="row" style={{ "--gap": "8px", gridColumn: "1/-1" } as React.CSSProperties}>
        <button className="btn btn--primary btn--sm" type="submit">
          {x.result ? "Save correction" : "Save result"}
        </button>
        {x.status === "Pending" ? (
          <button className="btn btn--ghost btn--sm" type="button" onClick={onCancel}>
            Can’t do this test
          </button>
        ) : null}
      </div>
    </form>
  );
}
