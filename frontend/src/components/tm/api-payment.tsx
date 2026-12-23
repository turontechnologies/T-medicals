"use client";

/**
 * Payments against the real API (contract §9.4, §9.5, §9.10):
 * - payBill(billId): the "Take payment" dialog. Cash, Bank transfer and POS are recorded
 *   with POST /bills/{id}/payments; Online runs initialize → Paystack popup → verify.
 * - printReceipt(receipt): the printable receipt, from the server's Receipt.
 * - MONEY_KEYS: the cache keys a payment, refund or cancellation changes (§17).
 *
 * SECURITY: the browser never decides that an online payment happened. It only hands the
 * Paystack reference to /payments/online/verify, and the server checks it with Paystack.
 *
 * Author: Adedara Samuel
 */
import { useState } from "react";

import { useBill } from "@/hooks/queries/use-patients";
import { ApiError } from "@/lib/api/api-error";
import { runApi } from "@/lib/api/run";
import { queryKeys } from "@/lib/query/query-keys";
import { getQueryClient } from "@/lib/query/query-client";
import { dateTime, money } from "@/lib/tm/format";
import { billsService } from "@/services/bills.service";
import type { ApiBill, PaymentResult, Receipt } from "@/types/api-models";
import type { PaymentMethod } from "@/types/domain";

import { Icon } from "./icon";
import { Modal, ModalHead, openDialog, toast } from "./overlay";

/** Everything a payment, refund or cancellation can change (contract §17). */
export const MONEY_KEYS = [
  queryKeys.bills.all,
  queryKeys.transactions.all,
  queryKeys.patients.all,
  queryKeys.consultations.all,
  queryKeys.pharmacyTasks.all,
  queryKeys.labTasks.all,
  queryKeys.dashboard.all,
  queryKeys.finance.all,
];

const invalidateMoney = () =>
  Promise.all(MONEY_KEYS.map((queryKey) => getQueryClient().invalidateQueries({ queryKey })));

/** Set once the server answers 503 to initialize: this server has no Paystack keys. */
const online = { unavailable: false };
const markOnlineUnavailable = () => {
  online.unavailable = true;
};

const OFFLINE: Exclude<PaymentMethod, "Online">[] = ["Cash", "Bank transfer", "POS"];

/** The "Take payment" dialog. Resolves with the payment result, or null when closed. */
export function payBill(billId: string) {
  return openDialog<PaymentResult | null>((done) => <PayDialog billId={billId} done={done} />);
}

function PayDialog({ billId, done }: { billId: string; done: (r: PaymentResult | null) => void }) {
  const q = useBill(billId);
  const b = q.data;
  if (!b)
    return (
      <Modal className="modal modal--md" onClose={() => done(null)}>
        <ModalHead title="Take payment" sub={`Bill ${billId}`} onClose={() => done(null)} />
        <div className="modal__body">
          {q.isError ? (
            <p className="field__error">{ApiError.from(q.error).message}</p>
          ) : (
            <div className="stack" style={{ "--gap": "10px" } as React.CSSProperties}>
              <span className="bone" style={{ display: "block", height: 14, width: "70%" }} />
              <span className="bone" style={{ display: "block", height: 14, width: "45%" }} />
              <span className="bone" style={{ display: "block", height: 40 }} />
            </div>
          )}
        </div>
      </Modal>
    );
  return <PayForm b={b} done={done} />;
}

function PayForm({ b, done }: { b: ApiBill; done: (r: PaymentResult | null) => void }) {
  const t = b.totals;
  const [onlineOff, setOnlineOff] = useState(online.unavailable);
  const methods: PaymentMethod[] = [
    ...(b.can.payOffline ? OFFLINE : []),
    ...(onlineOff ? [] : (["Online"] as const)),
  ];
  const [method, setMethod] = useState<PaymentMethod | undefined>(methods[0]);
  const [amountText, setAmountText] = useState(t.balance.toLocaleString("en-NG"));
  const [ref, setRef] = useState("");
  const [err, setErr] = useState("");
  const [busy, setBusy] = useState<"" | "saving" | "online" | "verifying">("");
  const amount = +amountText.replace(/[^\d]/g, "");
  const needsRef = method === "Bank transfer" || method === "POS";
  const close = () => !busy && done(null);

  async function recordOffline(m: Exclude<PaymentMethod, "Online">) {
    if (needsRef && !ref.trim())
      return setErr("Add the reference so Finance can match this payment.");
    setBusy("saving");
    const r = await runApi(
      () => billsService.pay(b.id, { amount, method: m, reference: ref.trim() || undefined }),
      {
        invalidate: MONEY_KEYS,
        success: (x) =>
          x.bill.totals.balance
            ? `${money(amount)} recorded. ${money(x.bill.totals.balance)} still owed.`
            : `${money(amount)} recorded. Bill fully paid.`,
        onFieldErrors: (f) => setErr(Object.values(f)[0]),
        onError: (e) => setErr(e.message),
      },
    );
    setBusy("");
    if (r) done(r);
  }

  async function payOnline() {
    setBusy("online");
    let init;
    try {
      init = await billsService.initOnline(b.id, amount);
    } catch (e) {
      const ae = ApiError.from(e);
      setBusy("");
      if (ae.status === 503) {
        markOnlineUnavailable();
        setOnlineOff(true);
        setMethod(b.can.payOffline ? "Cash" : undefined);
      }
      return setErr(ae.isValidation ? Object.values(ae.fieldErrors!)[0] : ae.message);
    }
    try {
      await paystackPopup(init.publicKey, init.accessCode);
    } catch {
      setBusy("");
      toast("Online payment cancelled.", { tone: "danger" });
      return;
    }
    setBusy("verifying");
    const r = await verify(init.reference);
    setBusy("");
    if (r) done(r);
  }

  /** Verify with the server; 202 means Paystack hasn't confirmed yet, so poll (every 3 s, up to 30 s). */
  async function verify(reference: string): Promise<PaymentResult | null> {
    for (let i = 0; i < 10; i++) {
      try {
        const res = await billsService.verifyOnline(reference);
        if (res.status !== 202) {
          await invalidateMoney();
          toast(res.message || `${money(amount)} paid online.`);
          return res.data as PaymentResult;
        }
      } catch (e) {
        const ae = ApiError.from(e);
        await invalidateMoney();
        setErr(ae.message);
        return null;
      }
      await new Promise((r) => setTimeout(r, 3000));
    }
    setErr("Paystack hasn’t confirmed this payment yet. It will show on the bill once it does.");
    await invalidateMoney();
    return null;
  }

  const submit = () => {
    setErr("");
    if (!method) return;
    if (!amount) return setErr("Enter the amount received.");
    if (method === "Online") return void payOnline();
    return void recordOffline(method);
  };

  return (
    <Modal className="modal modal--md" onClose={close}>
      <ModalHead
        title="Take payment"
        sub={`${b.patient.name} · ${b.service} · ${b.id}`}
        onClose={close}
      />
      <div className="modal__body form-grid">
        <div className="pay-sum">
          {b.lines
            .filter((l) => l.amount > 0)
            .map((l, i) => (
              <div key={i}>
                <span>{l.desc}</span>
                <b>{money(l.amount)}</b>
              </div>
            ))}
          <div className="pay-sum__total">
            <span>Total</span>
            <b>{money(t.total)}</b>
          </div>
          {t.net ? (
            <div>
              <span>Already paid</span>
              <b>−{money(t.net)}</b>
            </div>
          ) : null}
          <div className="pay-sum__due">
            <span>Balance due</span>
            <b>{money(t.balance)}</b>
          </div>
        </div>
        {methods.length ? (
          <div className="field">
            <span className="field__label">Payment method</span>
            <div
              className="segmented"
              role="radiogroup"
              aria-label="Payment method"
              style={{ justifySelf: "stretch" }}
            >
              {methods.map((mth, i) => (
                <span key={mth} style={{ display: "contents" }}>
                  <input
                    type="radio"
                    name="pm"
                    id={`apm-${i}`}
                    value={mth}
                    checked={method === mth}
                    disabled={!!busy}
                    onChange={() => {
                      setMethod(mth);
                      setErr("");
                    }}
                  />
                  <label htmlFor={`apm-${i}`}>{mth}</label>
                </span>
              ))}
            </div>
            {!b.can.payOffline ? (
              <span className="field__hint">
                Only staff who record payments can take cash, transfer or POS. The patient can pay
                online.
              </span>
            ) : null}
          </div>
        ) : (
          <p className="callout callout--warning">
            <Icon name="alert" className="icon--sm" /> Online payments aren’t set up yet, and your
            role can’t record cash, transfer or POS payments.
          </p>
        )}
        <label className="field">
          <span className="field__label">Amount</span>
          <div className="input-icon">
            <span className="input-prefix">₦</span>
            <input
              className={b.partialAllowed ? "input" : "input input--locked"}
              inputMode="numeric"
              value={amountText}
              readOnly={!b.partialAllowed || !!busy}
              style={{ paddingLeft: 34 }}
              onChange={(e) => {
                setAmountText(e.target.value);
                setErr("");
              }}
            />
          </div>
          <span className="field__hint">
            {b.partialAllowed
              ? "Part payments are allowed. The service starts once the bill is fully paid."
              : `${b.service} bills must be paid in full.`}
          </span>
        </label>
        {needsRef ? (
          <label className="field">
            <span className="field__label">
              {method === "POS" ? "POS terminal reference" : "Transfer reference"}
            </span>
            <input
              className="input"
              placeholder={method === "POS" ? "e.g. 004417" : "e.g. FT26344XYZ"}
              value={ref}
              disabled={!!busy}
              onChange={(e) => {
                setRef(e.target.value);
                setErr("");
              }}
            />
          </label>
        ) : null}
        <span className="field__error">{err}</span>
      </div>
      <div className="modal__foot">
        <button className="btn btn--secondary" type="button" disabled={!!busy} onClick={close}>
          Cancel
        </button>
        <button
          className="btn btn--primary"
          type="button"
          disabled={!method || !!busy}
          onClick={submit}
        >
          {busy === "saving"
            ? "Recording…"
            : busy === "online"
              ? "Opening checkout…"
              : busy === "verifying"
                ? "Confirming payment…"
                : method === "Online"
                  ? `Pay ${money(amount)} online`
                  : `Record ${money(amount)} ${method === "Cash" ? "cash" : (method ?? "")}`}
        </button>
      </div>
    </Modal>
  );
}

/* ------------------------------------------------------------------ */
/* Paystack inline popup                                               */
/* ------------------------------------------------------------------ */

type PaystackPopV2 = new () => {
  resumeTransaction: (
    accessCode: string,
    cb: {
      onSuccess?: (t: { reference: string }) => void;
      onCancel?: () => void;
      onError?: (e: unknown) => void;
    },
  ) => void;
};

let paystackScript: Promise<void> | null = null;
function loadPaystack(): Promise<void> {
  if ((window as unknown as { PaystackPop?: unknown }).PaystackPop) return Promise.resolve();
  paystackScript ??= new Promise((resolve, reject) => {
    const s = document.createElement("script");
    s.src = "https://js.paystack.co/v2/inline.js";
    s.async = true;
    s.onload = () => resolve();
    s.onerror = () => {
      paystackScript = null;
      reject(new Error("We couldn’t load Paystack. Check your connection and try again."));
    };
    document.head.appendChild(s);
  });
  return paystackScript;
}

/** Opens the transaction the server initialized. Resolves on success, rejects on cancel. */
async function paystackPopup(_publicKey: string, accessCode: string): Promise<void> {
  await loadPaystack();
  const Pop = (window as unknown as { PaystackPop: PaystackPopV2 }).PaystackPop;
  return new Promise((resolve, reject) => {
    new Pop().resumeTransaction(accessCode, {
      onSuccess: () => resolve(),
      onCancel: () => reject(new Error("cancelled")),
      onError: (e) => reject(e),
    });
  });
}

/* ------------------------------------------------------------------ */
/* Receipt                                                             */
/* ------------------------------------------------------------------ */

const esc = (s: unknown) =>
  String(s ?? "").replace(
    /[&<>"']/g,
    (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" })[c] as string,
  );

/** Open a printable receipt window from the server's Receipt (§9.4, §9.10). */
export function printReceipt(r: Receipt) {
  const w = window.open("", "_blank", "width=420,height=640");
  if (!w) {
    toast("Allow pop-ups to print receipts.", { tone: "danger" });
    return;
  }
  w.document
    .write(`<!doctype html><title>Receipt ${esc(r.transactionId)}</title><style>body{font:14px system-ui;margin:24px;color:#111}h1{font-size:18px;margin:0}
    .m{color:#666;font-size:12px}table{width:100%;border-collapse:collapse;margin:16px 0}td{padding:6px 0;border-bottom:1px solid #eee}td:last-child{text-align:right}
    .t td{font-weight:700;border:0}</style><h1>${esc(r.hospital.name)}</h1><div class="m">${esc(r.hospital.address)} · ${esc(r.hospital.phone)}</div>
    <p><b>Receipt ${esc(r.transactionId)}</b><br><span class="m">${esc(dateTime(r.at))}</span></p><p>${esc(r.patient.name)} (${esc(r.patient.id)})<br><span class="m">${esc(r.service)} · Bill ${esc(r.billId)}</span></p>
    <table>${r.lines
      .filter((l) => l.amount)
      .map((l) => `<tr><td>${esc(l.desc)}</td><td>${esc(money(l.amount))}</td></tr>`)
      .join("")}
    <tr class="t"><td>Paid (${esc(r.method)})</td><td>${esc(money(r.amount))}</td></tr>
    <tr><td>Balance on bill</td><td>${esc(money(r.balanceAfter))}</td></tr></table>
    <p class="m">Received by ${esc(r.recordedBy.name)}${r.reference ? ` · Ref ${esc(r.reference)}` : ""}</p><script>print()<\/script>`);
  w.document.close();
}

/** Fetch a transaction's receipt and print it (the reprint button). */
export async function reprintReceipt(txId: string) {
  const r = await runApi(() => billsService.receipt(txId), { success: false });
  if (r) printReceipt(r);
}
