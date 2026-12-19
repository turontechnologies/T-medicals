/**
 * Formatting and small browser helpers shared by every screen.
 * Money is always whole Naira; dates come in as ISO strings.
 *
 * Author: Adedara Samuel
 */

import { day, now } from "./core";

export const format = {
  /** "₦12,500" */
  naira: (n: number | null | undefined, opts: Intl.NumberFormatOptions = {}) =>
    "₦" + Number(n || 0).toLocaleString("en-NG", { maximumFractionDigits: 2, ...opts }),
  /** "November 9, 2026" (long) or "Nov 9, 2026" (short) */
  date: (d: string | number | Date, style: "long" | "short" = "long") =>
    new Date(d).toLocaleDateString(
      "en-US",
      style === "long"
        ? { year: "numeric", month: "long", day: "numeric" }
        : { year: "numeric", month: "short", day: "numeric" },
    ),
  /** "9 November 2026" */
  dayMonth: (d: string | number | Date, month: "long" | "short" = "long") => {
    const x = new Date(d);
    return `${x.getDate()} ${x.toLocaleString("en-US", { month })} ${x.getFullYear()}`;
  },
  /** Axis-friendly: ₦250k, ₦1.2m */
  nairaCompact: (n: number) => {
    const a = Math.abs(n);
    const v =
      a >= 1e6
        ? +(n / 1e6).toFixed(1) + "m"
        : a >= 1e3
          ? +(n / 1e3).toFixed(1) + "k"
          : String(Math.round(n));
    return "₦" + v;
  },
  /** "12-November-2026" */
  stamp: (d: string | number | Date = new Date()) => {
    const x = new Date(d);
    return `${x.getDate()}-${x.toLocaleString("en-US", { month: "long" })}-${x.getFullYear()}`;
  },
};

/** "Good morning, Adedara": uses the first name and the viewer's local time. */
export function greeting(name?: string, d = new Date()) {
  const h = d.getHours();
  const part = h < 12 ? "morning" : h < 17 ? "afternoon" : "evening";
  const first = String(name || "")
    .trim()
    .split(/\s+/)[0];
  return first ? `Good ${part}, ${first}` : `Good ${part}`;
}

export const initials = (name?: string) =>
  String(name || "")
    .split(/\s+/)
    .filter(Boolean)
    .slice(0, 2)
    .map((w) => w[0].toUpperCase())
    .join("");

/* ---------- App formats (as used throughout the T-Medical screens) ---------- */

/** "₦12,500" rounded to whole Naira. */
export const money = (n: number | null | undefined) =>
  "₦" + Math.round(n || 0).toLocaleString("en-NG");
/** "9 Nov 2026" or "—" */
export const date = (d?: string | number | Date | null) =>
  d
    ? new Date(d).toLocaleDateString("en-GB", { day: "numeric", month: "short", year: "numeric" })
    : "—";
/** "10:42 am" */
export const time = (d: string | number | Date) =>
  new Date(d).toLocaleTimeString("en-GB", { hour: "numeric", minute: "2-digit", hour12: true });
/** "9 Nov 2026, 10:42 am" or "—" */
export const dateTime = (d?: string | number | Date | null) => (d ? `${date(d)}, ${time(d)}` : "—");
/** "12 min ago", "3 hr ago", "yesterday", "5 days ago", then a date. */
export function ago(d: string | number | Date) {
  const m = Math.round((now().getTime() - new Date(d).getTime()) / 60000);
  if (m < 1) return "just now";
  if (m < 60) return `${m} min ago`;
  const h = Math.round(m / 60);
  if (h < 24) return `${h} hr ago`;
  const dd = Math.round(h / 24);
  return dd === 1 ? "yesterday" : dd < 30 ? `${dd} days ago` : date(d);
}
export const isToday = (d?: string | null) => !!d && day(d) === day();
/** plural(3, "patient") -> "3 patients" */
export const plural = (n: number, w: string, p = w + "s") => `${n} ${n === 1 ? w : p}`;
/** true when an ISO/Date value falls inside { from, to } (inclusive). Empty bounds are open. */
export const inRange = (d: string, r: { from: string; to: string }) => {
  const x = String(d).slice(0, 10);
  return (!r.from || x >= r.from) && (!r.to || x <= r.to);
};

/* ---------- CSV + downloads ---------- */

export const csv = {
  /** Rows (arrays) -> CSV text, quoting where needed. Starts with a BOM so Excel reads UTF-8 (₦, accents). */
  stringify(rows: unknown[][]) {
    const cell = (v: unknown) => {
      const s = String(v ?? "");
      return /[",\n\r]/.test(s) ? `"${s.replace(/"/g, '""')}"` : s;
    };
    return "\ufeff" + rows.map((r) => r.map(cell).join(",")).join("\r\n");
  },
};

/** Save text or a Blob as a file in the browser. */
export function download(filename: string, data: string | Blob) {
  const blob = data instanceof Blob ? data : new Blob([data], { type: "text/csv;charset=utf-8" });
  const a = document.createElement("a");
  a.href = URL.createObjectURL(blob);
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(a.href), 1000);
  return true;
}
