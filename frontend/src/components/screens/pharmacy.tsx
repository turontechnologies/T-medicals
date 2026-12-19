"use client";

/**
 * Pharmacy: task list, a prescription (bill, dispensing, substitutions) and the
 * drug inventory.
 *
 * Rules (docs/business-rules.md):
 * - Drugs are dispensed only after the bill is fully paid; partial dispensing is allowed.
 * - Billing less than prescribed never changes the prescription itself.
 * - Substitutions need the prescribing doctor's approval and are only possible before any payment.
 *
 * Author: Adedara Samuel
 */
import Link from "next/link";
import { type FormEvent, useState } from "react";

import { DataTable } from "@/components/tm/data-table";
import { Avatar, Badge, Icon, PatientCell } from "@/components/tm/icon";
import { ask, MenuWrap, Modal, ModalHead, openDialog, toast } from "@/components/tm/overlay";
import { PayBox } from "@/components/tm/payment";
import { Screen } from "@/components/tm/screen";
import { routes } from "@/config/routes";
import * as C from "@/lib/tm/core";
import { cx } from "@/lib/tm/cx";
import { ago, date, dateTime, money } from "@/lib/tm/format";
import { go } from "@/lib/tm/go";
import { useSticky } from "@/lib/tm/use-sticky";
import { act, useTM } from "@/lib/tm/use-tm";
import type { Drug, LabTask, PharmacyTask, StockStatus } from "@/types/domain";

import { PageHeader, Panel, Tabs } from "./common";

/** Patient header shared by prescription and lab task pages. */
export function TaskHeader({
  t,
  back,
  backLabel,
  status,
}: {
  t: PharmacyTask | LabTask;
  back: string;
  backLabel: string;
  status: string;
}) {
  const p = C.patient(t.patientId);
  const c = C.consultation(t.consultationId);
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
            <Badge status={status} />
          </div>
          <div className="profile-head__meta">
            {t.id} · {p.id} · {p.sex}, {C.age(p.dob)} · Referred by {C.staffMember(t.doctorId).name}{" "}
            · {dateTime(t.createdAt)}
            {" · "}
            {C.can("consultation", 3) ? <Link href={routes.consult(c.id)}>{c.id}</Link> : c.id}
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
            {c.diagnosis &&
            (C.can("consultation", 3) || C.can("pharmacy") || C.can("laboratory")) ? (
              <span className="tag">
                <Icon name="stethoscope" className="icon--sm" />
                {c.diagnosis}
              </span>
            ) : null}
          </div>
        </div>
      </section>
    </>
  );
}

/* ------------------------------------------------------------------ */
/* Tasks                                                               */
/* ------------------------------------------------------------------ */

export function PharmacyTasksScreen() {
  useTM();
  return (
    <Screen title="Pharmacy · Tasks" perm={["pharmacy", 1]}>
      <Tasks />
    </Screen>
  );
}

const ORDER: Record<string, number> = {
  Processing: 0,
  "Awaiting doctor": 1,
  "Partially Fulfilled": 2,
  Pending: 3,
};

function Tasks() {
  const all = C.byHosp(C.getState().pharmacyTasks);
  const done = (t: PharmacyTask) => ["Completed", "Cancelled"].includes(C.pharmStatus(t));
  const pending = all.filter((t) => !done(t));
  const hist = all.filter(done);
  const [tab, setTab] = useSticky<"pending" | "history">("ph.tab", "pending");
  const [q, setQ] = useSticky("ph.q", "");
  const count = (s: string) => pending.filter((t) => C.pharmStatus(t) === s).length;
  const ql = q.toLowerCase();
  const rows = (
    tab === "pending"
      ? pending.sort((a, b) => ORDER[C.pharmStatus(a)] - ORDER[C.pharmStatus(b)])
      : hist
  ).filter(
    (t) =>
      !ql ||
      (C.patient(t.patientId).name + t.patientId + t.items.map((i) => i.name).join(" "))
        .toLowerCase()
        .includes(ql),
  );
  const billOf = (t: PharmacyTask) => C.bill(t.billId!);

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
        {[
          ["Processing", "Ready to dispense"],
          ["Pending", "Awaiting payment"],
          ["Awaiting doctor", "Awaiting doctor"],
          ["Partially Fulfilled", "Partly dispensed"],
        ].map(([s, l]) => (
          <div className="mini-chip" key={s}>
            <span>{l}</span>
            <b>{count(s)}</b>
          </div>
        ))}
      </div>
      <section className="panel">
        <div className="panel__title-row">
          <Tabs
            tabs={[
              ["pending", `Pending tasks (${pending.length})`],
              ["history", `History (${hist.length})`],
            ]}
            value={tab}
            onChange={setTab}
          />
          <div className="input-icon" style={{ flex: "0 1 280px", minWidth: 200 }}>
            <Icon name="search" className="icon--sm" />
            <input
              className="input"
              placeholder="Search patient or drug"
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
            empty={{
              title: tab === "pending" ? "No prescriptions waiting" : "No history yet",
              text: "",
            }}
            onRowClick={(t) => go(routes.pharmacyTask(t.id))}
            columns={
              tab === "pending"
                ? [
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
                      key: "rx",
                      label: "Prescription",
                      render: (t) => (
                        <span style={{ fontSize: "var(--fs-sm)" }}>
                          {t.items.map((i) => `${i.name} ×${i.qty}`).join(", ")}
                        </span>
                      ),
                    },
                    {
                      key: "d",
                      label: "Referred",
                      className: "nowrap",
                      render: (t) => ago(t.createdAt),
                    },
                    {
                      key: "b",
                      label: "Bill",
                      className: "num nowrap",
                      render: (t) => money(C.totals(billOf(t)).total),
                    },
                    {
                      key: "ps",
                      label: "Payment",
                      className: "nowrap",
                      render: (t) => <Badge status={C.totals(billOf(t)).status} />,
                    },
                    {
                      key: "s",
                      label: "Task",
                      className: "nowrap",
                      render: (t) => <Badge status={C.pharmStatus(t)} />,
                    },
                  ]
                : [
                    {
                      key: "p",
                      label: "Patient",
                      render: (t) => <PatientCell person={C.patient(t.patientId)} />,
                    },
                    {
                      key: "rx",
                      label: "Dispensed",
                      render: (t) => (
                        <span style={{ fontSize: "var(--fs-sm)" }}>
                          {t.items.map((i) => `${i.name} ${i.dispensed}/${i.billQty}`).join(", ")}
                        </span>
                      ),
                    },
                    {
                      key: "d",
                      label: "Date",
                      className: "nowrap",
                      render: (t) =>
                        date(
                          t.dispensings[t.dispensings.length - 1]?.at ||
                            t.cancelled?.at ||
                            t.createdAt,
                        ),
                    },
                    {
                      key: "by",
                      label: "Dispensed by",
                      className: "nowrap",
                      render: (t) =>
                        [...new Set(t.dispensings.map((d) => d.by.name))].join(", ") || "—",
                    },
                    {
                      key: "s",
                      label: "Status",
                      className: "nowrap",
                      render: (t) => <Badge status={C.pharmStatus(t)} />,
                    },
                  ]
            }
          />
        </div>
      </section>
    </>
  );
}

/* ------------------------------------------------------------------ */
/* One prescription                                                    */
/* ------------------------------------------------------------------ */

export function PharmacyTaskScreen({ id }: { id: string }) {
  useTM();
  return (
    <Screen title={`Prescription ${id}`} perm={["pharmacy", 1]}>
      <Task id={id} />
    </Screen>
  );
}

function Task({ id }: { id: string }) {
  const t = C.pharmTask(id);
  const [disp, setDisp] = useState<Record<number, string>>({});
  if (!t || t.hospitalId !== C.hospitalId())
    return (
      <div className="card">
        <div className="empty-state">
          <h2>Prescription not found</h2>
          <Link className="btn btn--primary" href={routes.pharmacy}>
            Back
          </Link>
        </div>
      </div>
    );
  const b = C.bill(t.billId!);
  const tot = C.totals(b);
  const st = C.pharmStatus(t);
  const paid = tot.status === "Fully Paid";
  const ph = C.can("pharmacy", 2);
  const isDoc = C.level("consultation") >= 3;
  const editable = ph && !["Completed", "Cancelled"].includes(st);
  const canDispense = ph && paid && !["Completed", "Cancelled", "Awaiting doctor"].includes(st);
  const defQty = (i: number) => {
    const it = t.items[i];
    return Math.min(it.billQty - it.dispensed, C.drug(it.drugId).qty);
  };

  async function adjust(i: number) {
    const it = t.items[i];
    const r = await ask({
      title: `Bill less ${it.name}?`,
      text: `Prescribed ${it.qty}. Bill only what the patient needs from the pharmacy. The prescription stays as written.`,
      label: "Reason",
      placeholder: "e.g. Patient has 10 tablets left from last month",
      confirm: "Update bill",
      options: Array.from({ length: it.qty }, (_, k) => ({
        value: String(it.qty - k - 1),
        label: `Bill ${it.qty - k - 1} (patient has ${k + 1})`,
      })).slice(0, 6),
      optionsLabel: "Quantity to bill",
    });
    if (r) act(() => C.adjustPharmacyItem(t.id, i, +(r.option || 0), r.text), "Bill updated.");
  }
  async function substitute(i: number) {
    const it = t.items[i];
    const cat = C.drug(it.drugId).category;
    const opts = C.byHosp(C.getState().drugs).filter(
      (d) =>
        d.id !== it.drugId && d.qty > 0 && C.stockStatus(d) !== "Expired" && d.category === cat,
    );
    if (!opts.length)
      return toast(`No other ${cat.toLowerCase()} drugs in stock to suggest.`, { tone: "danger" });
    const r = await ask({
      title: `Substitute for ${it.name}`,
      text: "The prescribing doctor must approve before it’s billed or dispensed.",
      optionsLabel: "Suggested drug",
      options: opts.map((d) => ({
        value: d.id,
        label: `${d.name} · ${money(d.price)}/${d.unit} · ${d.qty} in stock`,
      })),
      label: "Why",
      placeholder: "e.g. Out of stock",
      confirm: "Send to doctor",
    });
    if (r)
      act(
        () => C.proposeSubstitute(t.id, i, r.option!, r.text),
        "Sent to the doctor for approval.",
      );
  }
  function doDispense() {
    const q = Object.fromEntries(
      t.items.map((it, i) => [i, disp[i] !== undefined ? +disp[i] || 0 : defQty(i)]),
    );
    act(
      () => C.dispense(t.id, q),
      () =>
        C.pharmStatus(C.pharmTask(t.id)) === "Completed"
          ? "Dispensed. Prescription complete."
          : "Dispensed. The rest stays open until stock is available.",
    );
    setDisp({});
  }
  async function cancel() {
    const r = await ask({
      title: "Cancel this prescription?",
      text: tot.net
        ? "It’s been paid, so a refund request goes to Finance."
        : "The unpaid bill will be cancelled.",
      confirm: "Cancel prescription",
      tone: "danger",
      placeholder: "e.g. Patient chose to buy elsewhere",
    });
    if (r) act(() => C.cancelPharmTask(t.id, r.text), "Prescription cancelled.");
  }

  const dispRows = t.dispensings
    .flatMap((dd, k) =>
      dd.lines.map((l) => ({ ...l, at: dd.at, by: dd.by, batch: k + 1, key: `${k}-${l.name}` })),
    )
    .sort((a, z) => z.at.localeCompare(a.at));

  return (
    <>
      <TaskHeader t={t} back={routes.pharmacy} backLabel="Back to tasks" status={st} />
      {st === "Pending" ? (
        <div className="callout callout--warning">
          <Icon name="lock" className="icon--sm" />{" "}
          <span>
            Waiting for payment. Review the bill now; you can dispense once it’s fully paid.
          </span>
        </div>
      ) : null}
      {st === "Awaiting doctor" ? (
        <div className="callout callout--warning">
          <Icon name="clock" className="icon--sm" />{" "}
          <span>
            A substitution is waiting for {C.staffMember(t.doctorId).name} to approve. Dispensing is
            paused until then.
          </span>
        </div>
      ) : null}
      {t.cancelled ? (
        <div className="callout callout--danger">
          <Icon name="x-circle" className="icon--sm" />{" "}
          <span>
            Cancelled by {t.cancelled.by.name} · {t.cancelled.reason}
          </span>
        </div>
      ) : null}
      <PayBox billId={t.billId!} />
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
                {canDispense ? <th className="num">Dispense now</th> : null}
                <th />
              </tr>
            </thead>
            <tbody>
              {t.items.map((it, i) => {
                const d = C.drug(it.drugId);
                const left = it.billQty - it.dispensed;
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
                          {it.sub.status === "Pending" && isDoc ? (
                            <div
                              className="row"
                              style={{ "--gap": "6px", marginTop: 6 } as React.CSSProperties}
                            >
                              <button
                                className="btn btn--primary btn--sm"
                                type="button"
                                onClick={() =>
                                  act(
                                    () => C.decideSubstitute(t.id, i, true),
                                    "Substitution approved. The bill has been updated.",
                                  )
                                }
                              >
                                Approve
                              </button>
                              <button
                                className="btn btn--ghost btn--sm"
                                type="button"
                                onClick={() =>
                                  act(
                                    () => C.decideSubstitute(t.id, i, false),
                                    "Substitution rejected.",
                                  )
                                }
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
                      <span className={d.qty < left ? "text-danger" : undefined}>{d.qty}</span>{" "}
                      <span className="text-3">{d.unit}</span>
                    </td>
                    <td className="num">
                      {it.dispensed}/{it.billQty}
                    </td>
                    {canDispense ? (
                      <td className="num">
                        {left > 0 ? (
                          <input
                            className="input input--qty"
                            type="number"
                            min={0}
                            max={Math.min(left, d.qty)}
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
                      {editable && !paid && !it.dispensed ? (
                        <MenuWrap
                          button={<Icon name="edit" className="icon--sm" />}
                          buttonClass="btn btn--ghost btn--sm"
                          ariaLabel={`More for ${it.name}`}
                        >
                          {(close) => (
                            <>
                              <button
                                className="menu__item"
                                type="button"
                                onClick={() => {
                                  close();
                                  adjust(i);
                                }}
                              >
                                Patient already has some
                              </button>
                              {tot.net === 0 ? (
                                <button
                                  className="menu__item"
                                  type="button"
                                  onClick={() => {
                                    close();
                                    substitute(i);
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
        {canDispense ? (
          <div
            className="row"
            style={
              { justifyContent: "flex-end", marginTop: 16, "--gap": "10px" } as React.CSSProperties
            }
          >
            <span className="text-2" style={{ fontSize: "var(--fs-sm)" }}>
              Dispense what’s available now; the rest stays open.
            </span>
            <button className="btn btn--primary" type="button" onClick={doDispense}>
              <Icon name="check" className="icon--sm" />
              Dispense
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
      <Panel>
        <h3 className="panel__title">Bill changes</h3>
        <div style={{ marginTop: 14 }}>
          <DataTable
            rows={b.adjustments.slice().reverse()}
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
      {editable && !t.dispensings.length ? (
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

export function InventoryScreen() {
  useTM();
  return (
    <Screen title="Pharmacy · Inventory" perm={["pharmacy", 1]}>
      <Inventory />
    </Screen>
  );
}

const STOCK: StockStatus[] = ["In stock", "Low stock", "Out of stock", "Expiring soon", "Expired"];

function Inventory() {
  const drugs = C.byHosp(C.getState().drugs);
  const manage = C.can("pharmacy", 3);
  const n = (s: StockStatus) => drugs.filter((d) => C.stockStatus(d) === s).length;
  const cats = [...new Set(drugs.map((d) => d.category))].sort();
  const [q, setQ] = useSticky("inv.q", "");
  const [cat, setCat] = useSticky("inv.cat", "");
  const [st, setSt] = useSticky("inv.st", "");
  const ql = q.toLowerCase();
  const rows = drugs
    .filter(
      (d) =>
        (!ql || (d.name + d.id).toLowerCase().includes(ql)) &&
        (!cat || d.category === cat) &&
        (!st || C.stockStatus(d) === st),
    )
    .sort((a, b) => a.name.localeCompare(b.name));

  const chip = (value: string, label: string, count: number, tone = "") => (
    <button
      className={cx("mini-chip", tone && `mini-chip--${tone}`)}
      type="button"
      onClick={() => setSt(value)}
    >
      <span>{label}</span>
      <b>{count}</b>
    </button>
  );

  return (
    <>
      <PageHeader
        title="Drug inventory"
        lede="Pharmacy stock and prices. Dispensing takes stock off automatically."
      >
        {manage ? (
          <button className="btn btn--primary" type="button" onClick={() => drugDialog()}>
            <Icon name="plus" className="icon--sm" />
            Add drug
          </button>
        ) : null}
      </PageHeader>
      <div className="mini-chips">
        {chip("", "All drugs", drugs.length)}
        {chip("Low stock", "Low stock", n("Low stock"), "warning")}
        {chip("Out of stock", "Out of stock", n("Out of stock"), "danger")}
        {chip("Expiring soon", "Expire within 90 days", n("Expiring soon"), "warning")}
        {chip("Expired", "Expired", n("Expired"), "danger")}
        <div className="mini-chip">
          <span>Stock value</span>
          <b>
            {money(
              C.sum(
                drugs.filter((d) => C.stockStatus(d) !== "Expired"),
                (d) => d.qty * d.price,
              ),
            )}
          </b>
        </div>
      </div>
      <section className="panel">
        <div className="table-toolbar__filters">
          <div className="input-icon" style={{ flex: "0 1 300px", minWidth: 200 }}>
            <Icon name="search" className="icon--sm" />
            <input
              className="input"
              placeholder="Search drug name or ID"
              value={q}
              onChange={(e) => setQ(e.target.value)}
            />
          </div>
          <select
            className="select"
            style={{ width: "auto" }}
            value={cat}
            onChange={(e) => setCat(e.target.value)}
          >
            <option value="">All categories</option>
            {cats.map((c) => (
              <option key={c}>{c}</option>
            ))}
          </select>
          <select
            className="select"
            style={{ width: "auto" }}
            value={st}
            onChange={(e) => setSt(e.target.value)}
          >
            <option value="">All stock statuses</option>
            {STOCK.map((s) => (
              <option key={s}>{s}</option>
            ))}
          </select>
        </div>
        <div style={{ marginTop: 16 }}>
          <DataTable
            rows={rows}
            resetKey={q + cat + st}
            pageSize={10}
            pageSizes={[10, 25, 50]}
            empty={{ title: "No drugs match", text: "" }}
            columns={[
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
              {
                key: "p",
                label: "Unit price",
                className: "num nowrap",
                render: (d) => money(d.price),
              },
              { key: "e", label: "Expiry", className: "nowrap", render: (d) => date(d.expiry) },
              {
                key: "s",
                label: "Status",
                className: "nowrap",
                render: (d) => <Badge status={C.stockStatus(d)} />,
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
                        onClick={() => drugDialog(d)}
                      >
                        <Icon name="edit" className="icon--sm" />
                      </button>
                    </>
                  ) : null,
              },
            ]}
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

function drugDialog(d?: Drug) {
  return openDialog((done) => <DrugDialog d={d} done={() => done(undefined)} />);
}

function DrugDialog({ d, done }: { d?: Drug; done: () => void }) {
  const [v, setV] = useState({
    name: d?.name || "",
    category: d?.category || "",
    unit: d?.unit || "tablet",
    price: d ? String(d.price) : "",
    qty: d ? String(d.qty) : "",
    reorder: d ? String(d.reorder) : "",
    expiry: d?.expiry || "",
  });
  const [err, setErr] = useState("");
  const set = (k: keyof typeof v) => (e: React.ChangeEvent<HTMLInputElement | HTMLSelectElement>) =>
    setV({ ...v, [k]: e.target.value });
  const cats = [...new Set(C.byHosp(C.getState().drugs).map((x) => x.category))];

  function submit(e: FormEvent) {
    e.preventDefault();
    if (Object.values(v).some((x) => x === "")) return setErr("Fill in every field.");
    const r = act(
      () =>
        C.saveDrug({
          ...(d ? { id: d.id } : {}),
          name: v.name.trim(),
          category: v.category.trim(),
          unit: v.unit,
          price: +v.price,
          qty: +v.qty,
          reorder: +v.reorder,
          expiry: v.expiry,
        }),
      d ? "Drug updated." : "Drug added.",
    );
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
              onChange={set("name")}
            />
          </label>
          <label className="field">
            <span className="field__label">Category</span>
            <input
              className="input"
              required
              list="cats"
              value={v.category}
              onChange={set("category")}
            />
            <datalist id="cats">
              {cats.map((c) => (
                <option key={c} value={c} />
              ))}
            </datalist>
          </label>
          <label className="field">
            <span className="field__label">Unit</span>
            <select className="select" value={v.unit} onChange={set("unit")}>
              {UNITS.map((u) => (
                <option key={u}>{u}</option>
              ))}
            </select>
          </label>
          <label className="field">
            <span className="field__label">Unit price</span>
            <div className="input-icon">
              <span className="input-prefix">₦</span>
              <input
                className="input"
                type="number"
                min={0}
                required
                value={v.price}
                style={{ paddingLeft: 34 }}
                onChange={set("price")}
              />
            </div>
          </label>
          <label className="field">
            <span className="field__label">Quantity in stock</span>
            <input
              className="input"
              type="number"
              min={0}
              required
              value={v.qty}
              readOnly={!!d}
              title={d ? "Use Receive stock to add more" : undefined}
              onChange={set("qty")}
            />
          </label>
          <label className="field">
            <span className="field__label">Reorder level</span>
            <input
              className="input"
              type="number"
              min={0}
              required
              value={v.reorder}
              onChange={set("reorder")}
            />
            <span className="field__hint">You’ll get an alert at or below this.</span>
          </label>
          <label className="field">
            <span className="field__label">Expiry date</span>
            <input
              className="input"
              type="date"
              required
              value={v.expiry}
              onChange={set("expiry")}
            />
          </label>
          <span className="field__error" style={{ gridColumn: "1/-1" }}>
            {err}
          </span>
        </div>
        <div className="modal__foot">
          <button className="btn btn--secondary" type="button" onClick={done}>
            Cancel
          </button>
          <button className="btn btn--primary" type="submit">
            {d ? "Save changes" : "Add drug"}
          </button>
        </div>
      </form>
    </Modal>
  );
}

function restockDialog(d: Drug) {
  return openDialog((done) => <RestockDialog d={d} done={() => done(undefined)} />);
}

function RestockDialog({ d, done }: { d: Drug; done: () => void }) {
  const [qty, setQty] = useState("");
  const [expiry, setExpiry] = useState("");
  return (
    <Modal className="modal modal--sm" onClose={done}>
      <form
        style={{ display: "contents" }}
        onSubmit={(e) => {
          e.preventDefault();
          if (act(() => C.restock(d.id, +qty, expiry), `${qty} added to stock.`) !== null) done();
        }}
      >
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
              onChange={(e) => setQty(e.target.value)}
            />
          </label>
          <label className="field">
            <span className="field__label">Expiry of this batch</span>
            <input
              className="input"
              type="date"
              required
              value={expiry}
              onChange={(e) => setExpiry(e.target.value)}
            />
          </label>
        </div>
        <div className="modal__foot">
          <button className="btn btn--secondary" type="button" onClick={done}>
            Cancel
          </button>
          <button className="btn btn--primary" type="submit">
            Add to stock
          </button>
        </div>
      </form>
    </Modal>
  );
}
