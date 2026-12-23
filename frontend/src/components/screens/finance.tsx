"use client";

/**
 * Finance: overview (KPIs, collected over time, revenue by service), the
 * Bills / Transactions register with CSV export, and a single bill (refunds,
 * cancellation, payments taken against it).
 *
 * Rules (docs/business-rules.md):
 * - A transaction is money actually received or refunded; a bill is what was charged.
 * - Refunds are requested by finance staff (level 2) and approved by a finance manager (level 3).
 * - Only an unpaid bill can be cancelled.
 *
 * Author: Adedara Samuel
 */
import Link from "next/link";

import { AreaChart, Donut, type Period, timeSeries } from "@/components/tm/charts";
import { DataTable } from "@/components/tm/data-table";
import { DatePicker, Select } from "@/components/tm/fields";
import { Badge, EmptyState, Icon } from "@/components/tm/icon";
import { ask, toast } from "@/components/tm/overlay";
import { openPay } from "@/components/tm/payment";
import { ComingSoon, Screen } from "@/components/tm/screen";
import { isApiMode } from "@/config/data-source";
import { routes } from "@/config/routes";
import * as C from "@/lib/tm/core";
import { cx } from "@/lib/tm/cx";
import { csv, date, dateTime, download, money, plural, time } from "@/lib/tm/format";
import { go } from "@/lib/tm/go";
import { useSticky } from "@/lib/tm/use-sticky";
import { act, useTM } from "@/lib/tm/use-tm";
import type { Bill, Transaction } from "@/types/domain";

import { billColumns, PageHeader, Panel, Tabs, txColumns } from "./common";
import { ApiBillScreen, ApiTransactionsScreen } from "./finance-api";

/* ------------------------------------------------------------------ */
/* Period filter (shared by overview, bills and transactions)          */
/* ------------------------------------------------------------------ */

export type Preset = "today" | "week" | "month" | "year" | "custom";
export interface Fin {
  preset: Preset;
  from: string;
  to: string;
}
const PRESETS: [Preset, string][] = [
  ["today", "Today"],
  ["week", "This week"],
  ["month", "This month"],
  ["year", "This year"],
  ["custom", "Custom"],
];

export function range(f: Fin) {
  const n = C.now();
  const y = n.getFullYear();
  const m = n.getMonth();
  const d = (x: Date) => C.day(x);
  if (f.preset === "today") return { from: d(n), to: d(n) };
  if (f.preset === "week") {
    const s = new Date(n);
    s.setDate(s.getDate() - ((s.getDay() + 6) % 7));
    return { from: d(s), to: d(n) };
  }
  if (f.preset === "month") return { from: d(new Date(y, m, 1)), to: d(n) };
  if (f.preset === "year") return { from: d(new Date(y, 0, 1)), to: d(n) };
  return { from: f.from || d(new Date(y, m, 1)), to: f.to || d(n) };
}
const inR = (at: string, r: { from: string; to: string }) => {
  const x = C.day(at);
  return x >= r.from && x <= r.to;
};
export const useFin = () => useSticky<Fin>("fin", { preset: "month", from: "", to: "" });

function CustomDates({ f, set }: { f: Fin; set: (f: Fin) => void }) {
  if (f.preset !== "custom") return null;
  const r = range(f);
  return (
    <>
      <DatePicker
        className="input--date"
        aria-label="From"
        value={r.from}
        max={r.to}
        onChange={(v) => set({ ...f, from: v })}
      />
      <DatePicker
        className="input--date"
        aria-label="To"
        value={r.to}
        min={r.from}
        onChange={(v) => set({ ...f, to: v })}
      />
    </>
  );
}

function PresetBar({ f, set }: { f: Fin; set: (f: Fin) => void }) {
  return (
    <div className="filter-chips" style={{ marginTop: 0 }}>
      {PRESETS.map(([k, l]) => (
        <button
          key={k}
          type="button"
          className="filter-chip"
          aria-pressed={f.preset === k}
          onClick={() => set({ ...f, preset: k })}
        >
          {l}
        </button>
      ))}
      <CustomDates f={f} set={set} />
    </div>
  );
}

/** Compact period picker for table toolbars. */
export function PeriodSelect({ f, set }: { f: Fin; set: (f: Fin) => void }) {
  return (
    <>
      <Select
        className="fin-bar__period"
        aria-label="Period"
        value={f.preset}
        onChange={(v) => set({ ...f, preset: v as Preset })}
        options={PRESETS.map(([k, l]) => ({
          value: k,
          label: k === "custom" ? "Custom dates" : l,
        }))}
      />
      <CustomDates f={f} set={set} />
    </>
  );
}

function exportCsv(name: string, rows: unknown[][]) {
  if (download(name, csv.stringify(rows))) toast("Exported.");
}

function RefundCallout() {
  const reqs = C.byHosp(C.getState().bills).filter(
    (b) => b.refund && b.refund.status === "Requested",
  );
  if (!reqs.length || !C.can("finance", 3)) return null;
  return (
    <div className="callout callout--warning">
      <Icon name="alert" className="icon--sm" />{" "}
      <span>
        {plural(reqs.length, "refund request")} waiting for your approval:{" "}
        {reqs.map((b, i) => (
          <span key={b.id}>
            {i ? ", " : ""}
            <Link href={routes.bill(b.id)}>{b.id}</Link>
          </span>
        ))}
      </span>
    </div>
  );
}

export const SERVICES: [Bill["service"], string][] = [
  ["Registration", "--series-1"],
  ["Consultation", "--series-2"],
  ["Pharmacy", "--series-3"],
  ["Laboratory", "--series-4"],
];

/* ------------------------------------------------------------------ */
/* Overview                                                            */
/* ------------------------------------------------------------------ */

export function FinanceScreen() {
  useTM();
  // The overview needs GET /finance/summary (contract 10.1, planned).
  if (isApiMode)
    return (
      <Screen title="Finance" perm={["finance", 1]}>
        <ComingSoon title="Finance overview" />
      </Screen>
    );
  return (
    <Screen title="Finance" perm={["finance", 1]}>
      <PageHeader
        title="Finance overview"
        lede="Money received and refunded, and what patients still owe."
      >
        <Link className="btn btn--secondary" href={routes.financeTransactions}>
          <Icon name="receipt" className="icon--sm" />
          All transactions
        </Link>
      </PageHeader>
      <RefundCallout />
      <Overview />
    </Screen>
  );
}

const net = (t: Transaction) => (t.type === "Refund" ? -t.amount : t.amount);

function Kpi({
  label,
  value,
  sub,
}: {
  label: React.ReactNode;
  value: React.ReactNode;
  sub: React.ReactNode;
}) {
  return (
    <div className="kpi">
      <div className="kpi__label">{label}</div>
      <div className="kpi__value">{value}</div>
      <div className="kpi__sub">{sub}</div>
    </div>
  );
}

function Overview() {
  const [f, setF] = useFin();
  const [kind, setKind] = useSticky<Period>("fin.chart", "monthly");
  const r = range(f);
  const all = C.byHosp(C.getState().transactions).filter((t) => t.status === "Successful");
  const tx = all.filter((t) => inR(t.at, r));
  const pays = tx.filter((t) => t.type === "Payment");
  const refunds = tx.filter((t) => t.type === "Refund");
  const collected = C.sum(pays, (t) => t.amount);
  const online = C.sum(
    pays.filter((t) => t.method === "Online"),
    (t) => t.amount,
  );
  const open = C.byHosp(C.getState().bills).filter((b) => !b.cancelled);
  const owed = C.sum(open, (b) => C.totals(b).balance);
  const sr = timeSeries(kind, all, (t) => t.at, net);

  return (
    <div className="stack" style={{ "--gap": "20px" } as React.CSSProperties}>
      <section className="panel">
        <PresetBar f={f} set={setF} />
        <p className="text-3" style={{ fontSize: "var(--fs-sm)", marginTop: 10 }}>
          {date(r.from)} – {date(r.to)}
        </p>
      </section>
      <div className="kpis kpis--5">
        <Kpi
          label="Total collected"
          value={money(collected)}
          sub={plural(pays.length, "payment")}
        />
        <Kpi
          label="Online payments"
          value={money(online)}
          sub={`${collected ? Math.round((online / collected) * 100) : 0}% of collected`}
        />
        <Kpi
          label="Offline payments"
          value={money(collected - online)}
          sub="Cash, transfer and POS"
        />
        <Kpi
          label="Refunded"
          value={money(C.sum(refunds, (t) => t.amount))}
          sub={plural(refunds.length, "refund")}
        />
        <Kpi
          label={
            <>
              Outstanding <span className="tag-today">Today</span>
            </>
          }
          value={<span className={owed ? "text-danger" : undefined}>{money(owed)}</span>}
          sub={`${plural(open.filter((b) => C.totals(b).balance > 0).length, "bill")} not fully paid`}
        />
      </div>
      <div className="chart-cols">
        <Panel>
          <div className="chart-head">
            <div>
              <h3 className="panel__title">Money collected</h3>
              <p className="text-2" style={{ fontSize: "var(--fs-sm)", marginTop: 2 }}>
                All services, after refunds
              </p>
            </div>
            <div className="segmented" role="radiogroup" aria-label="Period">
              {(
                [
                  ["daily", "Daily"],
                  ["weekly", "Weekly"],
                  ["monthly", "Monthly"],
                ] as [Period, string][]
              ).map(([k, l]) => (
                <span key={k} style={{ display: "contents" }}>
                  <input
                    type="radio"
                    name="fch"
                    id={`fch-${k}`}
                    value={k}
                    checked={kind === k}
                    onChange={() => setKind(k)}
                  />
                  <label htmlFor={`fch-${k}`}>{l}</label>
                </span>
              ))}
            </div>
          </div>
          <AreaChart
            className="chart--sm"
            labels={sr.labels}
            tipFormat={(l) => sr.tips[sr.labels.indexOf(l)] || l}
            ariaLabel="Money collected over time"
            series={[{ key: "c", name: "Collected", color: "--series-1", values: sr.values }]}
          />
        </Panel>
        <Panel>
          <div className="chart-head">
            <div>
              <h3 className="panel__title">Revenue by service</h3>
              <p className="text-2" style={{ fontSize: "var(--fs-sm)", marginTop: 2 }}>
                {date(r.from)} – {date(r.to)}, after refunds
              </p>
            </div>
          </div>
          <Donut
            centerLabel="Collected"
            items={SERVICES.map(([sv, color]) => ({
              label: sv,
              color,
              value: Math.max(
                0,
                C.sum(
                  tx.filter((t) => t.service === sv),
                  net,
                ),
              ),
            })).sort((a, b) => b.value - a.value)}
          />
        </Panel>
      </div>
      <Panel>
        <div className="panel__title-row">
          <h3 className="panel__title">Recent financial activity</h3>
          <Link
            className="link-cta"
            href={routes.financeTransactions}
            style={{ fontSize: "var(--fs-sm)" }}
          >
            All transactions <Icon name="arrow-right" className="icon--sm" />
          </Link>
        </div>
        <div style={{ marginTop: 14 }}>
          <DataTable
            rows={tx
              .slice()
              .sort((a, b) => b.at.localeCompare(a.at))
              .slice(0, 8)}
            pageSize={8}
            className="table--compact"
            empty={{ title: "No transactions in this period", text: "" }}
            columns={[
              {
                key: "id",
                label: "Transaction",
                className: "nowrap",
                render: (t) => (
                  <>
                    <b style={{ color: "var(--text)" }}>{t.id}</b>
                    {t.type === "Refund" ? (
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
                label: "Bill",
                className: "nowrap",
                render: (t) => <Link href={routes.bill(t.billId)}>{t.billId}</Link>,
              },
              {
                key: "p",
                label: "Patient",
                className: "nowrap",
                render: (t) => C.patient(t.patientId).name,
              },
              { key: "s", label: "Service", className: "nowrap", render: (t) => t.service },
              { key: "m", label: "Method", className: "nowrap", render: (t) => t.method },
              {
                key: "a",
                label: "Amount",
                className: "num nowrap",
                render: (t) => (
                  <b style={{ color: "var(--text)" }}>
                    {t.type === "Refund" ? "−" : ""}
                    {money(t.amount)}
                  </b>
                ),
              },
              { key: "d", label: "Date", className: "nowrap", render: (t) => dateTime(t.at) },
            ]}
          />
        </div>
      </Panel>
    </div>
  );
}

/* ------------------------------------------------------------------ */
/* Bills / Transactions register                                       */
/* ------------------------------------------------------------------ */

export function TransactionsScreen() {
  return isApiMode ? <ApiTransactionsScreen /> : <DemoTransactionsScreen />;
}

function DemoTransactionsScreen() {
  useTM();
  const [tab, setTab] = useSticky<"bills" | "tx">("fin.tab", "bills");
  return (
    <Screen title="Transactions" perm={["finance", 1]}>
      <PageHeader
        title="Transactions"
        lede="Transactions are money actually received or refunded. Bills show what each patient was charged and still owes."
      />
      <RefundCallout />
      <Tabs
        tabs={[
          ["bills", "Bills"],
          ["tx", "Transactions"],
        ]}
        value={tab}
        onChange={setTab}
      />
      {tab === "bills" ? <BillsTab /> : <TxTab />}
    </Screen>
  );
}

export const SVC_NAMES = SERVICES.map(([s]) => s);
export const BILL_STATUSES = [
  "Fully Paid",
  "Partially Paid",
  "Unpaid",
  "Failed",
  "Cancelled",
  "Refunded",
  "Refund requested",
];

export function ExportButton({ onClick }: { onClick: () => void }) {
  return (
    <button className="btn btn--secondary fin-bar__export" type="button" onClick={onClick}>
      <Icon name="download" className="icon--sm" />
      Export
    </button>
  );
}

function BillsTab() {
  const [f, setF] = useFin();
  const [b, setB] = useSticky("fin.bills", { q: "", svc: "", st: "" });
  const r = range(f);
  const q = b.q.toLowerCase();
  const rows = C.byHosp(C.getState().bills).filter(
    (x) =>
      inR(x.createdAt, r) &&
      (!b.svc || x.service === b.svc) &&
      (!b.st ||
        (b.st === "Refund requested"
          ? x.refund && x.refund.status === "Requested"
          : C.totals(x).status === b.st)) &&
      (!q || (x.id + C.patient(x.patientId).name + x.patientId).toLowerCase().includes(q)),
  );
  const columns = billColumns(false)
    .filter((c) => c.key !== "d")
    .map((c) =>
      c.key === "id"
        ? {
            ...c,
            render: (x: Bill) => (
              <>
                <b style={{ color: "var(--text)" }}>{x.id}</b>
                <div className="text-3" style={{ fontSize: "var(--fs-xs)" }}>
                  {date(x.createdAt)}
                </div>
              </>
            ),
          }
        : c.key === "p"
          ? { ...c, className: "nowrap" }
          : c,
    );

  return (
    <Panel>
      <div className="fin-bar">
        <PeriodSelect f={f} set={setF} />
        <div className="input-icon fin-bar__search">
          <Icon name="search" className="icon--sm" />
          <input
            className="input"
            placeholder="Bill ref, patient or ID"
            value={b.q}
            onChange={(e) => setB({ ...b, q: e.target.value })}
          />
        </div>
        <Select
          style={{ width: "auto" }}
          aria-label="Service"
          value={b.svc}
          onChange={(v) => setB({ ...b, svc: v })}
          options={[{ value: "", label: "All services" }, ...SVC_NAMES]}
        />
        <Select
          style={{ width: "auto" }}
          aria-label="Status"
          value={b.st}
          onChange={(v) => setB({ ...b, st: v })}
          options={[{ value: "", label: "All statuses" }, ...BILL_STATUSES]}
        />
        <ExportButton
          onClick={() =>
            exportCsv(`bills-${r.from}-to-${r.to}.csv`, [
              [
                "Bill reference",
                "Patient",
                "Patient ID",
                "Service",
                "Amount billed",
                "Amount paid",
                "Balance",
                "Status",
                "Date created",
              ],
              ...rows.map((x) => {
                const t = C.totals(x);
                return [
                  x.id,
                  C.patient(x.patientId).name,
                  x.patientId,
                  x.service,
                  t.total,
                  t.net,
                  t.balance,
                  t.status,
                  C.day(x.createdAt),
                ];
              }),
            ])
          }
        />
      </div>
      <div style={{ marginTop: 14 }}>
        <DataTable
          rows={rows}
          resetKey={JSON.stringify([f, b])}
          pageSize={10}
          pageSizes={[10, 25, 50]}
          className="table--clickable"
          empty={{ title: "No bills match", text: "" }}
          onRowClick={(x) => go(routes.bill(x.id))}
          columns={columns}
        />
      </div>
    </Panel>
  );
}

function TxTab() {
  const [f, setF] = useFin();
  const [x, setX] = useSticky("fin.tx", { q: "", m: "", svc: "", st: "" });
  const r = range(f);
  const q = x.q.toLowerCase();
  const rows = C.byHosp(C.getState().transactions).filter(
    (t) =>
      inR(t.at, r) &&
      (!x.m || t.method === x.m) &&
      (!x.svc || t.service === x.svc) &&
      (!x.st || t.type === x.st) &&
      (!q ||
        (t.id + t.billId + t.reference + C.patient(t.patientId).name).toLowerCase().includes(q)),
  );
  const columns = txColumns(false)
    .filter((c) => c.key !== "st")
    .map((c) =>
      c.key === "p"
        ? { ...c, className: "nowrap" }
        : c.key === "d"
          ? {
              ...c,
              render: (t: Transaction) => (
                <>
                  {date(t.at)}
                  <div className="text-3" style={{ fontSize: "var(--fs-xs)" }}>
                    {time(t.at)}
                  </div>
                </>
              ),
            }
          : c,
    );
  const sel = (k: keyof typeof x, all: string, opts: string[]) => (
    <Select
      style={{ width: "auto" }}
      aria-label={all}
      value={x[k]}
      onChange={(v) => setX({ ...x, [k]: v })}
      options={[{ value: "", label: all }, ...opts]}
    />
  );

  return (
    <Panel>
      <div className="fin-bar">
        <PeriodSelect f={f} set={setF} />
        <div className="input-icon fin-bar__search">
          <Icon name="search" className="icon--sm" />
          <input
            className="input"
            placeholder="Reference or patient"
            value={x.q}
            onChange={(e) => setX({ ...x, q: e.target.value })}
          />
        </div>
        {sel("m", "All methods", C.METHODS)}
        {sel("svc", "All services", SVC_NAMES)}
        {sel("st", "All types", ["Payment", "Refund"])}
        <ExportButton
          onClick={() =>
            exportCsv(`transactions-${r.from}-to-${r.to}.csv`, [
              [
                "Transaction reference",
                "Type",
                "Bill reference",
                "Patient",
                "Service",
                "Amount",
                "Method",
                "Payment reference",
                "Status",
                "Date",
                "Recorded by",
              ],
              ...rows.map((t) => [
                t.id,
                t.type,
                t.billId,
                C.patient(t.patientId).name,
                t.service,
                t.type === "Refund" ? -t.amount : t.amount,
                t.method,
                t.reference,
                t.status,
                dateTime(t.at),
                t.recordedBy.name,
              ]),
            ])
          }
        />
      </div>
      <div style={{ marginTop: 14 }}>
        <DataTable
          rows={rows}
          resetKey={JSON.stringify([f, x])}
          pageSize={10}
          pageSizes={[10, 25, 50]}
          empty={{ title: "No transactions match", text: "" }}
          columns={columns}
        />
      </div>
    </Panel>
  );
}

/* ------------------------------------------------------------------ */
/* One bill                                                            */
/* ------------------------------------------------------------------ */

export function BillScreen({ id }: { id: string }) {
  useTM();
  if (isApiMode) return <ApiBillScreen id={id} />;
  return (
    <Screen title={`Bill ${id}`}>
      <BillPage id={id} />
    </Screen>
  );
}

function BillPage({ id }: { id: string }) {
  const b = C.bill(id);
  if (!b || b.hospitalId !== C.hospitalId())
    return (
      <div className="card">
        <div className="empty-state">
          <h2>Bill not found</h2>
          <Link className="btn btn--primary" href={routes.finance}>
            Back
          </Link>
        </div>
      </div>
    );
  if (!C.can("finance") && !C.can("patients", 2) && !C.can("pharmacy") && !C.can("laboratory"))
    return (
      <div className="card">
        <EmptyState title="You don’t have access to bills" />
      </div>
    );
  const t = C.totals(b);
  const p = C.patient(b.patientId);
  const tx = C.txFor(b.id);
  const src = {
    patient: routes.patient(b.ref.id),
    consultation: routes.consult(b.ref.id),
    pharmacy: routes.pharmacyTask(b.ref.id),
    lab: routes.labTask(b.ref.id),
  }[b.ref.type];
  const back = C.can("finance") ? routes.financeTransactions : routes.patient(p.id);
  const refund = b.refund;

  async function requestRefund() {
    const r = await ask({
      title: "Request a refund",
      text: `Up to ${money(t.net)} can be refunded. A finance manager approves it.`,
      label: "Reason",
      confirm: "Send for approval",
      optionsLabel: "Amount",
      options: [
        { value: String(t.net), label: `Full amount paid (${money(t.net)})` },
        ...b!.lines
          .filter((l) => l.amount && l.amount < t.net)
          .map((l) => ({ value: String(l.amount), label: `${l.desc} (${money(l.amount)})` })),
      ],
    });
    if (r)
      act(() => C.requestRefund(b!.id, +(r.option || t.net), r.text), "Refund sent for approval.");
  }
  async function rejectRefund() {
    const r = await ask({
      title: "Reject this refund?",
      label: "Reason",
      confirm: "Reject",
      tone: "danger",
    });
    if (r) act(() => C.decideRefund(b!.id, false, r.text), "Refund rejected.");
  }
  async function cancelBill() {
    const r = await ask({
      title: `Cancel ${b!.id}?`,
      text: "The patient will no longer owe this amount.",
      confirm: "Cancel bill",
      tone: "danger",
    });
    if (r) act(() => C.cancelBill(b!.id, r.text), "Bill cancelled.");
  }

  return (
    <>
      <Link className="back-link" href={back}>
        <Icon name="arrow-left" className="icon--sm" />
        Back
      </Link>
      <section className="panel">
        <div className="panel__title-row">
          <div>
            <div className="row" style={{ "--gap": "10px" } as React.CSSProperties}>
              <h2 className="profile-head__name">{b.id}</h2>
              <Badge status={t.status} />
              {refund ? (
                <Badge
                  status={`Refund ${refund.status.toLowerCase()}`}
                  tone={
                    refund.status === "Requested"
                      ? "warning"
                      : refund.status === "Approved"
                        ? "info"
                        : "danger"
                  }
                />
              ) : null}
            </div>
            <div className="profile-head__meta">
              {b.service} · <Link href={routes.patient(p.id)}>{p.name}</Link> ({p.id}) · created{" "}
              {dateTime(b.createdAt)} by {b.createdBy.name} · <Link href={src}>View source</Link>
            </div>
          </div>
          <div className="row" style={{ "--gap": "8px" } as React.CSSProperties}>
            {t.balance > 0 && !b.cancelled ? (
              <button className="btn btn--primary" type="button" onClick={() => openPay(b.id)}>
                <Icon name="wallet" className="icon--sm" />
                Take payment
              </button>
            ) : null}
            {C.can("finance", 2) && t.net > 0 && !(refund && refund.status === "Requested") ? (
              <button className="btn btn--secondary" type="button" onClick={requestRefund}>
                Request refund
              </button>
            ) : null}
            {C.can("finance", 3) && t.net === 0 && !b.cancelled ? (
              <button className="btn btn--danger-soft" type="button" onClick={cancelBill}>
                Cancel bill
              </button>
            ) : null}
          </div>
        </div>
        <div className="table-wrap" style={{ marginTop: 18 }}>
          <table className="table--compact table">
            <thead>
              <tr>
                <th>Item</th>
                <th className="num">Qty</th>
                <th className="num">Unit price</th>
                <th className="num">Amount</th>
              </tr>
            </thead>
            <tbody>
              {b.lines.map((l, i) => (
                <tr key={i} className={l.amount ? undefined : "is-struck"}>
                  <td>{l.desc}</td>
                  <td className="num">{l.qty}</td>
                  <td className="num">{money(l.unit)}</td>
                  <td className="num">
                    <b style={{ color: "var(--text)" }}>{money(l.amount)}</b>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
        <div className="bill-totals">
          <div>
            <span>Total billed</span>
            <b>{money(t.total)}</b>
          </div>
          <div>
            <span>Paid</span>
            <b>{money(t.paid)}</b>
          </div>
          {t.refunded ? (
            <div>
              <span>Refunded</span>
              <b>−{money(t.refunded)}</b>
            </div>
          ) : null}
          <div className="bill-totals__due">
            <span>Balance</span>
            <b className={cx(t.balance && "text-danger")}>{money(t.balance)}</b>
          </div>
          {t.credit ? (
            <div>
              <span>Overpaid</span>
              <b>{money(t.credit)}</b>
            </div>
          ) : null}
        </div>
      </section>
      {refund ? (
        <Panel>
          <h3 className="panel__title">Refund</h3>
          <div className="refund-box">
            <div>
              <b>{money(refund.amount)}</b> requested by {refund.requestedBy.name} ·{" "}
              {dateTime(refund.at)}
              <div className="text-2">{refund.reason}</div>
            </div>
            {refund.status === "Requested" ? (
              C.can("finance", 3) ? (
                <div className="row" style={{ "--gap": "8px" } as React.CSSProperties}>
                  <button className="btn btn--secondary" type="button" onClick={rejectRefund}>
                    Reject
                  </button>
                  <button
                    className="btn btn--primary"
                    type="button"
                    onClick={() =>
                      act(
                        () => C.decideRefund(b.id, true),
                        `Refund of ${money(refund.amount)} approved and recorded.`,
                      )
                    }
                  >
                    Approve refund
                  </button>
                </div>
              ) : (
                <span className="text-2">Waiting for a finance manager to approve.</span>
              )
            ) : (
              <div>
                <Badge status={refund.status} /> by {refund.decidedBy?.name} ·{" "}
                {dateTime(refund.decidedAt!)}
                {refund.note ? ` · ${refund.note}` : ""}
              </div>
            )}
          </div>
        </Panel>
      ) : null}
      {b.cancelled ? (
        <div className="callout callout--danger">
          <Icon name="x-circle" className="icon--sm" />{" "}
          <span>
            Cancelled by {b.cancelled.by.name} · {dateTime(b.cancelled.at)} · {b.cancelled.reason}
          </span>
        </div>
      ) : null}
      <Panel>
        <h3 className="panel__title">Transactions</h3>
        <div style={{ marginTop: 14 }}>
          <DataTable
            rows={tx}
            pageSize={10}
            empty={{ title: "No payments yet", text: "" }}
            columns={txColumns(true)}
          />
        </div>
      </Panel>
      {b.adjustments.length ? (
        <Panel>
          <h3 className="panel__title">Changes to this bill</h3>
          <ul className="amend-list">
            {b.adjustments.map((a, i) => (
              <li key={i}>
                <b>{a.by.name}</b> · {dateTime(a.at)}
                <div>
                  {a.line}: {a.from != null ? `${money(a.from)} → ` : ""}
                  {money(a.to)}
                </div>
                <div className="text-3">{a.reason}</div>
              </li>
            ))}
          </ul>
        </Panel>
      ) : null}
    </>
  );
}
