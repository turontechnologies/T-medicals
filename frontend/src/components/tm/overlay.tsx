"use client";

/**
 * Dialogs and toasts.
 *
 * - <Modal>: a native <dialog class="modal"> opened with showModal() (top
 *   layer, focus trap and Escape for free), styled by tmedical.css.
 * - openDialog(render): promise-based dialogs from anywhere (event handlers,
 *   not just components). <OverlayHost/> in the app layout renders them.
 * - confirm(), ask(): the design's confirmation and "give a reason" prompts.
 * - toast(text, { tone }): bottom notifications, shown above open dialogs.
 *
 * Author: Adedara Samuel
 */
import { cx } from "@/lib/tm/cx";
import {
  type FormEvent,
  type MouseEvent,
  type ReactNode,
  createContext,
  useContext,
  useEffect,
  useRef,
  useState,
  useSyncExternalStore,
} from "react";

import { Icon, type IconName } from "./icon";

/* ------------------------------------------------------------------ */
/* Modal                                                               */
/* ------------------------------------------------------------------ */

export function Modal({
  className = "modal",
  onClose,
  closeOnBackdrop = true,
  children,
}: {
  className?: string;
  onClose: () => void;
  closeOnBackdrop?: boolean;
  children: ReactNode;
}) {
  const ref = useRef<HTMLDialogElement>(null);
  const [host, setHost] = useState<HTMLDialogElement | null>(null);
  useEffect(() => {
    const d = host;
    if (!d) return;
    ref.current = d;
    if (!d.open) d.showModal();
    const focusable = d.querySelector<HTMLElement>(
      "[autofocus], input:not([type=hidden]):not([readonly]), select, textarea",
    );
    focusable?.focus();
    return () => {
      if (d.open) d.close();
    };
  }, [host]);
  return (
    <dialog
      ref={setHost}
      className={className}
      onCancel={(e) => {
        e.preventDefault();
        onClose();
      }}
      onClick={(e: MouseEvent<HTMLDialogElement>) => {
        if (closeOnBackdrop && e.target === ref.current) onClose();
      }}
    >
      <PortalHost.Provider value={host}>{children}</PortalHost.Provider>
    </dialog>
  );
}

/**
 * Where popups (shadcn Select, date picker) portal to. Inside a modal <dialog>
 * this is the dialog itself: the page behind a modal is inert, so a popup
 * portalled to <body> could not be clicked.
 */
export const PortalHost = createContext<HTMLElement | null>(null);
export const usePortalHost = () => useContext(PortalHost) ?? undefined;

export function ModalHead({
  title,
  sub,
  onClose,
}: {
  title: ReactNode;
  sub?: ReactNode;
  onClose?: () => void;
}) {
  return (
    <div className="modal__head">
      <div>
        <h2 className="modal__title">{title}</h2>
        {sub ? <p className="modal__sub">{sub}</p> : null}
      </div>
      {onClose ? (
        <button className="icon-btn" type="button" aria-label="Close" onClick={onClose}>
          <Icon name="x" />
        </button>
      ) : null}
    </div>
  );
}

/* ------------------------------------------------------------------ */
/* Imperative dialog host                                              */
/* ------------------------------------------------------------------ */

type Entry = { id: number; node: ReactNode };
let entries: Entry[] = [];
let seq = 0;
const dialogListeners = new Set<() => void>();
const emitDialogs = () => dialogListeners.forEach((l) => l());

/** Render a dialog from anywhere. `done(value)` closes it and resolves the promise. */
export function openDialog<T = void>(render: (done: (value: T) => void) => ReactNode): Promise<T> {
  return new Promise<T>((resolve) => {
    const id = ++seq;
    const done = (value: T) => {
      entries = entries.filter((e) => e.id !== id);
      emitDialogs();
      resolve(value);
    };
    entries = [...entries, { id, node: render(done) }];
    emitDialogs();
  });
}
export const closeAllDialogs = () => {
  entries = [];
  emitDialogs();
};

/* ------------------------------------------------------------------ */
/* Toasts                                                              */
/* ------------------------------------------------------------------ */

type Toast = { id: number; text: string; tone: "success" | "danger"; leaving?: boolean };
let toasts: Toast[] = [];
const toastListeners = new Set<() => void>();
const emitToasts = () => toastListeners.forEach((l) => l());

/** toast("Notice sent", { tone: "success" | "danger", duration: 3500 }) */
export function toast(text: string, o: { tone?: "success" | "danger"; duration?: number } = {}) {
  const id = ++seq;
  toasts = [...toasts, { id, text, tone: o.tone || "success" }];
  emitToasts();
  setTimeout(() => {
    toasts = toasts.map((t) => (t.id === id ? { ...t, leaving: true } : t));
    emitToasts();
    setTimeout(() => {
      toasts = toasts.filter((t) => t.id !== id);
      emitToasts();
    }, 220);
  }, o.duration || 3500);
}

const subscribeDialogs = (fn: () => void) => {
  dialogListeners.add(fn);
  return () => {
    dialogListeners.delete(fn);
  };
};
const subscribeToasts = (fn: () => void) => {
  toastListeners.add(fn);
  return () => {
    toastListeners.delete(fn);
  };
};

/** Mount once (app layout). Renders imperative dialogs and the toast stack. */
export function OverlayHost() {
  const list = useSyncExternalStore(
    subscribeDialogs,
    () => entries,
    () => entries,
  );
  const items = useSyncExternalStore(
    subscribeToasts,
    () => toasts,
    () => toasts,
  );
  const box = useRef<HTMLDivElement>(null);
  useEffect(() => {
    // Re-show as a popover so toasts sit above any open modal (both live in the top layer)
    const el = box.current as
      (HTMLDivElement & { showPopover?: () => void; hidePopover?: () => void }) | null;
    if (!el || !el.showPopover || !items.length) return;
    try {
      if (el.matches(":popover-open")) el.hidePopover?.();
      el.showPopover();
    } catch {
      /* not supported */
    }
  }, [items.length]);
  return (
    <>
      {list.map((e) => (
        <DialogSlot key={e.id}>{e.node}</DialogSlot>
      ))}
      <div className="toasts" role="status" aria-live="polite" ref={box} popover="manual">
        {items.map((t) => (
          <div key={t.id} className={cx("toast", `toast--${t.tone}`, t.leaving && "is-leaving")}>
            <Icon name={t.tone === "danger" ? "x-circle" : "check-circle"} />
            <span>{t.text}</span>
          </div>
        ))}
      </div>
    </>
  );
}
function DialogSlot({ children }: { children: ReactNode }) {
  return <>{children}</>;
}

/* ------------------------------------------------------------------ */
/* confirm()                                                           */
/* ------------------------------------------------------------------ */

export interface ConfirmOptions {
  title?: string;
  text?: string;
  confirmLabel?: string;
  cancelLabel?: string;
  tone?: "danger";
}

/** await confirm({ title, text, confirmLabel, tone: "danger" }) -> true | false */
export function confirm(o: ConfirmOptions = {}): Promise<boolean> {
  return openDialog<boolean>((done) => (
    <Modal className="modal modal--sm" onClose={() => done(false)}>
      <div className="modal__head">
        <div>
          <h2 className="modal__title">{o.title || "Are you sure?"}</h2>
          {o.text ? <p className="modal__sub">{o.text}</p> : null}
        </div>
      </div>
      <div className="modal__foot" style={{ borderTop: 0, paddingTop: 20 }}>
        <button className="btn btn--secondary" type="button" autoFocus onClick={() => done(false)}>
          {o.cancelLabel || "Cancel"}
        </button>
        <button
          className={`btn ${o.tone === "danger" ? "btn--danger" : "btn--primary"}`}
          type="button"
          onClick={() => done(true)}
        >
          {o.confirmLabel || "Confirm"}
        </button>
      </div>
    </Modal>
  ));
}

/* ------------------------------------------------------------------ */
/* ask(): a reason prompt, optionally with radio options               */
/* ------------------------------------------------------------------ */

export interface AskOptions {
  title: string;
  text?: string;
  /** Text field label, or false for no text field. */
  label?: string | false;
  placeholder?: string;
  confirm?: string;
  tone?: "danger";
  required?: boolean;
  options?: { value: string; label: string }[];
  optionsLabel?: string;
}

/** await ask({ title, text, label, placeholder, confirm, tone, options }) -> { text, option } | null */
export function ask(o: AskOptions): Promise<{ text: string; option: string | null } | null> {
  return openDialog((done) => <AskDialog o={o} done={done} />);
}

function AskDialog({
  o,
  done,
}: {
  o: AskOptions;
  done: (v: { text: string; option: string | null } | null) => void;
}) {
  const [text, setText] = useState("");
  const [option, setOption] = useState<string | null>(o.options?.[0]?.value ?? null);
  const [err, setErr] = useState("");
  const submit = (e: FormEvent) => {
    e.preventDefault();
    if (o.label !== false && !text.trim() && o.required !== false) {
      setErr("This is needed for the audit trail.");
      return;
    }
    done({ text: text.trim(), option });
  };
  return (
    <Modal className="modal modal--sm" onClose={() => done(null)} closeOnBackdrop={false}>
      <form onSubmit={submit} style={{ display: "contents" }}>
        <ModalHead title={o.title} sub={o.text} onClose={() => done(null)} />
        <div className="modal__body form-grid">
          {o.options ? (
            <div className="field">
              <span className="field__label">{o.optionsLabel || "Choose"}</span>
              <div className="radio-list">
                {o.options.map((op) => (
                  <label key={op.value}>
                    <input
                      className="radio"
                      type="radio"
                      name="opt"
                      value={op.value}
                      checked={option === op.value}
                      onChange={() => setOption(op.value)}
                    />{" "}
                    {op.label}
                  </label>
                ))}
              </div>
            </div>
          ) : null}
          {o.label !== false ? (
            <label className="field">
              <span className="field__label">{o.label || "Reason"}</span>
              <textarea
                className="input textarea"
                placeholder={o.placeholder || ""}
                style={{ minHeight: 90 }}
                maxLength={300}
                value={text}
                autoFocus
                onChange={(e) => {
                  setText(e.target.value);
                  setErr("");
                }}
              />
              <span className="field__error">{err}</span>
            </label>
          ) : null}
        </div>
        <div className="modal__foot">
          <button className="btn btn--secondary" type="button" onClick={() => done(null)}>
            Cancel
          </button>
          <button
            className={`btn ${o.tone === "danger" ? "btn--danger" : "btn--primary"}`}
            type="submit"
          >
            {o.confirm || "Confirm"}
          </button>
        </div>
      </form>
    </Modal>
  );
}

/* ------------------------------------------------------------------ */
/* Dropdown menu wrapper                                               */
/* ------------------------------------------------------------------ */

/**
 * <MenuWrap label=... icon=...> renders the design's `.menu-wrap` with a
 * toggle button and a `.menu` that closes on outside click, Escape, or after
 * an item is chosen.
 */
export function MenuWrap({
  button,
  buttonClass = "btn btn--secondary",
  ariaLabel,
  menuClass = "menu",
  children,
  style,
}: {
  button: ReactNode;
  buttonClass?: string;
  ariaLabel?: string;
  menuClass?: string;
  children: (close: () => void) => ReactNode;
  style?: React.CSSProperties;
}) {
  const [open, setOpen] = useState(false);
  const wrap = useRef<HTMLDivElement>(null);
  useEffect(() => {
    if (!open) return;
    const onDown = (e: PointerEvent) => {
      if (!wrap.current?.contains(e.target as Node)) setOpen(false);
    };
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape") setOpen(false);
    };
    document.addEventListener("pointerdown", onDown);
    document.addEventListener("keydown", onKey);
    return () => {
      document.removeEventListener("pointerdown", onDown);
      document.removeEventListener("keydown", onKey);
    };
  }, [open]);
  return (
    <div className="menu-wrap" ref={wrap} style={style}>
      <button
        className={buttonClass}
        type="button"
        aria-expanded={open}
        aria-label={ariaLabel}
        onClick={() => setOpen((v) => !v)}
      >
        {button}
      </button>
      <div className={menuClass} hidden={!open}>
        {open ? children(() => setOpen(false)) : null}
      </div>
    </div>
  );
}

export function MenuItem({
  icon,
  danger,
  onClick,
  children,
  disabled,
}: {
  icon?: IconName;
  danger?: boolean;
  onClick: () => void;
  children: ReactNode;
  disabled?: boolean;
}) {
  return (
    <button
      className={cx("menu__item", danger && "menu__item--danger")}
      type="button"
      onClick={onClick}
      disabled={disabled}
    >
      {icon ? <Icon name={icon} className="icon--sm" /> : null}
      {children}
    </button>
  );
}
