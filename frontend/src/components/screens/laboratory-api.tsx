"use client";

/**
 * Laboratory against the real API (contract §8): the request list and one request
 * (start processing, record and correct results with an optional file, cancel a test
 * with a refund or patient credit, complete and notify the doctor).
 *
 * The server decides what the caller may do (`can` on the request); the buttons follow
 * those flags. Results stay editable after completion, for corrections (§8.5).
 *
 * Author: Adedara Samuel
 */
import Link from "next/link";
import { type FormEvent, useState } from "react";

import { MONEY_KEYS, payBill } from "@/components/tm/api-payment";
import { type Column, DataTable, usePaging } from "@/components/tm/data-table";
import { Select } from "@/components/tm/fields";
import { Avatar, Badge, EmptyState, Icon, PatientCell } from "@/components/tm/icon";
import { PageSkeleton } from "@/components/tm/loading";
import { LoadError } from "@/components/tm/load-error";
import { ask } from "@/components/tm/overlay";
import { Screen } from "@/components/tm/screen";
import { env } from "@/config/env";
import { routes } from "@/config/routes";
import { useLabCounts, useLabTask, useLabTasks } from "@/hooks/queries/use-clinical";
import { useDebounced } from "@/hooks/use-debounced";
import { ApiError } from "@/lib/api/api-error";
import { runApi } from "@/lib/api/run";
import { getQueryClient } from "@/lib/query/query-client";
import { queryKeys } from "@/lib/query/query-keys";
import * as C from "@/lib/tm/core";
import { ago, date, dateTime, money, plural } from "@/lib/tm/format";
import { go } from "@/lib/tm/go";
import { useSticky } from "@/lib/tm/use-sticky";
import { labService } from "@/services/lab.service";
import type {
  ApiLabFile,
  ApiLabTask,
  ApiLabTest,
  LabResultBody,
  LabTaskRow,
  LabView,
  ResultFlagValue,
} from "@/types/api-models";

import { PageHeader, Panel, Tabs } from "./common";

/** A lab change can move the bill, the patient's credit and the doctor's results callout. */
const LAB_KEYS = [...MONEY_KEYS, queryKeys.labTasks.all];

const setTask = (t: ApiLabTask) =>
  getQueryClient().setQueryData(queryKeys.labTasks.detail(t.id), t);

/** Signed file links are API paths ("/api/v1/lab/files/…"); they need the API's host. */
const fileHref = (f: ApiLabFile) => new URL(f.url, env.NEXT_PUBLIC_API_BASE_URL).toString();

const kb = (n: number) =>
  n < 1024 * 1024 ? `${Math.round(n / 1024)} KB` : `${(n / 1048576).toFixed(1)} MB`;

/* ------------------------------------------------------------------ */
/* List                                                                */
/* ------------------------------------------------------------------ */

export function ApiLaboratoryScreen() {
  return (
    <Screen title="Laboratory" perm={["laboratory", 1]}>
      <List />
    </Screen>
  );
}

const TABS: [LabView, string, "processing" | "completedToday" | "history" | "pending"][] = [
  ["processing", "Processing", "processing"],
  ["completed-today", "Completed today", "completedToday"],
  ["history", "History", "history"],
  ["pending", "Pending", "pending"],
];

function List() {
  const [tab, setTab] = useSticky<LabView>("lab.view", "processing");
  const [q, setQ] = useSticky("lab.q", "");
  const search = useDebounced(q.trim());
  const paging = usePaging(`${tab}|${search}`);
  const list = useLabTasks({
    view: tab,
    q: search || undefined,
    page: paging.apiPage,
    size: paging.size,
  });
  const counts = useLabCounts().data;
  const rows = list.data?.content ?? [];

  const columns: Column<LabTaskRow>[] = [
    { key: "p", label: "Patient", render: (t) => <PatientCell person={t.patient} /> },
    {
      key: "c",
      label: "Consultation",
      className: "nowrap",
      render: (t) => (
        <>
          {t.consultationId}
          <div className="text-3" style={{ fontSize: "var(--fs-xs)" }}>
            {t.doctor.name}
          </div>
        </>
      ),
    },
    {
      key: "i",
      label: "Investigations",
      render: (t) => <span style={{ fontSize: "var(--fs-sm)" }}>{t.tests.join(", ")}</span>,
    },
    {
      key: "d",
      label: "Requested",
      className: "nowrap",
      render: (t) => (tab === "history" ? date(t.createdAt) : ago(t.createdAt)),
    },
    { key: "b", label: "Bill", className: "num nowrap", render: (t) => money(t.billTotal) },
    {
      key: "ps",
      label: "Payment",
      className: "nowrap",
      render: (t) => <Badge status={t.billStatus} />,
    },
    {
      key: "s",
      label: "Status",
      className: "nowrap",
      render: (t) =>
        t.readyToStart ? (
          <Badge status="Ready to start" tone="info" />
        ) : (
          <Badge status={t.status} />
        ),
    },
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
            tabs={TABS.map(([k, l, c]) => [
              k,
              counts
                ? `${l} (${counts[c]})${k === "pending" && counts.readyToStart ? ` · ${counts.readyToStart} ready` : ""}`
                : l,
            ])}
            value={tab}
            onChange={setTab}
          />
          <div className="input-icon" style={{ flex: "0 1 260px", minWidth: 200 }}>
            <Icon name="search" className="icon--sm" />
            <input
              className="input"
              placeholder="Search patient or test"
              aria-label="Search lab requests"
              value={q}
              onChange={(e) => setQ(e.target.value)}
            />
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
                ? { title: "No match", text: `No lab request matches “${search}”.` }
                : { title: "Nothing here", text: "" }
            }
            onRowClick={(t) => go(routes.labTask(t.id))}
            columns={columns}
          />
        </div>
      </section>
    </>
  );
}

/* ------------------------------------------------------------------ */
/* One lab request                                                     */
/* ------------------------------------------------------------------ */

export function ApiLabTaskScreen({ id }: { id: string }) {
  // Lab staff and doctors can open a request (doctors to read their patients' results).
  return (
    <Screen title={`Lab request ${id}`}>
      {C.can("laboratory") || C.can("consultation", 3) ? (
        <TaskPage id={id} />
      ) : (
        <div className="card">
          <EmptyState title="You don’t have access to this" />
        </div>
      )}
    </Screen>
  );
}

function TaskPage({ id }: { id: string }) {
  const q = useLabTask(id);
  const t = q.data;
  const [busy, setBusy] = useState(false);

  if (q.isPending) return <PageSkeleton tiles={0} />;
  if (q.error instanceof ApiError && q.error.isNotFound)
    return (
      <div className="card">
        <EmptyState
          icon="flask"
          title="Lab request not found"
          action={
            <Link className="btn btn--primary" href={routes.laboratory}>
              Back to laboratory
            </Link>
          }
        />
      </div>
    );
  if (q.isError || !t) return <LoadError error={q.error} retry={() => q.refetch()} />;

  const p = t.patient;
  const can = t.can;
  const paid = !!t.paidAt;
  const [back, backLabel] = C.can("laboratory")
    ? [routes.laboratory, "Back to laboratory"]
    : [routes.consult(t.consultationId), "Back to consultation"];
  const left = t.tests.filter((x) => x.status === "Pending").length;

  async function run(call: () => ReturnType<typeof labService.start>, success?: string) {
    setBusy(true);
    const r = await runApi(call, { success, invalidate: LAB_KEYS });
    setBusy(false);
    if (r) setTask(r);
    return r;
  }

  async function cancelTest(i: number) {
    const x = t!.tests[i];
    const r = await ask({
      title: `Cancel ${x.name}?`,
      text: paid
        ? `The patient paid ${money(x.price)} for this test. Choose what happens to the money.`
        : "It’ll be taken off the bill.",
      label: "Reason",
      placeholder: "e.g. Reagent out of stock",
      confirm: "Cancel test",
      tone: "danger",
      ...(paid
        ? {
            optionsLabel: "The money already paid",
            options: [
              { value: "refund", label: "Refund the patient (Finance approves)" },
              { value: "credit", label: "Keep it as credit on the patient’s account" },
            ],
          }
        : {}),
    });
    // The server's message says whether a refund or a credit followed.
    if (r)
      await run(() =>
        labService.cancelTest(t!.id, i, r.text, (r.option as "refund" | "credit") || "refund"),
      );
  }

  return (
    <>
      <Link className="back-link" href={back}>
        <Icon name="arrow-left" className="icon--sm" />
        {backLabel}
      </Link>
      <section className="panel profile-head profile-head--compact">
        <Avatar person={p} />
        <div className="profile-head__main">
          <div className="row" style={{ "--gap": "10px" } as React.CSSProperties}>
            <h2 className="profile-head__name">
              <Link href={routes.patient(p.id)}>{p.name}</Link>
            </h2>
            {t.readyToStart ? (
              <Badge status="Ready to start" tone="info" />
            ) : (
              <Badge status={t.status} />
            )}
          </div>
          <div className="profile-head__meta">
            {t.id} · {p.id} · {p.sex}, {p.age} · Requested by {t.doctor.name} ·{" "}
            {dateTime(t.createdAt)} ·{" "}
            {C.can("consultation", 3) ? (
              <Link href={routes.consult(t.consultationId)}>{t.consultationId}</Link>
            ) : (
              t.consultationId
            )}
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
      </section>
      {t.status === "Pending" && !paid ? (
        <div className="callout callout--warning">
          <Icon name="lock" className="icon--sm" />{" "}
          <span>Investigations can’t start until the bill is fully paid.</span>
        </div>
      ) : null}
      {t.status === "Cancelled" ? (
        <div className="callout callout--danger">
          <Icon name="x-circle" className="icon--sm" />{" "}
          <span>
            This request was cancelled{t.cancelledAt ? ` on ${dateTime(t.cancelledAt)}` : ""}.
          </span>
        </div>
      ) : null}
      <Panel>
        <div className="panel__title-row">
          <div>
            <h3 className="panel__title">Laboratory bill · {t.billId}</h3>
            <p className="text-2" style={{ fontSize: "var(--fs-sm)", marginTop: 2 }}>
              {money(t.bill.total)} billed · {money(t.bill.net)} paid
              {t.bill.balance ? (
                <>
                  {" "}
                  · Balance <b className="text-danger">{money(t.bill.balance)}</b>
                </>
              ) : null}
              {t.bill.credit ? <> · {money(t.bill.credit)} credit</> : null}{" "}
              <Badge status={t.bill.status} />
            </p>
          </div>
          <div className="row" style={{ "--gap": "8px" } as React.CSSProperties}>
            {t.billId && C.can("finance", 1) ? (
              <Link className="btn btn--secondary btn--sm" href={routes.bill(t.billId)}>
                Open bill
              </Link>
            ) : null}
            {t.billId && C.can("finance", 2) && t.bill.balance > 0 && t.status !== "Cancelled" ? (
              <button
                className="btn btn--primary btn--sm"
                type="button"
                onClick={() => payBill(t.billId!)}
              >
                Take {money(t.bill.balance)}
              </button>
            ) : null}
          </div>
        </div>
      </Panel>
      {t.clinicalNote ? (
        <div className="callout">
          <Icon name="message" className="icon--sm" />{" "}
          <span>
            <b>Note from {t.doctor.name}:</b> {t.clinicalNote}
          </span>
        </div>
      ) : null}
      <Panel>
        <div className="panel__title-row">
          <h3 className="panel__title">Investigations</h3>
          {can.start ? (
            <button
              className="btn btn--primary"
              type="button"
              disabled={busy}
              onClick={() => run(() => labService.start(t.id))}
            >
              <Icon name="flask" className="icon--sm" />
              {busy ? "Starting…" : "Start processing"}
            </button>
          ) : null}
          {t.status === "Completed" ? (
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
                    · Reference {x.range || "—"} {x.unit || ""} · {money(x.price)}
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
                      <a href={fileHref(x.result.file)} target="_blank" rel="noreferrer">
                        <Icon name="paperclip" className="icon--sm" /> {x.result.file.name}
                      </a>{" "}
                      <span className="text-3">({kb(x.result.file.size)})</span>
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
              {can.enterResults && x.status !== "Cancelled" ? (
                <ResultForm
                  key={x.result?.at ?? "new"}
                  t={t}
                  i={i}
                  x={x}
                  onCancel={can.cancelTests && x.status === "Pending" ? () => cancelTest(i) : null}
                />
              ) : null}
              {!can.enterResults && can.cancelTests && x.status === "Pending" ? (
                <div>
                  <button
                    className="btn btn--ghost btn--sm"
                    type="button"
                    disabled={busy}
                    onClick={() => cancelTest(i)}
                  >
                    Can’t do this test
                  </button>
                </div>
              ) : null}
            </div>
          ))}
        </div>
        {t.status === "Processing" && can.enterResults ? (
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
              disabled={!can.complete || busy}
              onClick={() => run(() => labService.complete(t.id))}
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

const FLAGS: ResultFlagValue[] = ["Normal", "High", "Low", "Abnormal", "Critical"];
const MAX_FILE = 5 * 1024 * 1024;

const readFile = (f: File) =>
  new Promise<string>((resolve, reject) => {
    const r = new FileReader();
    r.onload = () => resolve(String(r.result));
    r.onerror = () => reject(new Error("That file couldn’t be read. Choose it again."));
    r.readAsDataURL(f);
  });

function ResultForm({
  t,
  i,
  x,
  onCancel,
}: {
  t: ApiLabTask;
  i: number;
  x: ApiLabTest;
  onCancel: (() => void) | null;
}) {
  const correcting = !!x.result;
  const [value, setValue] = useState("");
  const [flag, setFlag] = useState<ResultFlagValue>("Normal");
  const [comment, setComment] = useState("");
  const [file, setFile] = useState<File | null>(null);
  const [keepFile, setKeepFile] = useState(true);
  const [reason, setReason] = useState("");
  const [errs, setErrs] = useState<Record<string, string>>({});
  const [busy, setBusy] = useState(false);
  // A recorded result opens for correction only on request.
  const [open, setOpen] = useState(!correcting);
  const old = x.result?.file ?? null;

  if (!open)
    return (
      <div>
        <button className="btn btn--ghost btn--sm" type="button" onClick={() => setOpen(true)}>
          <Icon name="edit" className="icon--sm" />
          Correct this result
        </button>
      </div>
    );

  async function submit(e: FormEvent) {
    e.preventDefault();
    const local: Record<string, string> = {};
    if (!value.trim()) local.value = "Enter a result.";
    if (correcting && !reason.trim())
      local.reason = "Give a reason for changing a recorded result.";
    if (file && file.size > MAX_FILE) local.file = "Use a file under 5 MB.";
    if (Object.keys(local).length) return setErrs(local);

    let upload: LabResultBody["file"] = null;
    try {
      upload = file
        ? { name: file.name, dataUrl: await readFile(file) }
        : old && keepFile
          ? { id: old.id }
          : null;
    } catch (er) {
      return setErrs({ file: (er as Error).message });
    }
    setBusy(true);
    const r = await runApi(
      () =>
        labService.saveResult(t.id, i, {
          value: value.trim(),
          flag,
          comment: comment.trim(),
          file: upload,
          ...(correcting ? { reason: reason.trim() } : {}),
        }),
      { invalidate: [queryKeys.labTasks.all], onFieldErrors: setErrs },
    );
    setBusy(false);
    if (r) setTask(r);
  }

  const err = (k: string) => (errs[k] ? <span className="field__error">{errs[k]}</span> : null);

  return (
    <form className="result-form" noValidate onSubmit={submit}>
      <label className="field">
        <span className="field__label">{correcting ? "Corrected result" : "Result"}</span>
        <input
          className="input"
          required
          maxLength={500}
          placeholder={x.unit ? `Value in ${x.unit}` : "e.g. Not seen"}
          value={value}
          aria-invalid={!!errs.value}
          onChange={(e) => setValue(e.target.value)}
        />
        {err("value")}
      </label>
      <label className="field">
        <span className="field__label">Flag</span>
        <Select value={flag} onChange={(v) => setFlag(v as ResultFlagValue)} options={FLAGS} />
        {flag === "Critical" ? (
          <span className="field__hint">The doctor is told straight away.</span>
        ) : null}
        {err("flag")}
      </label>
      <label className="field">
        <span className="field__label">
          Comment <span className="text-3">(optional)</span>
        </span>
        <input
          className="input"
          maxLength={2000}
          value={comment}
          onChange={(e) => setComment(e.target.value)}
        />
      </label>
      <label className="field">
        <span className="field__label">
          {old ? "Replace file" : "Attach file"}{" "}
          <span className="text-3">(optional, image or PDF up to 5 MB)</span>
        </span>
        <input
          className="input"
          type="file"
          accept="image/*,application/pdf"
          style={{ paddingTop: 9 }}
          aria-invalid={!!errs.file}
          onChange={(e) => setFile(e.target.files?.[0] || null)}
        />
        {old && !file ? (
          <label className="row" style={{ "--gap": "6px", marginTop: 4 } as React.CSSProperties}>
            <input
              type="checkbox"
              className="checkbox"
              checked={keepFile}
              onChange={(e) => setKeepFile(e.target.checked)}
            />
            <span className="text-2" style={{ fontSize: "var(--fs-sm)" }}>
              Keep {old.name}
            </span>
          </label>
        ) : null}
        {err("file")}
      </label>
      {correcting ? (
        <label className="field" style={{ gridColumn: "1/-1" }}>
          <span className="field__label">Why is this being corrected?</span>
          <input
            className="input"
            required
            placeholder="The earlier result stays on record"
            value={reason}
            aria-invalid={!!errs.reason}
            onChange={(e) => setReason(e.target.value)}
          />
          {err("reason")}
        </label>
      ) : null}
      <div className="row" style={{ "--gap": "8px", gridColumn: "1/-1" } as React.CSSProperties}>
        <button className="btn btn--primary btn--sm" type="submit" disabled={busy}>
          {busy ? "Saving…" : correcting ? "Save correction" : "Save result"}
        </button>
        {onCancel ? (
          <button className="btn btn--ghost btn--sm" type="button" onClick={onCancel}>
            Can’t do this test
          </button>
        ) : null}
        {correcting ? (
          <button className="btn btn--ghost btn--sm" type="button" onClick={() => setOpen(false)}>
            Cancel
          </button>
        ) : null}
      </div>
    </form>
  );
}
