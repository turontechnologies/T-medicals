"use client";

/**
 * Finance against the real API (contract §9): the Bills / Transactions register with
 * server filters and CSV export, and one bill (payments, refund request and decision,
 * cancellation, receipts). The finance overview needs GET /finance/summary (§10, planned).
 *
 * Author: Adedara Samuel
 */
import Link from "next/link";
import { useState } from "react";

import { MONEY_KEYS, payBill, reprintReceipt } from "@/components/tm/api-payment";
import { AreaChart, Donut, type Period } from "@/components/tm/charts";
import { type Column, DataTable, usePaging } from "@/components/tm/data-table";
import { Select } from "@/components/tm/fields";
import { Badge, EmptyState, Icon } from "@/components/tm/icon";
import { LoadError } from "@/components/tm/load-error";
import { Bone, PageSkeleton } from "@/components/tm/loading";
import { ask } from "@/components/tm/overlay";
import { Screen } from "@/components/tm/screen";
import { routes } from "@/config/routes";
import { useFinanceSeries, useFinanceSummary } from "@/hooks/queries/use-finance";
import { useBill, useBills, useTransactions } from "@/hooks/queries/use-patients";
import { useDebounced } from "@/hooks/use-debounced";
import { ApiError } from "@/lib/api/api-error";
import { refHref } from "@/lib/api/refs";
import { runApi } from "@/lib/api/run";
import * as C from "@/lib/tm/core";
import { cx } from "@/lib/tm/cx";
import { date, dateTime, money, plural, time } from "@/lib/tm/format";
import { go } from "@/lib/tm/go";
import { useSticky } from "@/lib/tm/use-sticky";
import { billsService } from "@/services/bills.service";
import type {
  ApiBill,
  ApiTransaction,
  BillFilters,
  RecordRef,
  TransactionFilters,
} from "@/types/api-models";
import type { BillService, BillStatus, PaymentMethod } from "@/types/domain";

import { PageHeader, Panel, Tabs } from "./common";
import {
  BILL_STATUSES,
  ExportButton,
  Kpi,
  PeriodSelect,
  PresetBar,
  range,
  SERVICES,
  SVC_NAMES,
  useFin,
} from "./finance";
import { apiBillColumns } from "./patients-api";

const METHODS: PaymentMethod[] = ["Online", "Cash", "Bank transfer", "POS"];

/* ------------------------------------------------------------------ */
/* Overview (GET /finance/summary and /finance/series, §10)            */
/* ------------------------------------------------------------------ */

export function ApiFinanceScreen() {
  const [f, setF] = useFin();
  const r = range(f);
  const sum = useFinanceSummary(
    f.preset === "custom" ? { period: "custom", from: r.from, to: r.to } : { period: f.preset },
  );
  const s = sum.data;
  const waiting = s?.refundsAwaiting ?? [];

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
      {waiting.length ? (
        <div className="callout callout--warning">
          <Icon name="alert" className="icon--sm" />{" "}
          <span>
            {plural(waiting.length, "refund request")} waiting for your approval:{" "}
            {waiting.map((w, i) => (
              <span key={w.billId}>
                {i ? ", " : ""}
                <Link href={routes.bill(w.billId)}>{w.billId}</Link>
              </span>
            ))}
          </span>
        </div>
      ) : null}
      <div className="stack" style={{ "--gap": "20px" } as React.CSSProperties}>
        <section className="panel">
          <PresetBar f={f} set={setF} />
          <p className="text-3" style={{ fontSize: "var(--fs-sm)", marginTop: 10 }}>
            {date(s?.from ?? r.from)} – {date(s?.to ?? r.to)}
          </p>
        </section>
        {sum.isError ? <LoadError error={sum.error} retry={() => sum.refetch()} /> : null}
        {s ? (
          <div className="kpis kpis--5" aria-busy={sum.isFetching}>
            <Kpi
              label="Total collected"
              value={money(s.kpis.collected.amount)}
              sub={plural(s.kpis.collected.count, "payment")}
            />
            <Kpi
              label="Online payments"
              value={money(s.kpis.online.amount)}
              sub={`${s.kpis.online.percent}% of collected`}
            />
            <Kpi
              label="Offline payments"
              value={money(s.kpis.offline.amount)}
              sub="Cash, transfer and POS"
            />
            <Kpi
              label="Refunded"
              value={money(s.kpis.refunded.amount)}
              sub={plural(s.kpis.refunded.count, "refund")}
            />
            <Kpi
              label={
                <>
                  Outstanding <span className="tag-today">Today</span>
                </>
              }
              value={
                <span className={s.kpis.outstanding.amount ? "text-danger" : undefined}>
                  {money(s.kpis.outstanding.amount)}
                </span>
              }
              sub={`${plural(s.kpis.outstanding.bills, "bill")} not fully paid`}
            />
          </div>
        ) : sum.isPending ? (
          <div className="kpis kpis--5" aria-busy="true">
            {[0, 1, 2, 3, 4].map((i) => (
              <div key={i} className="kpi">
                <Bone w="60%" h={11} />
                <Bone w="50%" h={22} r={6} style={{ margin: "10px 0" }} />
                <Bone w="40%" h={10} />
              </div>
            ))}
          </div>
        ) : null}
        <div className="chart-cols">
          <CollectedChart />
          <Panel>
            <div className="chart-head">
              <div>
                <h3 className="panel__title">Revenue by service</h3>
                <p className="text-2" style={{ fontSize: "var(--fs-sm)", marginTop: 2 }}>
                  {date(s?.from ?? r.from)} – {date(s?.to ?? r.to)}, after refunds
                </p>
              </div>
            </div>
            {s ? (
              <Donut
                centerLabel="Collected"
                items={SERVICES.map(([sv, color]) => ({
                  label: sv,
                  color,
                  value: s.byService.find((x) => x.service === sv)?.amount ?? 0,
                })).sort((a, b) => b.value - a.value)}
              />
            ) : (
              <Bone h={220} r={12} style={{ display: "block", marginTop: 14 }} />
            )}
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
              rows={s?.recent ?? []}
              loading={sum.isPending}
              pageSize={8}
              className="table--compact"
              empty={{ title: "No transactions in this period", text: "" }}
              columns={recentColumns}
            />
          </div>
        </Panel>
      </div>
    </Screen>
  );
}

const recentColumns: Column<ApiTransaction>[] = [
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
    render: (t) => t.patientName ?? t.patientId,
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
];

/** "Money collected" with the design's Daily / Weekly / Monthly switch (GET /finance/series). */
function CollectedChart() {
  const [kind, setKind] = useSticky<Period>("fin.chart", "monthly");
  const sr = useFinanceSeries(kind);
  const pts = sr.data?.points ?? [];
  return (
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
      {sr.isError ? (
        <LoadError error={sr.error} retry={() => sr.refetch()} />
      ) : pts.length ? (
        <AreaChart
          className="chart--sm"
          labels={pts.map((p) => p.label)}
          tipFormat={(l) => pts.find((p) => p.label === l)?.tip ?? l}
          ariaLabel="Money collected over time"
          series={[
            { key: "c", name: "Collected", color: "--series-1", values: pts.map((p) => p.value) },
          ]}
        />
      ) : (
        <Bone h={220} r={12} style={{ display: "block", marginTop: 14 }} />
      )}
    </Panel>
  );
}

/* ------------------------------------------------------------------ */
/* Register                                                            */
/* ------------------------------------------------------------------ */

export function ApiTransactionsScreen() {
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

/** Refunds waiting for this manager (finance 3), from GET /bills?status=Refund requested. */
function RefundCallout() {
  const can = C.can("finance", 3);
  const q = useBills({ status: "Refund requested", size: 10 }, can);
  const reqs = q.data?.content ?? [];
  if (!can || !reqs.length) return null;
  return (
    <div className="callout callout--warning">
      <Icon name="alert" className="icon--sm" />{" "}
      <span>
        {plural(q.data!.totalElements, "refund request")} waiting for approval:{" "}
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

async function exportFile(run: () => Promise<void>) {
  await runApi(run, { success: "Exported." });
}

function BillsTab() {
  const [f, setF] = useFin();
  const [b, setB] = useSticky("fin.bills", { q: "", svc: "", st: "" });
  const r = range(f);
  const q = useDebounced(b.q.trim());
  const filters: BillFilters = {
    q,
    service: b.svc as BillService | "",
    status: b.st as BillStatus | "Refund requested" | "",
    from: r.from,
    to: r.to,
  };
  const paging = usePaging(JSON.stringify(filters));
  const list = useBills({ ...filters, page: paging.apiPage, size: paging.size });
  const columns = apiBillColumns(false).filter((c) => c.key !== "d");
  columns[0] = {
    ...columns[0],
    render: (x) => (
      <>
        <b style={{ color: "var(--text)" }}>{x.id}</b>
        <div className="text-3" style={{ fontSize: "var(--fs-xs)" }}>
          {date(x.createdAt)}
        </div>
      </>
    ),
  };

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
        <ExportButton onClick={() => exportFile(() => billsService.export(filters))} />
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
          pageSizes={[10, 25, 50]}
          className="table--clickable"
          empty={{ title: "No bills match", text: "Try another period or filter." }}
          onRowClick={(x) => go(routes.bill(x.id))}
          columns={columns}
        />
      </div>
    </Panel>
  );
}

function txColumns(compact: boolean): Column<ApiTransaction>[] {
  return [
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
    ...(compact
      ? []
      : [
          {
            key: "b",
            label: "Bill",
            className: "nowrap",
            render: (t: ApiTransaction) => <Link href={routes.bill(t.billId)}>{t.billId}</Link>,
          },
          {
            key: "p",
            label: "Patient",
            className: "nowrap",
            render: (t: ApiTransaction) => t.patientName ?? t.patientId,
          },
          {
            key: "s",
            label: "Service",
            className: "nowrap",
            render: (t: ApiTransaction) => t.service,
          },
        ]),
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
    {
      key: "m",
      label: "Method",
      className: "nowrap",
      render: (t) => (
        <>
          {t.method}
          {t.reference ? (
            <div className="text-3" style={{ fontSize: "var(--fs-xs)" }}>
              {t.reference}
            </div>
          ) : null}
        </>
      ),
    },
    ...(compact
      ? [
          {
            key: "st",
            label: "Status",
            className: "nowrap",
            render: (t: ApiTransaction) => <Badge status={t.status} />,
          },
        ]
      : []),
    {
      key: "d",
      label: "Date",
      className: "nowrap",
      render: (t) => (
        <>
          {date(t.at)}
          <div className="text-3" style={{ fontSize: "var(--fs-xs)" }}>
            {time(t.at)}
          </div>
        </>
      ),
    },
    { key: "r", label: "Recorded by", className: "nowrap", render: (t) => t.recordedBy.name },
    {
      key: "x",
      label: "",
      className: "nowrap",
      render: (t) =>
        t.type === "Payment" && t.status === "Successful" ? (
          <button
            className="btn btn--ghost btn--sm"
            type="button"
            aria-label="Print receipt"
            onClick={() => reprintReceipt(t.id)}
          >
            <Icon name="printer" className="icon--sm" />
          </button>
        ) : null,
    },
  ];
}

function TxTab() {
  const [f, setF] = useFin();
  const [x, setX] = useSticky("fin.tx", { q: "", m: "", svc: "", st: "" });
  const r = range(f);
  const q = useDebounced(x.q.trim());
  const filters: TransactionFilters = {
    q,
    method: x.m as PaymentMethod | "",
    service: x.svc as BillService | "",
    type: x.st as "Payment" | "Refund" | "",
    from: r.from,
    to: r.to,
  };
  const paging = usePaging(JSON.stringify(filters));
  const list = useTransactions({ ...filters, page: paging.apiPage, size: paging.size });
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
        {sel("m", "All methods", METHODS)}
        {sel("svc", "All services", SVC_NAMES)}
        {sel("st", "All types", ["Payment", "Refund"])}
        <ExportButton onClick={() => exportFile(() => billsService.exportTransactions(filters))} />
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
          pageSizes={[10, 25, 50]}
          empty={{ title: "No transactions match", text: "Try another period or filter." }}
          columns={txColumns(false)}
        />
      </div>
    </Panel>
  );
}

/* ------------------------------------------------------------------ */
/* One bill                                                            */
/* ------------------------------------------------------------------ */

export function ApiBillScreen({ id }: { id: string }) {
  const q = useBill(id);
  return (
    <Screen title={`Bill ${id}`}>
      {q.isPending ? (
        <PageSkeleton tiles={0} />
      ) : q.isError ? (
        (() => {
          const e = ApiError.from(q.error);
          if (e.isNotFound || e.isForbidden)
            return (
              <div className="card">
                <EmptyState
                  title={e.isForbidden ? "You don’t have access to this bill" : "Bill not found"}
                  action={
                    <Link className="btn btn--primary" href={routes.patients}>
                      Back
                    </Link>
                  }
                />
              </div>
            );
          return <LoadError error={q.error} retry={() => q.refetch()} />;
        })()
      ) : (
        <BillPage b={q.data} />
      )}
    </Screen>
  );
}

function BillPage({ b }: { b: ApiBill }) {
  const t = b.totals;
  const refund = b.refund;
  const [busy, setBusy] = useState(false);
  const src = refHref(b.ref as unknown as RecordRef);
  const back = C.can("finance") ? routes.financeTransactions : routes.patient(b.patientId);

  const run = async <T,>(call: () => Promise<T>, success: string) => {
    setBusy(true);
    await runApi(call as () => Promise<never>, { invalidate: MONEY_KEYS, success });
    setBusy(false);
  };

  async function requestRefund() {
    const r = await ask({
      title: "Request a refund",
      text: `Up to ${money(t.net)} can be refunded. A finance manager approves it.`,
      label: "Reason",
      confirm: "Send for approval",
      required: true,
      optionsLabel: "Amount",
      options: [
        { value: String(t.net), label: `Full amount paid (${money(t.net)})` },
        ...b.lines
          .filter((l) => l.amount && l.amount < t.net)
          .map((l) => ({ value: String(l.amount), label: `${l.desc} (${money(l.amount)})` })),
      ],
    });
    if (r)
      await run(
        () => billsService.requestRefund(b.id, +(r.option || t.net), r.text),
        "Refund sent for approval.",
      );
  }
  async function decide(approve: boolean) {
    let note: string | undefined;
    if (!approve) {
      const r = await ask({
        title: "Reject this refund?",
        label: "Reason",
        confirm: "Reject",
        tone: "danger",
        required: true,
      });
      if (!r) return;
      note = r.text;
    }
    await run(
      () => billsService.decideRefund(b.id, approve, note),
      approve ? `Refund of ${money(refund!.amount)} approved and recorded.` : "Refund rejected.",
    );
  }
  async function cancelBill() {
    const r = await ask({
      title: `Cancel ${b.id}?`,
      text: "The patient will no longer owe this amount.",
      label: "Reason",
      confirm: "Cancel bill",
      tone: "danger",
      required: true,
    });
    if (r) await run(() => billsService.cancel(b.id, r.text), "Bill cancelled.");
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
              {b.service} · <Link href={routes.patient(b.patient.id)}>{b.patient.name}</Link> (
              {b.patient.id}) · created {dateTime(b.createdAt)} by {b.createdBy.name}
              {src ? (
                <>
                  {" "}
                  · <Link href={src}>View source</Link>
                </>
              ) : null}
            </div>
          </div>
          <div className="row" style={{ "--gap": "8px" } as React.CSSProperties}>
            {b.can.pay && t.balance > 0 ? (
              <button
                className="btn btn--primary"
                type="button"
                disabled={busy}
                onClick={() => payBill(b.id)}
              >
                <Icon name="wallet" className="icon--sm" />
                Take payment
              </button>
            ) : null}
            {b.can.requestRefund ? (
              <button
                className="btn btn--secondary"
                type="button"
                disabled={busy}
                onClick={requestRefund}
              >
                Request refund
              </button>
            ) : null}
            {b.can.cancel ? (
              <button
                className="btn btn--danger-soft"
                type="button"
                disabled={busy}
                onClick={cancelBill}
              >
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
              b.can.decideRefund ? (
                <div className="row" style={{ "--gap": "8px" } as React.CSSProperties}>
                  <button
                    className="btn btn--secondary"
                    type="button"
                    disabled={busy}
                    onClick={() => decide(false)}
                  >
                    Reject
                  </button>
                  <button
                    className="btn btn--primary"
                    type="button"
                    disabled={busy}
                    onClick={() => decide(true)}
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
                {refund.decidedAt ? dateTime(refund.decidedAt) : ""}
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
            rows={b.transactions}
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
