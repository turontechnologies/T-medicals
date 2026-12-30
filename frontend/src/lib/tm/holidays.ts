/**
 * Nigerian public holidays, for the roster. The backend has no holidays yet (see
 * docs/backend-handoff.md), so the calendar lives here:
 *
 * - Fixed dates: New Year, Workers' Day, Democracy Day, Independence Day, Christmas, Boxing Day.
 * - Easter: Good Friday and Easter Monday, worked out for any year (Gregorian computus).
 * - Islamic holidays follow the moon and are declared by the Federal Government each year,
 *   so the dates below are the expected ones and are marked `expected`. Update ISLAMIC
 *   when the government announces the dates (or when the backend serves them).
 * - When a holiday falls on a weekend the government often declares a weekday off too;
 *   that is announced case by case and isn't guessed here.
 *
 * Author: Adedara Samuel
 */

export interface Holiday {
  /** YYYY-MM-DD */
  date: string;
  name: string;
  /** The date depends on a government announcement (moon sighting). */
  expected?: boolean;
}

const pad = (n: number) => String(n).padStart(2, "0");
const ymd = (y: number, m: number, d: number) => `${y}-${pad(m)}-${pad(d)}`;

/** Easter Sunday (Anonymous Gregorian algorithm), as [month, day]. */
function easter(y: number): [number, number] {
  const a = y % 19;
  const b = Math.floor(y / 100);
  const c = y % 100;
  const d = Math.floor(b / 4);
  const e = b % 4;
  const f = Math.floor((b + 8) / 25);
  const g = Math.floor((b - f + 1) / 3);
  const h = (19 * a + b - d - g + 15) % 30;
  const i = Math.floor(c / 4);
  const k = c % 4;
  const l = (32 + 2 * e + 2 * i - h - k) % 7;
  const m = Math.floor((a + 11 * h + 22 * l) / 451);
  const month = Math.floor((h + l - 7 * m + 114) / 31);
  const day = ((h + l - 7 * m + 114) % 31) + 1;
  return [month, day];
}

const shift = (y: number, m: number, d: number, by: number) => {
  const t = new Date(Date.UTC(y, m - 1, d + by));
  return ymd(t.getUTCFullYear(), t.getUTCMonth() + 1, t.getUTCDate());
};

/** Expected Islamic holiday dates (the government confirms each one shortly before). */
const ISLAMIC: Record<number, Holiday[]> = {
  2026: [
    { date: "2026-03-20", name: "Eid al-Fitr", expected: true },
    { date: "2026-03-21", name: "Eid al-Fitr holiday", expected: true },
    { date: "2026-05-27", name: "Eid al-Adha", expected: true },
    { date: "2026-05-28", name: "Eid al-Adha holiday", expected: true },
    { date: "2026-08-26", name: "Eid-el-Maulud", expected: true },
  ],
  2027: [
    { date: "2027-03-10", name: "Eid al-Fitr", expected: true },
    { date: "2027-03-11", name: "Eid al-Fitr holiday", expected: true },
    { date: "2027-05-17", name: "Eid al-Adha", expected: true },
    { date: "2027-05-18", name: "Eid al-Adha holiday", expected: true },
    { date: "2027-08-15", name: "Eid-el-Maulud", expected: true },
  ],
};

const cache = new Map<number, Holiday[]>();

export function holidaysFor(y: number): Holiday[] {
  const hit = cache.get(y);
  if (hit) return hit;
  const [em, ed] = easter(y);
  const list: Holiday[] = [
    { date: ymd(y, 1, 1), name: "New Year’s Day" },
    { date: shift(y, em, ed, -2), name: "Good Friday" },
    { date: shift(y, em, ed, 1), name: "Easter Monday" },
    { date: ymd(y, 5, 1), name: "Workers’ Day" },
    { date: ymd(y, 6, 12), name: "Democracy Day" },
    { date: ymd(y, 10, 1), name: "Independence Day" },
    { date: ymd(y, 12, 25), name: "Christmas Day" },
    { date: ymd(y, 12, 26), name: "Boxing Day" },
    ...(ISLAMIC[y] ?? []),
  ].sort((a, b) => a.date.localeCompare(b.date));
  cache.set(y, list);
  return list;
}

/* ------------------------------------------------------------------ */
/* The hospital's own holiday settings                                 */
/* ------------------------------------------------------------------ */

/**
 * What a hospital changes on top of the national calendar: extra days off (`added`) and
 * national dates it doesn't observe (`off`). Moving an expected Eid date is "off" on the
 * old date plus "added" on the announced one.
 *
 * The backend has no holidays endpoint yet, so this is kept in the browser per hospital
 * (see docs/backend-handoff.md for the endpoint to add). It applies on this device only.
 */
export interface HospitalHolidays {
  added: (Holiday & { custom: true })[];
  off: string[];
}

const EMPTY: HospitalHolidays = { added: [], off: [] };
const KEY = (hospital: string) => `tm.holidays.${hospital}`;
const listeners = new Set<() => void>();
const memo = new Map<string, HospitalHolidays>();

export function readHospitalHolidays(hospital: string): HospitalHolidays {
  if (!hospital || typeof window === "undefined") return EMPTY;
  const hit = memo.get(hospital);
  if (hit) return hit;
  let v = EMPTY;
  try {
    const raw = window.localStorage.getItem(KEY(hospital));
    if (raw) {
      const p = JSON.parse(raw) as Partial<HospitalHolidays>;
      v = { added: Array.isArray(p.added) ? p.added : [], off: Array.isArray(p.off) ? p.off : [] };
    }
  } catch {
    // Storage blocked or corrupt: fall back to the national calendar.
  }
  memo.set(hospital, v);
  return v;
}

export function writeHospitalHolidays(hospital: string, v: HospitalHolidays) {
  memo.set(hospital, v);
  try {
    window.localStorage.setItem(KEY(hospital), JSON.stringify(v));
  } catch {
    // Private mode or full storage: keep the change for this session only.
  }
  listeners.forEach((l) => l());
}

export function subscribeHolidays(l: () => void) {
  listeners.add(l);
  return () => listeners.delete(l);
}

/** The year's holidays for a hospital: national ones it observes, plus its own. */
export function hospitalHolidaysFor(y: number, s: HospitalHolidays): Holiday[] {
  return [
    ...holidaysFor(y).filter((h) => !s.off.includes(h.date + "|" + h.name)),
    ...s.added.filter((h) => h.date.startsWith(String(y))),
  ].sort((a, b) => a.date.localeCompare(b.date));
}

/** Holidays on the given days (YYYY-MM-DD), keyed by date. A week can span two years. */
export function holidaysOn(
  days: string[],
  s: HospitalHolidays = EMPTY,
): Map<string, Holiday[]> {
  const out = new Map<string, Holiday[]>();
  const years = new Set(days.map((d) => +d.slice(0, 4)));
  years.forEach((y) =>
    hospitalHolidaysFor(y, s).forEach((h) => {
      if (days.includes(h.date)) out.set(h.date, [...(out.get(h.date) ?? []), h]);
    }),
  );
  return out;
}

/** A national holiday's key in `off` (date and name, so two on one day stay separate). */
export const holidayKey = (h: Holiday) => h.date + "|" + h.name;
