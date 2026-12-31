"use client";

/**
 * Pharmacy against the real API (contract §7): the task list, one prescription (bill
 * quantity, substitutions, dispensing, cancelling) and the drug inventory.
 *
 * The server decides what the caller may do on a prescription (`can` on the task), so
 * the buttons here follow those flags rather than re-deriving the rules.
 *
 * The server notifies the doctor of a substitution (§14); the notification links here,
 * and `can.decide` shows them the Approve / Reject buttons.
 *
 * Author: Adedara Samuel
 */
import Link from "next/link";
import { type FormEvent, useState } from "react";

import { payBill } from "@/components/tm/api-payment";
import { MONEY_KEYS } from "@/components/tm/api-payment";
import { type Column, DataTable, usePaging } from "@/components/tm/data-table";
import { DatePicker, Select } from "@/components/tm/fields";
import { Avatar, Badge, EmptyState, Icon, PatientCell } from "@/components/tm/icon";
import { PageSkeleton } from "@/components/tm/loading";
import { LoadError } from "@/components/tm/load-error";
import { ask, MenuWrap, Modal, ModalHead, openDialog, toast } from "@/components/tm/overlay";
import { Screen } from "@/components/tm/screen";
import { routes } from "@/config/routes";
import {
  PICKER_DRUGS,
  useDrugs,
  useDrugSummary,
  usePharmacyCounts,
  usePharmacyTask,
  usePharmacyTasks,
} from "@/hooks/queries/use-clinical";
import { useBill } from "@/hooks/queries/use-patients";
import { useDebounced } from "@/hooks/use-debounced";
import { ApiError } from "@/lib/api/api-error";
import { runApi } from "@/lib/api/run";
import { getQueryClient } from "@/lib/query/query-client";
import { queryKeys } from "@/lib/query/query-keys";
import * as C from "@/lib/tm/core";
import { cx } from "@/lib/tm/cx";
import { ago, date, dateTime, money } from "@/lib/tm/format";
import { go } from "@/lib/tm/go";
import { useSticky } from "@/lib/tm/use-sticky";
import { pharmacyService } from "@/services/pharmacy.service";
import type {
  ApiDrug,
  ApiPharmacyTask,
  DrugBody,
  PharmacyTaskRow,
  PharmacyView,
} from "@/types/api-models";
import type { StockStatus } from "@/types/domain";

import { PageHeader, Panel, Tabs } from "./common";

/** A change to a prescription can move its bill, the patient's balance and the stock. */
const TASK_KEYS = [...MONEY_KEYS, queryKeys.drugs.all];
const DRUG_KEYS = [queryKeys.drugs.all];

const setTask = (t: ApiPharmacyTask) =>
  getQueryClient().setQueryData(queryKeys.pharmacyTasks.detail(t.id), t);

/* ------------------------------------------------------------------ */
/* Tasks                                                               */
/* ------------------------------------------------------------------ */

export function ApiPharmacyTasksScreen() {
  return (
    <Screen title="Pharmacy · Tasks" perm={["pharmacy", 1]}>
      <Tasks />
    </Screen>
  );
}

type PTab = "open" | "history";
const CHIPS: [PharmacyView, string, "ready" | "pending" | "awaitingDoctor" | "completedToday"][] = [
  ["ready", "Ready to dispense", "ready"],
  ["pending", "Awaiting payment", "pending"],
  ["awaiting-doctor", "Awaiting doctor", "awaitingDoctor"],
  ["completed-today", "Completed today", "completedToday"],
];

function Tasks() {
  const [tab, setTab] = useSticky<PTab>("ph.tab", "open");
  const [chip, setChip] = useSticky<PharmacyView | "">("ph.view", "");
  const [q, setQ] = useSticky("ph.q", "");
  const search = useDebounced(q.trim());
  const view: PharmacyView = tab === "history" ? "history" : chip || "open";
  const paging = usePaging(`${view}|${search}`);
  const list = usePharmacyTasks({
    view,
    q: search || undefined,
    page: paging.apiPage,
    size: paging.size,
  });
  const counts = usePharmacyCounts().data;
  const rows = list.data?.content ?? [];

  const columns: Column<PharmacyTaskRow>[] = [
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
      key: "rx",
      label: "Prescription",
      render: (t) => <span style={{ fontSize: "var(--fs-sm)" }}>{t.drugs.join(", ")}</span>,
    },
    {
      key: "d",
      label: tab === "history" ? "Date" : "Referred",
      className: "nowrap",
      render: (t) => (tab === "history" ? date(t.completedAt || t.createdAt) : ago(t.createdAt)),
    },
    { key: "b", label: "Bill", className: "num nowrap", render: (t) => money(t.billTotal) },
    {
      key: "ps",
      label: "Payment",
      className: "nowrap",
      render: (t) => <Badge status={t.billStatus} />,
    },
    { key: "s", label: "Task", className: "nowrap", render: (t) => <Badge status={t.status} /> },
  ];

  return (
    <>
      <PageHeader
        title="Pharmacy tasks"
        lede="Prescriptions sent from consultations. Drugs are dispensed only after payment."
      >
        <Link className="btn btn--secondary" href={routes.pharmacyInventory}>
          <Icon name="package" className="icon--sm" />
          Inventory
        </Link>
      </PageHeader>
      <div className="mini-chips">
        {CHIPS.map(([v, l, k]) => (
          <button
            key={v}
            type="button"
            className={cx("mini-chip", chip === v && tab === "open" && "is-active")}
            aria-pressed={chip === v && tab === "open"}
            onClick={() => {
              setTab("open");
              setChip(chip === v ? "" : v);
            }}
          >
            <span>{l}</span>
            <b>{counts ? counts[k] : "–"}</b>
          </button>
        ))}
      </div>
      <section className="panel">
        <div className="panel__title-row">
          <Tabs
            tabs={[
              ["open", counts ? `Pending tasks (${counts.open})` : "Pending tasks"],
              ["history", "History"],
            ]}
            value={tab}
            onChange={(t) => {
              setTab(t);
              setChip("");
            }}
          />
          <div className="input-icon" style={{ flex: "0 1 280px", minWidth: 200 }}>
            <Icon name="search" className="icon--sm" />
            <input
              className="input"
              placeholder="Search patient or drug"
              aria-label="Search prescriptions"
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
            empty={{
              title: search
                ? "No match"
                : tab === "history"
                  ? "No history yet"
                  : "No prescriptions waiting",
              text: search ? `No prescription matches “${search}”.` : "",
            }}
            onRowClick={(t) => go(routes.pharmacyTask(t.id))}
            columns={columns}
          />
        </div>
      </section>
    </>
  );
}

/* ------------------------------------------------------------------ */
/* One prescription                                                    */
/* ------------------------------------------------------------------ */

export function ApiPharmacyTaskScreen({ id }: { id: string }) {
  return (
    <Screen title={`Prescription ${id}`} perm={["pharmacy", 1]}>
      <Task id={id} />
    </Screen>
  );
}

/** Run a prescription change, then show the task the server sent back. */
async function change(call: () => ReturnType<typeof pharmacyService.cancel>, success?: string) {
  const r = await runApi(call, { success, invalidate: TASK_KEYS });
  if (r) setTask(r);
  return r;
}

function Task({ id }: { id: string }) {
  const q = usePharmacyTask(id);
  const t = q.data;
  const bill = useBill(t?.billId ?? null);
  const [disp, setDisp] = useState<Record<number, string>>({});
  const [busy, setBusy] = useState(false);

  if (q.isPending) return <PageSkeleton tiles={0} />;
  if (q.error instanceof ApiError && q.error.isNotFound)
    return (
      <div className="card">
        <EmptyState
          icon="pill"
          title="Prescription not found"
          action={
            <Link className="btn btn--primary" href={routes.pharmacy}>
              Back to tasks
            </Link>
          }
        />
      </div>
    );
  if (q.isError || !t) return <LoadError error={q.error} retry={() => q.refetch()} />;

  const p = t.patient;
  const can = t.can;
  const defQty = (i: number) => {
    const it = t.items[i];
    return Math.max(0, Math.min(it.billQty - it.dispensed, it.stock));
  };

  async function adjust(i: number) {
    const it = t!.items[i];
    const min = it.dispensed;
    const options = Array.from({ length: it.billQty - min }, (_, k) => it.billQty - k - 1)
      .filter((n) => n >= min)
      .slice(0, 6)
      .map((n) => ({ value: String(n), label: `Bill ${n} (patient has ${it.qty - n})` }));
    if (!options.length) return toast("Nothing left to bill less of.", { tone: "danger" });
    const r = await ask({
      title: `Bill less ${it.name}?`,
      text: `Prescribed ${it.qty}. Bill only what the patient needs from the pharmacy. The prescription stays as written.`,
      label: "Reason",
      placeholder: "e.g. Patient has 10 tablets left from last month",
      confirm: "Update bill",
      options,
      optionsLabel: "Quantity to bill",
    });
    if (r)
      await change(
        () => pharmacyService.setBillQty(t!.id, i, +(r.option || 0), r.text),
        "Bill updated.",
      );
  }

  async function substitute(i: number) {
    const it = t!.items[i];
    setBusy(true);
    let picks: ApiDrug[] = [];
    try {
      const [cur, all] = await Promise.all([
        getQueryClient().fetchQuery({
          queryKey: queryKeys.drugs.detail(it.drugId),
          queryFn: () => pharmacyService.drug(it.drugId),
          staleTime: 60_000,
        }),
        getQueryClient().fetchQuery({
          queryKey: queryKeys.drugs.list(PICKER_DRUGS),
          queryFn: () => pharmacyService.drugs(PICKER_DRUGS),
          staleTime: 60_000,
        }),
      ]);
      picks = all.content.filter((d) => d.id !== it.drugId && d.category === cur.category);
    } catch (e) {
      setBusy(false);
      return toast(ApiError.from(e).message, { tone: "danger" });
    }
    setBusy(false);
    if (!picks.length)
      return toast("No other drug in the same category is in stock to suggest.", {
        tone: "danger",
      });
    const r = await ask({
      title: `Substitute for ${it.name}`,
      text: "The prescribing doctor must approve before it’s billed or dispensed.",
      optionsLabel: "Suggested drug",
      options: picks.map((d) => ({
        value: d.id,
        label: `${d.name} · ${money(d.price)}/${d.unit} · ${d.qty} in stock`,
      })),
      label: "Why",
      placeholder: "e.g. Out of stock",
      confirm: "Send to doctor",
    });
    if (r)
      await change(
        () => pharmacyService.proposeSubstitute(t!.id, i, r.option!, r.text),
        "Sent to the doctor for approval.",
      );
  }

  async function decide(i: number, approve: boolean) {
    setBusy(true);
    await change(
      () => pharmacyService.decideSubstitute(t!.id, i, approve),
      approve ? "Substitution approved. The bill has been updated." : "Substitution rejected.",
    );
    setBusy(false);
  }

  async function dispense() {
    const quantities: Record<number, number> = {};
    t!.items.forEach((it, i) => {
      const n = disp[i] !== undefined ? +disp[i] || 0 : defQty(i);
      if (n > 0) quantities[i] = n;
    });
    if (!Object.keys(quantities).length)
      return toast("Enter a quantity to dispense.", { tone: "danger" });
    setBusy(true);
    const r = await change(() => pharmacyService.dispense(t!.id, quantities), "");
    setBusy(false);
    if (!r) return;
    setDisp({});
    toast(
      r.status === "Completed"
        ? "Dispensed. Prescription complete."
        : "Dispensed. The rest stays open until stock is available.",
    );
  }

  async function cancel() {
    const r = await ask({
      title: "Cancel this prescription?",
      text: t!.bill.net
        ? "It’s been paid, so a refund request goes to Finance."
        : "The unpaid bill will be cancelled.",
      confirm: "Cancel prescription",
      tone: "danger",
      placeholder: "e.g. Patient chose to buy elsewhere",
    });
    // The server's message says whether a refund is now waiting for Finance.
    if (r) await change(() => pharmacyService.cancel(t!.id, r.text));
  }

  const dispRows = t.dispensings
    .flatMap((dd, k) =>
      dd.lines.map((l) => ({ ...l, at: dd.at, by: dd.by, batch: k + 1, key: `${k}-${l.name}` })),
    )
    .sort((a, z) => z.at.localeCompare(a.at));
  const adjustments = bill.data?.adjustments ?? [];
  const payable = bill.data?.can.pay && t.bill.balance > 0;

  return (
    <>
      <Link className="back-link" href={routes.pharmacy}>
        <Icon name="arrow-left" className="icon--sm" />
        Back to tasks
      </Link>
      <section className="panel profile-head profile-head--compact">
        <Avatar person={p} />
        <div className="profile-head__main">
          <div className="row" style={{ "--gap": "10px" } as React.CSSProperties}>
            <h2 className="profile-head__name">
              <Link href={routes.patient(p.id)}>{p.name}</Link>
            </h2>
            <Badge status={t.status} />
          </div>
          <div className="profile-head__meta">
            {t.id} · {p.id} · {p.sex}, {p.age} · Referred by {t.doctor.name} ·{" "}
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
      {t.status === "Pending" ? (
        <div className="callout callout--warning">
          <Icon name="lock" className="icon--sm" />{" "}
          <span>
            Waiting for payment. Review the bill now; you can dispense once it’s fully paid.
          </span>
        </div>
      ) : null}
      {t.status === "Awaiting doctor" ? (
        <div className="callout callout--warning">
          <Icon name="clock" className="icon--sm" />{" "}
          <span>
            A substitution is waiting for {t.doctor.name} to approve. Dispensing is paused until
            then.
          </span>
        </div>
      ) : null}
      {t.cancelled ? (
        <div className="callout callout--danger">
          <Icon name="x-circle" className="icon--sm" />{" "}
          <span>
            Cancelled by {t.cancelled.by.name} · {dateTime(t.cancelled.at)} · {t.cancelled.reason}
          </span>
        </div>
      ) : null}
      <Panel>
        <div className="panel__title-row">
          <div>
            <h3 className="panel__title">Pharmacy bill · {t.billId}</h3>
            <p className="text-2" style={{ fontSize: "var(--fs-sm)", marginTop: 2 }}>
              {money(t.bill.total)} billed · {money(t.bill.net)} paid
              {t.bill.balance ? (
                <>
                  {" "}
                  · Balance <b className="text-danger">{money(t.bill.balance)}</b>
                </>
              ) : null}{" "}
              <Badge status={t.bill.status} />
            </p>
          </div>
          <div className="row" style={{ "--gap": "8px" } as React.CSSProperties}>
            {t.billId && C.can("finance", 1) ? (
              <Link className="btn btn--secondary btn--sm" href={routes.bill(t.billId)}>
                Open bill
              </Link>
            ) : null}
            {payable ? (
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
      <Panel>
        <div className="panel__title-row">
          <h3 className="panel__title">Prescription</h3>
          <span className="text-2" style={{ fontSize: "var(--fs-sm)" }}>
            Changing what’s billed doesn’t change the prescription.
          </span>
        </div>
        <div className="table-wrap" style={{ marginTop: 14 }}>
          <table className="rx-table table">
            <thead>
              <tr>
                <th>Drug</th>
                <th>Instructions</th>
                <th className="num">Prescribed</th>
                <th className="num">Billed</th>
                <th className="num">In stock</th>
                <th className="num">Dispensed</th>
                {can.dispense ? <th className="num">Dispense now</th> : null}
                <th />
              </tr>
            </thead>
            <tbody>
              {t.items.map((it, i) => {
                const left = it.billQty - it.dispensed;
                const waiting = it.sub?.status === "Pending";
                const canLess = can.adjust && it.billQty > it.dispensed;
                const canSub = can.substitute && !waiting;
                return (
                  <tr key={i}>
                    <td>
                      <b style={{ color: "var(--text)" }}>{it.name}</b>
                      {it.sub ? (
                        <div className={`sub-req sub-req--${it.sub.status.toLowerCase()}`}>
                          <Icon name="swap" className="icon--sm" />
                          Substitute: <b>{it.sub.name}</b> · <Badge status={it.sub.status} />
                          <div className="text-3" style={{ fontSize: "var(--fs-xs)" }}>
                            {it.sub.reason} — {it.sub.by.name}
                          </div>
                          {waiting && can.decide ? (
                            <div
                              className="row"
                              style={{ "--gap": "6px", marginTop: 6 } as React.CSSProperties}
                            >
                              <button
                                className="btn btn--primary btn--sm"
                                type="button"
                                disabled={busy}
                                onClick={() => decide(i, true)}
                              >
                                Approve
                              </button>
                              <button
                                className="btn btn--ghost btn--sm"
                                type="button"
                                disabled={busy}
                                onClick={() => decide(i, false)}
                              >
                                Reject
                              </button>
                            </div>
                          ) : null}
                        </div>
                      ) : null}
                    </td>
                    <td style={{ fontSize: "var(--fs-sm)" }}>
                      {it.dose}, {it.freq.toLowerCase()}, {it.duration}
                    </td>
                    <td className="num">{it.qty}</td>
                    <td className="num">
                      {it.billQty !== it.qty ? (
                        <b className="text-warning">{it.billQty}</b>
                      ) : (
                        it.billQty
                      )}
                    </td>
                    <td className="num">
                      <span className={it.stock < left ? "text-danger" : undefined}>
                        {it.stock}
                      </span>{" "}
                      <span className="text-3">{it.unit}</span>
                    </td>
                    <td className="num">
                      {it.dispensed}/{it.billQty}
                    </td>
                    {can.dispense ? (
                      <td className="num">
                        {left > 0 ? (
                          <input
                            className="input input--qty"
                            type="number"
                            min={0}
                            max={Math.min(left, it.stock)}
                            value={disp[i] ?? String(defQty(i))}
                            aria-label={`Dispense ${it.name}`}
                            onChange={(e) => setDisp({ ...disp, [i]: e.target.value })}
                          />
                        ) : (
                          <span className="text-3">Done</span>
                        )}
                      </td>
                    ) : null}
                    <td className="num nowrap">
                      {canLess || canSub ? (
                        <MenuWrap
                          button={<Icon name="edit" className="icon--sm" />}
                          buttonClass="btn btn--ghost btn--sm"
                          ariaLabel={`More for ${it.name}`}
                        >
                          {(close) => (
                            <>
                              {canLess ? (
                                <button
                                  className="menu__item"
                                  type="button"
                                  onClick={() => {
                                    close();
                                    void adjust(i);
                                  }}
                                >
                                  Patient already has some
                                </button>
                              ) : null}
                              {canSub ? (
                                <button
                                  className="menu__item"
                                  type="button"
                                  disabled={busy}
                                  onClick={() => {
                                    close();
                                    void substitute(i);
                                  }}
                                >
                                  Propose a substitute
                                </button>
                              ) : null}
                            </>
                          )}
                        </MenuWrap>
                      ) : null}
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
        {can.dispense ? (
          <div
            className="row"
            style={
              { justifyContent: "flex-end", marginTop: 16, "--gap": "10px" } as React.CSSProperties
            }
          >
            <span className="text-2" style={{ fontSize: "var(--fs-sm)" }}>
              Dispense what’s available now; the rest stays open.
            </span>
            <button className="btn btn--primary" type="button" disabled={busy} onClick={dispense}>
              <Icon name="check" className="icon--sm" />
              {busy ? "Dispensing…" : "Dispense"}
            </button>
          </div>
        ) : null}
      </Panel>
      <Panel>
        <h3 className="panel__title">Dispensing record</h3>
        <div style={{ marginTop: 14 }}>
          <DataTable
            rows={dispRows}
            rowId={(r) => r.key}
            pageSize={10}
            className="table--compact"
            empty={{
              title: "Nothing dispensed yet",
              text: "Each time drugs are handed over, it’s recorded here.",
            }}
            columns={[
              { key: "at", label: "Date", className: "nowrap", render: (r) => dateTime(r.at) },
              {
                key: "n",
                label: "Drug",
                render: (r) => <b style={{ color: "var(--text)", fontWeight: 600 }}>{r.name}</b>,
              },
              { key: "q", label: "Quantity", className: "num nowrap", render: (r) => r.qty },
              {
                key: "by",
                label: "Dispensed by",
                className: "nowrap",
                render: (r) => (
                  <>
                    {r.by.name}
                    <div className="text-3" style={{ fontSize: "var(--fs-xs)" }}>
                      {r.by.role || ""}
                    </div>
                  </>
                ),
              },
              {
                key: "b",
                label: "Handover",
                className: "nowrap",
                render: (r) => <span className="text-3">#{r.batch}</span>,
              },
            ]}
          />
        </div>
      </Panel>
      {bill.data ? (
        <Panel>
          <h3 className="panel__title">Bill changes</h3>
          <div style={{ marginTop: 14 }}>
            <DataTable
              rows={adjustments.slice().reverse()}
              rowId={(a) => a.at + a.line}
              pageSize={10}
              className="table--compact"
              empty={{ title: "No changes to the bill", text: "" }}
              columns={[
                { key: "at", label: "Date", className: "nowrap", render: (a) => dateTime(a.at) },
                { key: "l", label: "Line", render: (a) => a.line },
                {
                  key: "c",
                  label: "Change",
                  className: "nowrap",
                  render: (a) => (
                    <>
                      {a.from != null ? (
                        <>
                          <s className="text-3">{money(a.from)}</s> →{" "}
                        </>
                      ) : null}
                      <b style={{ color: "var(--text)" }}>{money(a.to)}</b>
                    </>
                  ),
                },
                { key: "r", label: "Reason", render: (a) => a.reason },
                { key: "by", label: "By", className: "nowrap", render: (a) => a.by.name },
              ]}
            />
          </div>
        </Panel>
      ) : null}
      {can.cancel ? (
        <div className="row" style={{ justifyContent: "flex-end" }}>
          <button className="btn btn--danger-soft" type="button" onClick={cancel}>
            Cancel prescription
          </button>
        </div>
      ) : null}
    </>
  );
}

/* ------------------------------------------------------------------ */
/* Inventory                                                           */
/* ------------------------------------------------------------------ */

export function ApiInventoryScreen() {
  return (
    <Screen title="Pharmacy · Inventory" perm={["pharmacy", 1]}>
      <Inventory />
    </Screen>
  );
}

const STOCK: StockStatus[] = ["In stock", "Low stock", "Out of stock", "Expiring soon", "Expired"];

function Inventory() {
  const manage = C.can("pharmacy", 3);
  const [q, setQ] = useSticky("inv.q", "");
  const [cat, setCat] = useSticky("inv.cat", "");
  const [st, setSt] = useSticky("inv.st", "");
  const search = useDebounced(q.trim());
  const paging = usePaging(`${search}|${cat}|${st}`);
  const list = useDrugs({
    q: search || undefined,
    category: cat || undefined,
    stock: (st as StockStatus) || undefined,
    page: paging.apiPage,
    size: paging.size,
  });
  const sum = useDrugSummary().data;
  const cats = sum?.categories ?? [];
  const filtered = !!(search || cat || st);

  const chip = (value: string, label: string, count: number | undefined, tone = "") => (
    <button
      className={cx("mini-chip", tone && `mini-chip--${tone}`, st === value && "is-active")}
      type="button"
      aria-pressed={st === value}
      onClick={() => setSt(value)}
    >
      <span>{label}</span>
      <b>{count ?? "–"}</b>
    </button>
  );

  const columns: Column<ApiDrug>[] = [
    {
      key: "n",
      label: "Drug",
      render: (d) => (
        <>
          <b style={{ color: "var(--text)" }}>{d.name}</b>
          <div className="text-3" style={{ fontSize: "var(--fs-xs)" }}>
            {d.id}
          </div>
        </>
      ),
    },
    { key: "c", label: "Category", className: "nowrap", render: (d) => d.category },
    {
      key: "q",
      label: "Quantity",
      className: "num nowrap",
      render: (d) => (
        <>
          <b style={{ color: "var(--text)" }}>{d.qty.toLocaleString()}</b>{" "}
          <span className="text-3">
            {d.unit}
            {d.qty === 1 ? "" : "s"}
          </span>
          <div className="text-3" style={{ fontSize: "var(--fs-xs)" }}>
            Reorder at {d.reorder}
          </div>
        </>
      ),
    },
    { key: "p", label: "Unit price", className: "num nowrap", render: (d) => money(d.price) },
    { key: "e", label: "Expiry", className: "nowrap", render: (d) => date(d.expiry) },
    {
      key: "s",
      label: "Status",
      className: "nowrap",
      render: (d) => <Badge status={d.stockStatus} />,
    },
    {
      key: "x",
      label: "",
      className: "num nowrap",
      render: (d) =>
        manage ? (
          <>
            <button
              className="btn btn--ghost btn--sm"
              type="button"
              onClick={() => restockDialog(d)}
            >
              Receive stock
            </button>
            <button
              className="btn btn--ghost btn--sm"
              type="button"
              aria-label={`Edit ${d.name}`}
              onClick={() => drugDialog(cats, d)}
            >
              <Icon name="edit" className="icon--sm" />
            </button>
          </>
        ) : null,
    },
  ];

  return (
    <>
      <PageHeader
        title="Drug inventory"
        lede="Pharmacy stock and prices. Dispensing takes stock off automatically."
      >
        {manage ? (
          <button className="btn btn--primary" type="button" onClick={() => drugDialog(cats)}>
            <Icon name="plus" className="icon--sm" />
            Add drug
          </button>
        ) : null}
      </PageHeader>
      <div className="mini-chips">
        {chip("", "All drugs", sum?.total)}
        {chip("Low stock", "Low stock", sum?.lowStock, "warning")}
        {chip("Out of stock", "Out of stock", sum?.outOfStock, "danger")}
        {chip("Expiring soon", "Expire within 90 days", sum?.expiringSoon, "warning")}
        {chip("Expired", "Expired", sum?.expired, "danger")}
        <div className="mini-chip">
          <span>Stock value</span>
          <b>{sum ? money(sum.stockValue) : "…"}</b>
        </div>
      </div>
      <section className="panel">
        <div className="table-toolbar__filters">
          <div className="input-icon" style={{ flex: "0 1 300px", minWidth: 200 }}>
            <Icon name="search" className="icon--sm" />
            <input
              className="input"
              placeholder="Search drug name"
              aria-label="Search drugs"
              value={q}
              onChange={(e) => setQ(e.target.value)}
            />
          </div>
          <Select
            style={{ width: "auto" }}
            aria-label="Category"
            value={cat}
            onChange={setCat}
            options={[{ value: "", label: "All categories" }, ...cats]}
          />
          <Select
            style={{ width: "auto" }}
            aria-label="Stock status"
            value={st}
            onChange={setSt}
            options={[{ value: "", label: "All stock statuses" }, ...STOCK]}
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
            pageSizes={[10, 25, 50]}
            empty={
              filtered
                ? { title: "No drugs match", text: "Try another search or filter." }
                : {
                    title: "No drugs yet",
                    text: manage ? "Add the drugs your pharmacy stocks." : "",
                  }
            }
            columns={columns}
          />
        </div>
      </section>
    </>
  );
}

const UNITS = [
  "tablet",
  "capsule",
  "bottle",
  "vial",
  "sachet",
  "pack",
  "inhaler",
  "tube",
  "ampoule",
];

function drugDialog(cats: string[], d?: ApiDrug) {
  return openDialog((done) => <DrugDialog cats={cats} d={d} done={() => done(undefined)} />);
}

type DrugForm = Record<
  "name" | "category" | "unit" | "price" | "qty" | "reorder" | "expiry",
  string
>;

function DrugDialog({ cats, d, done }: { cats: string[]; d?: ApiDrug; done: () => void }) {
  const [v, setV] = useState<DrugForm>({
    name: d?.name || "",
    category: d?.category || "",
    unit: d?.unit || "tablet",
    price: d ? String(d.price) : "",
    qty: d ? String(d.qty) : "",
    reorder: d ? String(d.reorder) : "",
    expiry: d?.expiry || "",
  });
  const [errs, setErrs] = useState<Partial<DrugForm>>({});
  const [busy, setBusy] = useState(false);
  const set = (k: keyof DrugForm) => (e: React.ChangeEvent<HTMLInputElement>) =>
    setV({ ...v, [k]: e.target.value });
  const err = (k: keyof DrugForm) =>
    errs[k] ? <span className="field__error">{errs[k]}</span> : null;

  async function submit(e: FormEvent) {
    e.preventDefault();
    const body: DrugBody = {
      name: v.name.trim(),
      category: v.category.trim(),
      unit: v.unit,
      price: +v.price,
      reorder: +v.reorder,
      expiry: v.expiry,
      ...(d ? {} : { qty: +v.qty || 0 }),
    };
    setBusy(true);
    const r = await runApi(() => pharmacyService.saveDrug(body, d?.id), {
      success: d ? "Drug updated." : "Drug added.",
      invalidate: DRUG_KEYS,
      onFieldErrors: (f) => setErrs(f as Partial<DrugForm>),
      onError: (x) =>
        x.status === 409 ? setErrs({ name: x.message }) : toast(x.message, { tone: "danger" }),
    });
    setBusy(false);
    if (r) done();
  }

  return (
    <Modal className="modal modal--md" onClose={done}>
      <form noValidate style={{ display: "contents" }} onSubmit={submit}>
        <ModalHead
          title={d ? `Edit ${d.name}` : "Add a drug"}
          sub={
            d
              ? "Price changes apply to new prescriptions only."
              : "Set the price here; it’s used when doctors prescribe."
          }
          onClose={done}
        />
        <div className="modal__body form-grid form-grid--2">
          <label className="field" style={{ gridColumn: "1/-1" }}>
            <span className="field__label">Drug name and strength</span>
            <input
              className="input"
              required
              value={v.name}
              placeholder="e.g. Amoxicillin 500mg"
              aria-invalid={!!errs.name}
              onChange={set("name")}
            />
            {err("name")}
          </label>
          <label className="field">
            <span className="field__label">Category</span>
            <input
              className="input"
              required
              list="api-cats"
              value={v.category}
              aria-invalid={!!errs.category}
              onChange={set("category")}
            />
            <datalist id="api-cats">
              {cats.map((c) => (
                <option key={c} value={c} />
              ))}
            </datalist>
            {err("category")}
          </label>
          <label className="field">
            <span className="field__label">Unit</span>
            <Select value={v.unit} onChange={(x) => setV({ ...v, unit: x })} options={UNITS} />
            {err("unit")}
          </label>
          <label className="field">
            <span className="field__label">Unit price</span>
            <div className="input-icon">
              <span className="input-prefix">₦</span>
              <input
                className="input"
                type="number"
                min={1}
                required
                value={v.price}
                style={{ paddingLeft: 34 }}
                aria-invalid={!!errs.price}
                onChange={set("price")}
              />
            </div>
            {err("price")}
          </label>
          <label className="field">
            <span className="field__label">Quantity in stock</span>
            <input
              className="input"
              type="number"
              min={0}
              value={v.qty}
              readOnly={!!d}
              title={d ? "Use Receive stock to add more" : undefined}
              aria-invalid={!!errs.qty}
              onChange={set("qty")}
            />
            {d ? <span className="field__hint">Use Receive stock to add more.</span> : err("qty")}
          </label>
          <label className="field">
            <span className="field__label">Reorder level</span>
            <input
              className="input"
              type="number"
              min={0}
              required
              value={v.reorder}
              aria-invalid={!!errs.reorder}
              onChange={set("reorder")}
            />
            {errs.reorder ? (
              err("reorder")
            ) : (
              <span className="field__hint">The stock is flagged at or below this.</span>
            )}
          </label>
          <label className="field">
            <span className="field__label">Expiry date</span>
            <DatePicker
              value={v.expiry}
              min={C.day()}
              onChange={(x) => setV({ ...v, expiry: x })}
            />
            {err("expiry")}
          </label>
        </div>
        <div className="modal__foot">
          <button className="btn btn--secondary" type="button" onClick={done}>
            Cancel
          </button>
          <button className="btn btn--primary" type="submit" disabled={busy}>
            {busy ? "Saving…" : d ? "Save changes" : "Add drug"}
          </button>
        </div>
      </form>
    </Modal>
  );
}

function restockDialog(d: ApiDrug) {
  return openDialog((done) => <RestockDialog d={d} done={() => done(undefined)} />);
}

function RestockDialog({ d, done }: { d: ApiDrug; done: () => void }) {
  const [qty, setQty] = useState("");
  const [expiry, setExpiry] = useState("");
  const [batch, setBatch] = useState("");
  const [errs, setErrs] = useState<Record<string, string>>({});
  const [busy, setBusy] = useState(false);

  async function submit(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    const r = await runApi(
      () => pharmacyService.restock(d.id, +qty || 0, expiry, batch.trim() || undefined),
      {
        success: `${qty} added to stock.`,
        invalidate: DRUG_KEYS,
        onFieldErrors: setErrs,
      },
    );
    setBusy(false);
    if (r) done();
  }

  return (
    <Modal className="modal modal--sm" onClose={done}>
      <form noValidate style={{ display: "contents" }} onSubmit={submit}>
        <ModalHead
          title={`Receive ${d.name}`}
          sub={`${d.qty} ${d.unit}s in stock now.`}
          onClose={done}
        />
        <div className="modal__body form-grid">
          <label className="field">
            <span className="field__label">Quantity received</span>
            <input
              className="input"
              type="number"
              min={1}
              required
              value={qty}
              aria-invalid={!!errs.qty}
              onChange={(e) => setQty(e.target.value)}
            />
            {errs.qty ? <span className="field__error">{errs.qty}</span> : null}
          </label>
          <label className="field">
            <span className="field__label">Expiry of this batch</span>
            <DatePicker value={expiry} min={C.day()} onChange={setExpiry} />
            {errs.expiry ? <span className="field__error">{errs.expiry}</span> : null}
          </label>
          <label className="field">
            <span className="field__label">
              Batch number <span className="text-3">(optional)</span>
            </span>
            <input
              className="input"
              value={batch}
              placeholder="e.g. AMX-2412-B"
              onChange={(e) => setBatch(e.target.value)}
            />
          </label>
        </div>
        <div className="modal__foot">
          <button className="btn btn--secondary" type="button" onClick={done}>
            Cancel
          </button>
          <button className="btn btn--primary" type="submit" disabled={busy}>
            {busy ? "Adding…" : "Add to stock"}
          </button>
        </div>
      </form>
    </Modal>
  );
}
