"use client";

/**
 * SearchSelect: a select-like control whose list opens with a search box
 * (the design's `.ss`). Keyboard: arrows, Enter, Escape. The list floats in
 * the top layer (popover) so it also works inside a modal.
 *
 * Author: Adedara Samuel
 */
import { type ReactNode, useEffect, useLayoutEffect, useRef, useState } from "react";

import { cx } from "@/lib/tm/cx";

import { Icon } from "./icon";

export interface SearchSelectProps<T> {
  items: T[];
  value: string | null;
  onChange: (item: T) => void;
  itemKey: (item: T) => string;
  /** Text matched against the search box. */
  text: (item: T) => string;
  render: (item: T) => ReactNode;
  renderSelected?: (item: T) => ReactNode;
  /** Return a reason to show the item greyed out and unselectable. */
  disabled?: (item: T) => string | false | null | undefined;
  placeholder?: string;
  searchPlaceholder?: string;
  limit?: number;
  footer?: ReactNode;
  invalid?: boolean;
  /**
   * Server search: called as the user types; `items` are then shown as they come (no local
   * filtering). Pass `selectedItem` so the chosen item still shows when it drops out of `items`.
   */
  onSearch?: (q: string) => void;
  selectedItem?: T;
  loading?: boolean;
}

type PopEl = HTMLDivElement & { showPopover?: () => void; hidePopover?: () => void };

export function SearchSelect<T>({
  items,
  value,
  onChange,
  itemKey,
  text,
  render,
  renderSelected,
  disabled,
  placeholder = "Select",
  searchPlaceholder = "Search",
  limit = 50,
  footer,
  invalid,
  onSearch,
  selectedItem,
  loading = false,
}: SearchSelectProps<T>) {
  const [open, setOpen] = useState(false);
  const [q, setQ] = useState("");
  const [active, setActive] = useState(0);
  const wrap = useRef<HTMLDivElement>(null);
  const ctl = useRef<HTMLButtonElement>(null);
  const pop = useRef<PopEl>(null);
  const inp = useRef<HTMLInputElement>(null);
  const list = useRef<HTMLUListElement>(null);

  const selected = value
    ? (items.find((it) => itemKey(it) === value) ??
      (selectedItem && itemKey(selectedItem) === value ? selectedItem : undefined))
    : undefined;
  const query = q.trim().toLowerCase().replace(/\s+/g, " ");
  const all = items.filter(
    (it) =>
      !!onSearch ||
      !query ||
      text(it).toLowerCase().includes(query) ||
      text(it).toLowerCase().replace(/\s/g, "").includes(query.replace(/\s/g, "")),
  );
  const shown = all.slice(0, limit);
  const act = Math.min(active, Math.max(0, shown.length - 1));

  const place = () => {
    const p = pop.current;
    const c = ctl.current;
    if (!p || !c) return;
    const r = c.getBoundingClientRect();
    const vh = window.innerHeight;
    const h = Math.min(p.scrollHeight, 380);
    const below = vh - r.bottom - 12;
    const up = below < h && r.top > below;
    p.style.left = `${Math.round(r.left)}px`;
    p.style.width = `${Math.round(r.width)}px`;
    p.style.top = up
      ? `${Math.max(8, Math.round(r.top - h - 6))}px`
      : `${Math.round(r.bottom + 6)}px`;
    p.style.maxHeight = `${Math.max(180, (up ? r.top : below) - 12)}px`;
  };

  useLayoutEffect(() => {
    const p = pop.current;
    if (!p) return;
    if (open) {
      try {
        p.showPopover?.();
      } catch {
        /* already open */
      }
      place();
      inp.current?.focus();
    } else {
      try {
        p.hidePopover?.();
      } catch {
        /* already closed */
      }
    }
  }, [open]);

  useEffect(() => {
    if (!open) return;
    const onMove = () => place();
    const onDown = (e: PointerEvent) => {
      if (!wrap.current?.contains(e.target as Node) && !pop.current?.contains(e.target as Node))
        setOpen(false);
    };
    window.addEventListener("scroll", onMove, true);
    window.addEventListener("resize", onMove);
    document.addEventListener("pointerdown", onDown);
    return () => {
      window.removeEventListener("scroll", onMove, true);
      window.removeEventListener("resize", onMove);
      document.removeEventListener("pointerdown", onDown);
    };
  }, [open]);

  useEffect(() => {
    list.current?.querySelector(".is-active")?.scrollIntoView({ block: "nearest" });
  }, [act, open]);

  const openList = () => {
    setQ("");
    onSearch?.("");
    setActive(
      Math.max(
        0,
        items.findIndex((it) => itemKey(it) === value),
      ),
    );
    setOpen(true);
  };
  const close = (focus = true) => {
    setOpen(false);
    if (focus) ctl.current?.focus();
  };
  const pick = (i: number) => {
    const it = shown[i];
    if (!it || (disabled && disabled(it))) return;
    onChange(it);
    close();
  };

  return (
    <div className="ss" ref={wrap}>
      <button
        ref={ctl}
        type="button"
        className={cx("ss__control", invalid && "is-invalid")}
        aria-haspopup="listbox"
        aria-expanded={open}
        onClick={() => (open ? close() : openList())}
      >
        <span className="ss__value">
          {selected ? (
            renderSelected ? (
              renderSelected(selected)
            ) : (
              render(selected)
            )
          ) : (
            <span className="ss__ph">{placeholder}</span>
          )}
        </span>
        <Icon name="chevron-down" className="icon--sm ss__chev" />
      </button>
      <div className="ss__pop ss__pop--float" ref={pop} popover="manual" hidden={!open}>
        <div className="input-icon ss__search">
          <Icon name="search" className="icon--sm" />
          <input
            ref={inp}
            className="input"
            type="text"
            autoComplete="off"
            placeholder={searchPlaceholder}
            aria-label={searchPlaceholder}
            value={q}
            onChange={(e) => {
              setQ(e.target.value);
              onSearch?.(e.target.value);
              setActive(0);
            }}
            onKeyDown={(e) => {
              if (e.key === "ArrowDown") {
                e.preventDefault();
                setActive(Math.min(shown.length - 1, act + 1));
              }
              if (e.key === "ArrowUp") {
                e.preventDefault();
                setActive(Math.max(0, act - 1));
              }
              if (e.key === "Enter") {
                e.preventDefault();
                pick(act);
              }
              if (e.key === "Escape") {
                e.preventDefault();
                e.stopPropagation();
                close();
              }
            }}
          />
        </div>
        <ul className="ss__list" role="listbox" ref={list} onMouseDown={(e) => e.preventDefault()}>
          {shown.length ? (
            shown.map((it, i) => {
              const why = disabled ? disabled(it) : null;
              const isSel = itemKey(it) === value;
              return (
                <li
                  key={itemKey(it)}
                  role="option"
                  aria-selected={isSel}
                  aria-disabled={why ? true : undefined}
                  className={cx(
                    "ss__opt",
                    i === act && "is-active",
                    isSel && "is-selected",
                    !!why && "is-disabled",
                  )}
                  onClick={() => pick(i)}
                >
                  {render(it)}
                  {why ? (
                    <span className="ss__why">{why}</span>
                  ) : isSel ? (
                    <Icon name="check" className="icon--sm ss__tick" />
                  ) : null}
                </li>
              );
            })
          ) : loading ? (
            <li className="ss__empty">Searching…</li>
          ) : (
            <li className="ss__empty">{q ? <>No match for “{q}”</> : "Nothing to show"}</li>
          )}
          {all.length > shown.length ? (
            <li className="ss__empty">
              {all.length - shown.length} more. Keep typing to narrow it down.
            </li>
          ) : null}
        </ul>
        {footer ? <div className="ss__foot">{footer}</div> : null}
      </div>
    </div>
  );
}
