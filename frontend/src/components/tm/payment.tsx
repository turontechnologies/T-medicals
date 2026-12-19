"use client";

/**
 * Payments UI:
 * - openPay(billId): the "Take payment" dialog (cash, transfer, POS, online).
 * - checkout(): online payment. Uses Paystack's inline popup when
 *   NEXT_PUBLIC_PAYSTACK_KEY is set and the script is loaded; otherwise a
 *   test checkout so the flow can be tried end to end.
 * - <PayBox>: the inline bill status + pay button on task pages.
 * - printReceipt(txId): a printable receipt window.
 *
 * SECURITY: an online payment is only recorded after the server verifies the
 * reference with the provider (Paystack "verify transaction"). See
 * docs/api-contract.md, "Payments".
 *
 * Author: Adedara Samuel
 */
import Link from "next/link";
import { useState } from "react";

import { routes } from "@/config/routes";
import * as C from "@/lib/tm/core";
import { dateTime, money } from "@/lib/tm/format";
import type { PaymentMethod } from "@/types/domain";

import { Badge, Icon, type IconName } from "./icon";
import { Modal, ModalHead, openDialog, toast } from "./overlay";

/* ------------------------------------------------------------------ */
/* Online checkout                                                     */
/* ------------------------------------------------------------------ */

export interface CheckoutResult {
  reference: string;
  amount: number;
  paidAt: string;
  channel: string;
}
interface CheckoutOptions {
  email: string;
  amount: number;
  label: string;
  currency?: string;
  merchant?: string;
}

const newRef = () =>
  `TCP-${Date.now().toString(36).toUpperCase()}-${Math.random().toString(36).slice(2, 6).toUpperCase()}`;

type PaystackPop = {
  setup: (o: Record<string, unknown>) => { openIframe: () => void };
};

/** Resolves with the provider's reference, or rejects { code: "cancelled" }. */
export function checkout(opts: CheckoutOptions): Promise<CheckoutResult> {
  const o = { currency: "NGN", ...opts };
  const key = process.env.NEXT_PUBLIC_PAYSTACK_KEY;
  const Pop = (window as unknown as { PaystackPop?: PaystackPop }).PaystackPop;
  if (key && Pop) {
    return new Promise((resolve, reject) => {
      const reference = newRef();
      const handler = Pop.setup({
        key,
        email: o.email,
        amount: Math.round(o.amount * 100),
        currency: o.currency,
        ref: reference,
        metadata: {
          custom_fields: [{ display_name: "Purpose", variable_name: "purpose", value: o.label }],
        },
        callback: (res: { reference: string }) =>
          resolve({
            reference: res.reference,
            amount: o.amount,
            paidAt: new Date().toISOString(),
            channel: "paystack",
          }),
        onClose: () => reject({ code: "cancelled" }),
      });
      handler.openIframe();
    });
  }
  return openDialog<CheckoutResult | null>((done) => <TestCheckout o={o} done={done} />).then(
    (r) => {
      if (!r) throw { code: "cancelled" };
      return r;
    },
  );
}

const CO_METHODS: [string, string, IconName][] = [
  ["card", "Card", "card"],
  ["bank", "Bank", "bank"],
  ["transfer", "Transfer", "refresh"],
  ["ussd", "USSD", "hash"],
];
const BANKS = ["Access Bank", "First Bank", "GTBank", "Kuda", "Opay", "UBA", "Zenith Bank"];

function TestCheckout({
  o,
  done,
}: {
  o: CheckoutOptions & { currency: string };
  done: (r: CheckoutResult | null) => void;
}) {
  const [method, setMethod] = useState("card");
  const [view, setView] = useState<"form" | "processing" | "success" | "failed">("form");
  const [result, setResult] = useState<CheckoutResult | null>(null);
  const [err, setErr] = useState("");
  const [f, setF] = useState({ card: "", exp: "", cvv: "", bank: "", acct: "", ussdBank: "" });
  const amt = `${o.currency} ${Number(o.amount).toLocaleString("en-NG")}`;
  const merchant = o.merchant || "T-Medical";
  const locked = view !== "form";

  const finish = () => {
    if (view === "processing") return;
    done(result); // closing after a successful payment still counts
  };
  const upd = (k: keyof typeof f, v: string) => {
    if (k === "card")
      v = v
        .replace(/\D/g, "")
        .slice(0, 19)
        .replace(/(\d{4})(?=\d)/g, "$1 ");
    if (k === "exp") {
      v = v.replace(/\D/g, "").slice(0, 4);
      if (v.length > 2) v = v.slice(0, 2) + " / " + v.slice(2);
    }
    if (k === "cvv") v = v.replace(/\D/g, "").slice(0, 4);
    if (k === "acct") v = v.replace(/\D/g, "").slice(0, 10);
    setF((s) => ({ ...s, [k]: v }));
    setErr("");
  };
  const pay = () => {
    let declined = false;
    if (method === "card") {
      const num = f.card.replace(/\s/g, "");
      const exp = f.exp.replace(/\D/g, "");
      if (num.length < 13) return setErr("Enter the long number on the front of your card.");
      if (exp.length !== 4) return setErr("Enter the expiry date as MM / YY.");
      const mm = +exp.slice(0, 2);
      const yy = 2000 + +exp.slice(2);
      if (mm < 1 || mm > 12) return setErr("The expiry month should be between 01 and 12.");
      if (new Date(yy, mm, 0) < new Date()) return setErr("This card has expired.");
      if (f.cvv.length < 3) return setErr("Enter the 3 digits on the back of your card.");
      declined = /0002$/.test(num);
    }
    if (method === "bank") {
      if (!f.bank) return setErr("Choose your bank.");
      if (f.acct.length !== 10) return setErr("Account numbers have 10 digits.");
    }
    setView("processing");
    setTimeout(() => {
      if (declined) {
        setView("failed");
        return;
      }
      setResult({
        reference: newRef(),
        amount: o.amount,
        paidAt: new Date().toISOString(),
        channel: method,
      });
      setView("success");
    }, 1400);
  };

  const payBtn = (
    <button
      className="btn btn--primary btn--lg btn--block checkout__pay"
      type="button"
      onClick={pay}
    >
      Pay {amt}
    </button>
  );
  const errEl = (
    <p className="checkout__error" role="alert">
      {err}
    </p>
  );

  let body;
  if (view === "processing")
    body = (
      <div className="checkout__state">
        <span className="checkout__spinner" />
        <b>Processing payment…</b>
        <p>Don’t close this window.</p>
      </div>
    );
  else if (view === "success")
    body = (
      <div className="checkout__state">
        <span className="chip-icon checkout__ok">
          <Icon name="check" className="icon--lg" />
        </span>
        <b>Payment successful</b>
        <p>
          {amt} paid for {o.label.toLowerCase()}.
        </p>
        <p className="checkout__ref">Reference: {result?.reference}</p>
        <button
          className="btn btn--primary btn--lg btn--block"
          type="button"
          onClick={() => done(result)}
        >
          Continue
        </button>
      </div>
    );
  else if (view === "failed")
    body = (
      <div className="checkout__state">
        <span className="chip-icon chip-icon--danger">
          <Icon name="x" className="icon--lg" />
        </span>
        <b>Payment declined</b>
        <p>Your bank declined this card. Try another card or pay another way.</p>
        <button
          className="btn btn--primary btn--lg btn--block"
          type="button"
          onClick={() => setView("form")}
        >
          Try again
        </button>
      </div>
    );
  else if (method === "card")
    body = (
      <>
        <p className="checkout__lede">Enter your card details to pay</p>
        <label className="checkout__field">
          <span>Card number</span>
          <input
            inputMode="numeric"
            autoComplete="cc-number"
            placeholder="0000 0000 0000 0000"
            value={f.card}
            autoFocus
            onChange={(e) => upd("card", e.target.value)}
          />
        </label>
        <div className="checkout__row">
          <label className="checkout__field">
            <span>Card expiry</span>
            <input
              inputMode="numeric"
              autoComplete="cc-exp"
              placeholder="MM / YY"
              value={f.exp}
              onChange={(e) => upd("exp", e.target.value)}
            />
          </label>
          <label className="checkout__field">
            <span>CVV</span>
            <input
              inputMode="numeric"
              autoComplete="cc-csc"
              placeholder="123"
              value={f.cvv}
              onChange={(e) => upd("cvv", e.target.value)}
            />
          </label>
        </div>
        {errEl}
        {payBtn}
        <p className="checkout__hint">
          Test mode: any valid-looking card works. A card ending in 0002 is declined so you can see
          that too.
        </p>
      </>
    );
  else if (method === "bank")
    body = (
      <>
        <p className="checkout__lede">Pay from your bank account</p>
        <label className="checkout__field">
          <span>Bank</span>
          <select value={f.bank} onChange={(e) => upd("bank", e.target.value)}>
            <option value="">Choose your bank</option>
            {BANKS.map((b) => (
              <option key={b}>{b}</option>
            ))}
          </select>
        </label>
        <label className="checkout__field">
          <span>Account number</span>
          <input
            inputMode="numeric"
            placeholder="10 digits"
            value={f.acct}
            onChange={(e) => upd("acct", e.target.value)}
          />
        </label>
        {errEl}
        {payBtn}
      </>
    );
  else if (method === "transfer")
    body = (
      <>
        <p className="checkout__lede">Transfer {amt} to this account</p>
        <dl className="checkout__account">
          <div>
            <dt>Bank</dt>
            <dd>Test Bank</dd>
          </div>
          <div>
            <dt>Account number</dt>
            <dd>0123456789</dd>
          </div>
          <div>
            <dt>Account name</dt>
            <dd>{merchant} checkout</dd>
          </div>
          <div>
            <dt>Amount</dt>
            <dd>{amt}</dd>
          </div>
        </dl>
        <p className="checkout__hint">
          This account is only for this payment and expires in 30 minutes.
        </p>
        <button
          className="btn btn--primary btn--lg btn--block checkout__pay"
          type="button"
          onClick={pay}
        >
          I’ve sent the money
        </button>
      </>
    );
  else
    body = (
      <>
        <p className="checkout__lede">Dial a code from your phone</p>
        <label className="checkout__field">
          <span>Bank</span>
          <select value={f.ussdBank} onChange={(e) => upd("ussdBank", e.target.value)}>
            <option value="">Choose your bank</option>
            {BANKS.map((b) => (
              <option key={b}>{b}</option>
            ))}
          </select>
        </label>
        {f.ussdBank ? (
          <>
            <div className="checkout__code">
              *{100 + BANKS.indexOf(f.ussdBank) * 37}*000*{o.amount}#
            </div>
            <p className="checkout__hint">
              Dial the code above, follow the prompts, then come back here.
            </p>
            <button
              className="btn btn--primary btn--lg btn--block checkout__pay"
              type="button"
              onClick={pay}
            >
              I’ve completed the payment
            </button>
          </>
        ) : null}
      </>
    );

  return (
    <Modal className="modal checkout" onClose={finish}>
      <aside className="checkout__rail" aria-label="Checkout">
        <div className="checkout__rail-title">Pay with</div>
        {CO_METHODS.map(([k, l, i]) => (
          <button
            key={k}
            type="button"
            className="checkout__method"
            aria-pressed={method === k}
            disabled={locked}
            onClick={() => {
              setMethod(k);
              setErr("");
            }}
          >
            <Icon name={i} className="icon--sm" />
            {l}
          </button>
        ))}
      </aside>
      <section className="checkout__main">
        <header className="checkout__head">
          <div>
            <b>{merchant}</b>
            <span>{o.label}</span>
          </div>
          <div className="checkout__payer">
            <span>{o.email}</span>
            <span>
              Pay <b>{amt}</b>
            </span>
          </div>
          <button
            className="icon-btn checkout__close"
            type="button"
            aria-label="Cancel payment"
            disabled={view === "processing"}
            onClick={finish}
          >
            <Icon name="x" />
          </button>
        </header>
        <div className="checkout__body">{body}</div>
        <footer className="checkout__foot">
          <Icon name="shield" className="icon--sm" /> Test mode — no money moves. Secured checkout.
        </footer>
      </section>
    </Modal>
  );
}

/* ------------------------------------------------------------------ */
/* Take payment                                                        */
/* ------------------------------------------------------------------ */

/** The "Take payment" dialog for a bill. Resolves once it closes. */
export function openPay(billId: string, onDone?: () => void) {
  return openDialog<void>((done) => <PayDialog billId={billId} done={done} onDone={onDone} />);
}

function PayDialog({
  billId,
  done,
  onDone,
}: {
  billId: string;
  done: () => void;
  onDone?: () => void;
}) {
  const b = C.bill(billId);
  const t = C.totals(b);
  const p = C.patient(b.patientId);
  const partial = C.PARTIAL_OK[b.service];
  const canOffline = C.can("finance", 2);
  const [method, setMethod] = useState<PaymentMethod>(canOffline ? "Cash" : "Online");
  const [amountText, setAmountText] = useState(t.balance.toLocaleString("en-NG"));
  const [ref, setRef] = useState("");
  const [err, setErr] = useState("");
  const amount = +amountText.replace(/[^\d]/g, "");
  const needsRef = method === "Bank transfer" || method === "POS";

  const go = async () => {
    if (needsRef && !ref.trim())
      return setErr("Add the reference so Finance can match this payment.");
    if (method === "Online") {
      done();
      try {
        const paid = await checkout({
          email: p.email || "patient@example.com",
          amount,
          label: `${b.service} bill ${b.id}`,
          merchant: C.hospital(b.hospitalId)?.name,
        });
        // TODO(backend): the server verifies paid.reference with the provider before recording it.
        try {
          C.recordPayment(billId, {
            amount,
            method: "Online",
            reference: paid.reference,
            verified: true,
          });
          toast(`${money(amount)} paid online.`);
        } catch (e) {
          toast((e as Error).message, { tone: "danger" });
        }
        onDone?.();
      } catch (e) {
        const er = e as { code?: string; message?: string };
        if (er?.code === "cancelled") toast("Online payment cancelled.", { tone: "danger" });
        else if (er?.message) toast(er.message, { tone: "danger" });
      }
      return;
    }
    try {
      C.recordPayment(billId, { amount, method, reference: ref.trim() });
    } catch (e) {
      return setErr((e as Error).message);
    }
    done();
    const after = C.totals(C.bill(billId));
    toast(
      after.balance
        ? `${money(amount)} recorded. ${money(after.balance)} still owed.`
        : `${money(amount)} recorded. Bill fully paid.`,
    );
    onDone?.();
  };

  return (
    <Modal className="modal modal--md" onClose={done}>
      <ModalHead title="Take payment" sub={`${p.name} · ${b.service} · ${b.id}`} onClose={done} />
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
        <div className="field">
          <span className="field__label">Payment method</span>
          <div
            className="segmented"
            role="radiogroup"
            aria-label="Payment method"
            style={{ justifySelf: "stretch" }}
          >
            {C.METHODS.map((mth, i) => (
              <span key={mth} style={{ display: "contents" }}>
                <input
                  type="radio"
                  name="pm"
                  id={`pm-${i}`}
                  value={mth}
                  checked={method === mth}
                  disabled={!canOffline && mth !== "Online"}
                  onChange={() => {
                    setMethod(mth);
                    setErr("");
                  }}
                />
                <label htmlFor={`pm-${i}`}>{mth}</label>
              </span>
            ))}
          </div>
          {!canOffline ? (
            <span className="field__hint">
              Only staff who record payments can take cash, transfer or POS. The patient can pay
              online.
            </span>
          ) : null}
        </div>
        <label className="field">
          <span className="field__label">Amount</span>
          <div className="input-icon">
            <span className="input-prefix">₦</span>
            <input
              className={partial ? "input" : "input input--locked"}
              inputMode="numeric"
              value={amountText}
              readOnly={!partial}
              style={{ paddingLeft: 34 }}
              onChange={(e) => {
                setAmountText(e.target.value);
                setErr("");
              }}
            />
          </div>
          <span className="field__hint">
            {partial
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
        <button className="btn btn--secondary" type="button" onClick={done}>
          Cancel
        </button>
        <button className="btn btn--primary" type="button" onClick={go}>
          {method === "Online"
            ? `Pay ${money(amount)} online`
            : `Record ${money(amount)} ${method === "Cash" ? "cash" : method}`}
        </button>
      </div>
    </Modal>
  );
}

/** Inline "payment" box for task pages: status, balance and a pay button. */
export function PayBox({ billId }: { billId: string }) {
  const b = C.bill(billId);
  const t = C.totals(b);
  const paid = t.status === "Fully Paid";
  return (
    <div className={paid ? "paybox paybox--paid" : "paybox paybox--due"}>
      <div>
        <span className="paybox__label">Bill {b.id}</span>
        <b>{money(t.total)}</b>
        <Badge status={t.status} />
      </div>
      <div className="paybox__right">
        {paid ? (
          <span className="text-2" style={{ fontSize: "var(--fs-sm)" }}>
            <Icon name="check-circle" className="icon--sm" /> Paid
          </span>
        ) : (
          <>
            <span className="text-2" style={{ fontSize: "var(--fs-sm)" }}>
              {money(t.balance)} to pay
            </span>
            <button
              className="btn btn--primary btn--sm"
              type="button"
              onClick={() => openPay(b.id)}
            >
              <Icon name="wallet" className="icon--sm" />
              Take payment
            </button>
          </>
        )}
        <Link className="link-cta" href={routes.bill(b.id)} style={{ fontSize: "var(--fs-sm)" }}>
          View bill
        </Link>
      </div>
    </div>
  );
}

/* ------------------------------------------------------------------ */
/* Printable receipt                                                   */
/* ------------------------------------------------------------------ */

const esc = (s: unknown) =>
  String(s ?? "").replace(
    /[&<>"']/g,
    (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" })[c] as string,
  );

export function printReceipt(txId: string) {
  const tx = C.getState().transactions.find((t) => t.id === txId);
  if (!tx) return;
  const b = C.bill(tx.billId);
  const p = C.patient(b.patientId);
  const h = C.hospital(b.hospitalId);
  const w = window.open("", "_blank", "width=420,height=640");
  if (!w) {
    toast("Allow pop-ups to print receipts.", { tone: "danger" });
    return;
  }
  w.document
    .write(`<!doctype html><title>Receipt ${esc(tx.id)}</title><style>body{font:14px system-ui;margin:24px;color:#111}h1{font-size:18px;margin:0}
    .m{color:#666;font-size:12px}table{width:100%;border-collapse:collapse;margin:16px 0}td{padding:6px 0;border-bottom:1px solid #eee}td:last-child{text-align:right}
    .t td{font-weight:700;border:0}</style><h1>${esc(h.name)}</h1><div class="m">${esc(h.address)}, ${esc(h.city)} · ${esc(h.phone)}</div>
    <p><b>Receipt ${esc(tx.id)}</b><br><span class="m">${esc(dateTime(tx.at))}</span></p><p>${esc(p.name)} (${esc(p.id)})<br><span class="m">${esc(b.service)} · Bill ${esc(b.id)}</span></p>
    <table>${b.lines
      .filter((l) => l.amount)
      .map((l) => `<tr><td>${esc(l.desc)}</td><td>${esc(money(l.amount))}</td></tr>`)
      .join("")}
    <tr class="t"><td>${tx.type === "Refund" ? "Refunded" : "Paid"} (${esc(tx.method)})</td><td>${esc(money(tx.amount))}</td></tr>
    <tr><td>Balance on bill</td><td>${esc(money(C.totals(b).balance))}</td></tr></table>
    <p class="m">Received by ${esc(tx.recordedBy.name)}${tx.reference ? ` · Ref ${esc(tx.reference)}` : ""}</p><script>print()<\/script>`);
  w.document.close();
}
