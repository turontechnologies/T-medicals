"use client";

/**
 * Pieces shared by several screens: panels, table column sets (bills,
 * transactions, audit log), the visit and bill popups, and small formatters.
 * Ported from the design's TMClinical helpers.
 *
 * Author: Adedara Samuel
 */
import Link from "next/link";
import type { ReactNode } from "react";

import { type Column, DataTable } from "@/components/tm/data-table";
import { Badge, Icon, PatientCell } from "@/components/tm/icon";
import { Modal, ModalHead, openDialog } from "@/components/tm/overlay";
import { printReceipt } from "@/components/tm/payment";
import { routes } from "@/config/routes";
import * as C from "@/lib/tm/core";
import { cx } from "@/lib/tm/cx";
import { date, dateTime, money, plural } from "@/lib/tm/format";
import type { AuditEntry, Bill, Consultation, Transaction } from "@/types/domain";

export const staffName = (id: string | null | undefined) =>
  id ? (C.staffMember(id) || { name: "—" }).name || "—" : "Any doctor";

export function Panel({ className, children }: { className?: string; children: ReactNode }) {
  return <article className={cx("panel", className)}>{children}</article>;
}

export function PageHeader({
  title,
  lede,
  children,
}: {
  title: ReactNode;
  lede?: ReactNode;
  children?: ReactNode;
}) {
  return (
    <div className="page__header">
      <div>
        <h2 className="page__title">{title}</h2>
        {lede ? <p className="page__lede">{lede}</p> : null}
      </div>
      {children}
    </div>
  );
}

export function BackLink({ href }: { href: string }) {
  return (
    <Link className="back-link" href={href}>
      <Icon name="arrow-left" className="icon--sm" />
      Back
    </Link>
  );
}

/** Tab strip as in the design: role=tablist with aria-selected buttons. */
export function Tabs<K extends string>({
  tabs,
  value,
  onChange,
  style,
}: {
  tabs: [K, ReactNode][];
  value: K;
  onChange: (k: K) => void;
  style?: React.CSSProperties;
}) {
  return (
    <div className="tabs" role="tablist" style={style}>
      {tabs.map(([k, l]) => (
        <button
          key={k}
          className="tabs__tab"
          type="button"
          role="tab"
          aria-selected={k === value}
          onClick={() => onChange(k)}
        >
          {l}
        </button>
      ))}
    </div>
  );
}

/** <dt>/<dd> pair used in every detail card. */
export function DField({
  k,
  children,
  full,
  empty = "N/A",
}: {
  k: string;
  children?: ReactNode;
  full?: boolean;
  empty?: string;
}) {
  const blank = children == null || children === "" || children === false;
  return (
    <div className={full ? "dgrid__full" : undefined}>
      <dt>{k}</dt>
      <dd>{blank ? <span className="text-3">{empty}</span> : children}</dd>
    </div>
  );
}

const show = (v: unknown) => (v != null && typeof v === "object" ? JSON.stringify(v) : String(v));

/** What the audit columns read: the demo's AuditEntry and the API's (§15) both fit. */
type AuditLike = Pick<AuditEntry, "at" | "action" | "entityId"> & {
  by: { name: string; role: string };
  changes: { field: string; from: unknown; to: unknown }[];
};

export function auditColumns<T extends AuditLike = AuditEntry>(): Column<T>[] {
  return [
    { key: "at", label: "When", className: "nowrap", render: (a) => dateTime(a.at) },
    {
      key: "by",
      label: "By",
      className: "nowrap",
      render: (a) => (
        <>
          <b style={{ color: "var(--text)" }}>{a.by.name}</b>
          <div style={{ fontSize: "var(--fs-xs)" }}>{a.by.role}</div>
        </>
      ),
    },
    {
      key: "a",
      label: "Action",
      render: (a) => (
        <>
          {a.action} <span className="text-3">· {a.entityId}</span>
        </>
      ),
    },
    {
      key: "c",
      label: "Change",
      render: (a) =>
        (a.changes || []).length ? (
          a.changes.map((c, i) => (
            <div key={i} style={{ fontSize: "var(--fs-sm)" }}>
              {c.field}:{" "}
              {c.from != null ? (
                <>
                  <s className="text-3">{show(c.from)}</s> →{" "}
                </>
              ) : null}
              {show(c.to)}
            </div>
          ))
        ) : (
          <span className="text-3">—</span>
        ),
    },
  ];
}

export function billColumns(compact = false): Column<Bill>[] {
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
            render: (b: Bill) => <PatientCell person={C.patient(b.patientId)} />,
          },
        ]),
    { key: "s", label: "Service", className: "nowrap", render: (b) => b.service },
    { key: "t", label: "Billed", className: "num nowrap", render: (b) => money(C.totals(b).total) },
    { key: "pd", label: "Paid", className: "num nowrap", render: (b) => money(C.totals(b).net) },
    {
      key: "bal",
      label: "Balance",
      className: "num nowrap",
      render: (b) => {
        const x = C.totals(b).balance;
        return x ? <b className="text-danger">{money(x)}</b> : money(0);
      },
    },
    {
      key: "st",
      label: "Status",
      className: "nowrap",
      render: (b) => (
        <>
          <Badge status={C.totals(b).status} />
          {b.refund && b.refund.status === "Requested" ? (
            <>
              {" "}
              <Badge status="Refund requested" tone="warning" />
            </>
          ) : null}
        </>
      ),
    },
    { key: "d", label: "Created", className: "nowrap", render: (b) => date(b.createdAt) },
  ];
}

export function txColumns(compact = false): Column<Transaction>[] {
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
    {
      key: "b",
      label: "Bill",
      className: "nowrap",
      render: (t) => <Link href={routes.bill(t.billId)}>{t.billId}</Link>,
    },
    ...(compact
      ? []
      : [
          {
            key: "p",
            label: "Patient",
            render: (t: Transaction) => C.patient(t.patientId).name,
          },
        ]),
    { key: "s", label: "Service", className: "nowrap", render: (t) => t.service },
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
    { key: "m", label: "Method", className: "nowrap", render: (t) => <MethodCell t={t} /> },
    { key: "st", label: "Status", className: "nowrap", render: (t) => <Badge status={t.status} /> },
    { key: "d", label: "Date", className: "nowrap", render: (t) => dateTime(t.at) },
    { key: "r", label: "Recorded by", className: "nowrap", render: (t) => t.recordedBy.name },
    {
      key: "x",
      label: "",
      className: "nowrap",
      render: (t) => (
        <button
          className="btn btn--ghost btn--sm"
          type="button"
          aria-label="Print receipt"
          onClick={() => printReceipt(t.id)}
        >
          <Icon name="printer" className="icon--sm" />
        </button>
      ),
    },
  ];
}

export function MethodCell({ t }: { t: Transaction }) {
  return (
    <>
      {t.method}
      {t.reference ? (
        <div className="text-3" style={{ fontSize: "var(--fs-xs)" }}>
          {t.reference}
        </div>
      ) : null}
    </>
  );
}

/* ------------------------------------------------------------------ */
/* Popups used by the patient profile                                  */
/* ------------------------------------------------------------------ */

export interface Visibility {
  notes: boolean;
  rx: boolean;
  lab: boolean;
  bills: boolean;
  activity: boolean;
}

/** What parts of a patient's record this person may see. */
export function visibility(readOnly: boolean): Visibility {
  if (readOnly) return { notes: true, rx: true, lab: true, bills: true, activity: true };
  const clin = C.level("consultation") >= 3;
  return {
    notes: clin,
    rx: clin || C.can("pharmacy"),
    lab: clin || C.can("laboratory"),
    bills: C.can("finance") || C.can("patients", 2),
    activity: C.can("patients", 3) || C.can("finance", 3),
  };
}

function InfoModal({
  title,
  sub,
  size = "modal--md",
  foot,
  done,
  children,
}: {
  title: ReactNode;
  sub?: ReactNode;
  size?: string;
  foot?: ReactNode;
  done: () => void;
  children: ReactNode;
}) {
  return (
    <Modal className={cx("modal", size)} onClose={done}>
      <ModalHead title={title} sub={sub} onClose={done} />
      <div
        className="modal__body"
        onClick={(e) => {
          if ((e.target as HTMLElement).closest("a[href]")) done();
        }}
      >
        {children}
      </div>
      <div
        className="modal__foot"
        onClick={(e) => (e.target as HTMLElement).closest("a[href]") && done()}
      >
        {foot}
        <button className="btn btn--secondary" type="button" onClick={done}>
          Close
        </button>
      </div>
    </Modal>
  );
}

export function VitalsRow({ c }: { c: Consultation }) {
  return (
    <div className="vitals-row">
      <span>
        BP <b>{c.vitals.bp}</b>
      </span>
      <span>
        Temp <b>{c.vitals.temp}°C</b>
      </span>
      <span>
        Pulse <b>{c.vitals.pulse}</b>
      </span>
      <span>
        Weight <b>{c.vitals.weight} kg</b>
      </span>
    </div>
  );
}

export function visitModal(c: Consultation, v: Visibility, readOnly: boolean) {
  const doc = c.doctorId ? C.staffMember(c.doctorId) : null;
  const rx = c.pharmacyTaskId ? C.pharmTask(c.pharmacyTaskId) : null;
  const lab = c.labTaskId ? C.labTask(c.labTaskId) : null;
  const typeName = C.consultType(c.typeId, c.hospitalId).name;
  return openDialog((done) => (
    <InfoModal
      title={`${typeName} consultation`}
      sub={`${date(c.completedAt || c.bookedAt)} · ${c.id}`}
      size="modal--lg"
      done={() => done(undefined)}
      foot={
        !readOnly && v.notes ? (
          <Link className="btn btn--secondary" href={routes.consult(c.id)}>
            Open consultation
          </Link>
        ) : null
      }
    >
      <dl className="dgrid">
        <DField k="Date" empty="—">
          {dateTime(c.completedAt || c.bookedAt)}
        </DField>
        <DField k="Type" empty="—">
          {typeName}
        </DField>
        <DField k="Status" empty="—">
          <Badge status={c.status} />
        </DField>
        <DField k="Doctor" empty="—">
          {doc ? doc.name : "Any doctor"}
        </DField>
        <DField k="Follow-up" empty="—">
          {c.followUp ? date(c.followUp) : ""}
        </DField>
        <DField k="Visit" empty="—">
          {c.id}
        </DField>
      </dl>
      {v.notes ? (
        <>
          {c.vitals && c.vitals.bp ? (
            <>
              <div className="dsection-label">Vitals</div>
              <VitalsRow c={c} />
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
        </>
      ) : null}
      {v.rx && rx ? (
        <>
          <div className="dsection-label">
            Prescription · <Badge status={C.pharmStatus(rx)} />
          </div>
          <table className="pay-lines">
            <tbody>
              {rx.items.map((i, n) => (
                <tr key={n}>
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
      ) : null}
      {v.lab && lab ? (
        <>
          <div className="dsection-label">
            Laboratory · <Badge status={C.labStatus(lab)} />
          </div>
          <table className="pay-lines">
            <tbody>
              {lab.tests.map((x, n) => (
                <tr key={n}>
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
      ) : null}
    </InfoModal>
  ));
}

export function ResultValue({
  x,
}: {
  x: { result: { value: string; flag: string } | null; status: string };
}) {
  if (x.result)
    return (
      <>
        {x.result.value} {x.result.flag !== "Normal" ? <Badge status={x.result.flag} /> : null}
      </>
    );
  return (
    <span className="text-3">{x.status === "Cancelled" ? "Cancelled" : "Awaiting result"}</span>
  );
}

export function billModal(b: Bill, readOnly: boolean) {
  const t = C.totals(b);
  const txs = C.getState().transactions.filter((x) => x.billId === b.id);
  return openDialog((done) => (
    <InfoModal
      title={`Bill ${b.id}`}
      sub={
        <>
          {b.service} · {date(b.createdAt)} · <Badge status={t.status} />
        </>
      }
      size="modal--lg"
      done={() => done(undefined)}
      foot={
        !readOnly && (C.can("finance") || C.can("patients", 2)) ? (
          <Link className="btn btn--secondary" href={routes.bill(b.id)}>
            Open bill
          </Link>
        ) : null
      }
    >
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
        rows={txs}
        pageSize={6}
        className="table--compact"
        empty={{ title: "No payments yet", text: "" }}
        columns={[
          txColumns(true)[0],
          { key: "d", label: "Date", className: "nowrap", render: (x) => dateTime(x.at) },
          { key: "m", label: "Method", className: "nowrap", render: (x) => <MethodCell t={x} /> },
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
            render: (x) => x.recordedBy.name,
          },
          ...(readOnly
            ? []
            : [
                {
                  key: "r",
                  label: "",
                  className: "nowrap",
                  render: (x: Transaction) => (
                    <button
                      className="btn btn--ghost btn--sm"
                      type="button"
                      onClick={() => printReceipt(x.id)}
                    >
                      <Icon name="printer" className="icon--sm" />
                      Receipt
                    </button>
                  ),
                },
              ]),
        ]}
      />
    </InfoModal>
  ));
}
