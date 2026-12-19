"use client";

/**
 * Form controls built on shadcn/ui (Base UI) and styled with the design's
 * `.select` / `.input` classes, so they look like the design but behave like
 * shadcn: Select, DatePicker (Popover + Calendar) and TimePicker.
 *
 * Inside a <Modal> popups portal into the dialog (see PortalHost in overlay.tsx).
 * Use these instead of native <select>, <input type="date"> and <input type="time">.
 *
 * Author: Adedara Samuel
 */
import type { ChangeEvent, CSSProperties, ReactNode } from "react";
import { useState } from "react";
import type { DropdownProps } from "react-day-picker";

import { Calendar } from "@/components/ui/calendar";
import { Popover, PopoverContent, PopoverTrigger } from "@/components/ui/popover";
import {
  Select as UiSelect,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import { cx } from "@/lib/tm/cx";

import { Icon } from "./icon";
import { usePortalHost } from "./overlay";

/* ------------------------------------------------------------------ */
/* Select                                                              */
/* ------------------------------------------------------------------ */

export type Option = string | { value: string; label: ReactNode; disabled?: boolean };
const norm = (o: Option) => (typeof o === "string" ? { value: o, label: o as ReactNode } : o);

/** Base UI can't use "" as an item value, so "All …" options map to this. */
const EMPTY = "__empty__";
const enc = (v: string) => (v === "" ? EMPTY : v);
const dec = (v: string) => (v === EMPTY ? "" : v);

export interface SelectProps {
  value: string;
  onChange: (value: string) => void;
  options: Option[];
  /** Shown when the value matches no option. */
  placeholder?: ReactNode;
  /** Extra design classes, e.g. "select--sm" or "fin-bar__period". */
  className?: string;
  style?: CSSProperties;
  invalid?: boolean;
  disabled?: boolean;
  id?: string;
  "aria-label"?: string;
}

export function Select({
  value,
  onChange,
  options,
  placeholder = "Select",
  className,
  style,
  invalid,
  disabled,
  id,
  "aria-label": ariaLabel,
}: SelectProps) {
  const container = usePortalHost();
  const opts = options.map(norm);
  const current = opts.find((o) => o.value === value);
  return (
    <UiSelect
      value={current ? enc(value) : null}
      onValueChange={(v) => onChange(dec(String(v ?? "")))}
      disabled={disabled}
    >
      <SelectTrigger
        id={id}
        aria-label={ariaLabel}
        aria-invalid={invalid || undefined}
        className={cx("select tm-select", invalid && "is-invalid", className)}
        style={style}
      >
        <SelectValue>
          {() => (current ? current.label : <span className="tm-select__ph">{placeholder}</span>)}
        </SelectValue>
      </SelectTrigger>
      <SelectContent container={container} alignItemWithTrigger={false} className="tm-select__pop">
        {opts.map((o) => (
          <SelectItem
            key={o.value}
            value={enc(o.value)}
            disabled={o.disabled}
            className="tm-select__item"
          >
            {o.label}
          </SelectItem>
        ))}
      </SelectContent>
    </UiSelect>
  );
}

/* ------------------------------------------------------------------ */
/* Dates                                                               */
/* ------------------------------------------------------------------ */

const pad = (n: number) => String(n).padStart(2, "0");
/** "YYYY-MM-DD" in local time (the format every date field stores). */
export const toISODate = (d: Date) =>
  `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
export const fromISODate = (s?: string) => {
  if (!s || !/^\d{4}-\d{2}-\d{2}/.test(s)) return undefined;
  const [y, m, d] = s.slice(0, 10).split("-").map(Number);
  return new Date(y, m - 1, d);
};

/** Month / year dropdowns inside the calendar, as shadcn Selects. */
function CalendarDropdown({
  options = [],
  value,
  onChange,
  "aria-label": ariaLabel,
}: DropdownProps) {
  return (
    <Select
      className="select--sm tm-cal__dd"
      aria-label={ariaLabel}
      value={String(value ?? "")}
      options={options.map((o) => ({
        value: String(o.value),
        label: o.label,
        disabled: o.disabled,
      }))}
      onChange={(v) =>
        onChange?.({ target: { value: v } } as unknown as ChangeEvent<HTMLSelectElement>)
      }
    />
  );
}

export interface DatePickerProps {
  /** "YYYY-MM-DD" or "". */
  value: string;
  onChange: (value: string) => void;
  min?: string;
  max?: string;
  placeholder?: string;
  className?: string;
  style?: CSSProperties;
  invalid?: boolean;
  disabled?: boolean;
  readOnly?: boolean;
  id?: string;
  "aria-label"?: string;
}

export function DatePicker({
  value,
  onChange,
  min,
  max,
  placeholder = "Pick a date",
  className,
  style,
  invalid,
  disabled,
  readOnly,
  id,
  "aria-label": ariaLabel,
}: DatePickerProps) {
  const container = usePortalHost();
  const [open, setOpen] = useState(false);
  const selected = fromISODate(value);
  const lo = fromISODate(min);
  const hi = fromISODate(max);
  const year = new Date().getFullYear();
  const label = selected
    ? selected.toLocaleDateString("en-GB", { day: "numeric", month: "short", year: "numeric" })
    : null;
  return (
    <Popover open={open} onOpenChange={(o) => !readOnly && setOpen(o)}>
      <PopoverTrigger
        id={id}
        disabled={disabled}
        aria-label={ariaLabel}
        aria-invalid={invalid || undefined}
        className={cx("input tm-picker", invalid && "is-invalid", !label && "is-empty", className)}
        style={style}
        render={<button type="button" />}
      >
        <Icon name="calendar" className="icon--sm" />
        <span>{label ?? placeholder}</span>
      </PopoverTrigger>
      <PopoverContent container={container} align="start" className="tm-cal">
        <Calendar
          mode="single"
          captionLayout="dropdown"
          selected={selected}
          defaultMonth={selected ?? hi ?? undefined}
          startMonth={lo ?? new Date(year - 110, 0)}
          endMonth={hi ?? new Date(year + 10, 11)}
          disabled={[...(lo ? [{ before: lo }] : []), ...(hi ? [{ after: hi }] : [])]}
          components={{ Dropdown: CalendarDropdown }}
          onSelect={(d) => {
            onChange(d ? toISODate(d) : "");
            setOpen(false);
          }}
        />
      </PopoverContent>
    </Popover>
  );
}

/* ------------------------------------------------------------------ */
/* Time                                                                */
/* ------------------------------------------------------------------ */

const fmt12 = (hhmm: string) => {
  const [h, m] = hhmm.split(":").map(Number);
  return `${h % 12 || 12}:${pad(m)} ${h < 12 ? "am" : "pm"}`;
};

/** Every `step` minutes across the day, "HH:mm" values with 12-hour labels. */
export function timeOptions(step = 15): Option[] {
  const out: Option[] = [];
  for (let m = 0; m < 1440; m += step) {
    const v = `${pad(Math.floor(m / 60))}:${pad(m % 60)}`;
    out.push({ value: v, label: fmt12(v) });
  }
  return out;
}

export function TimePicker({
  value,
  onChange,
  step = 15,
  ...rest
}: Omit<SelectProps, "options"> & { step?: number }) {
  return (
    <Select
      value={value}
      onChange={onChange}
      options={timeOptions(step)}
      placeholder="--:--"
      {...rest}
    />
  );
}
