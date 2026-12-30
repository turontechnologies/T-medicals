"use client";

/**
 * Public holidays on the roster:
 * - `holidaysDialog`: the year's holidays for this hospital. Editors can stop observing a
 *   national one, move an expected Eid date once it's announced, and add their own days off.
 * - `coverDialog`: fill a holiday's gaps. Shows who is on each band per department that day
 *   and lets the editor give anyone who is off a Morning, Afternoon or Night shift. On the
 *   API it saves with one PUT /roster/shifts (§12.2); in the demo it uses the store.
 *
 * Holiday settings are kept in the browser until the backend has an endpoint
 * (lib/tm/holidays.ts, docs/backend-handoff.md).
 *
 * Author: Adedara Samuel
 */
import { type FormEvent, useState, useSyncExternalStore } from "react";

import { DatePicker, Select } from "@/components/tm/fields";
import { Avatar, Badge, Icon } from "@/components/tm/icon";
import { Modal, ModalHead, openDialog, toast } from "@/components/tm/overlay";
import { isApiMode } from "@/config/data-source";
import { runApi } from "@/lib/api/run";
import * as C from "@/lib/tm/core";
import { cx } from "@/lib/tm/cx";
import {
  type Holiday,
  holidayKey,
  holidaysFor,
  type HospitalHolidays,
  hospitalHolidaysFor,
  readHospitalHolidays,
  subscribeHolidays,
  writeHospitalHolidays,
} from "@/lib/tm/holidays";
import { rosterService } from "@/services/roster.service";
import type { RosterView, ShiftChange } from "@/types/api-models";

const asDate = (k: string) => new Date(k + "T00:00");
const fmt = (k: string) =>
  asDate(k).toLocaleDateString("en-GB", { weekday: "short", day: "numeric", month: "short" });

/** The key holiday settings are saved under: the hospital code on the API, its ID in the demo. */
export function holidayHospital(): string {
  if (!isApiMode) return C.hospitalId() || "";
  const m = C.me();
  return m?.kind === "staff" ? (m.hospital?.code ?? "") : "";
}

/** The hospital's holiday settings, re-rendering when they change. */
export function useHospitalHolidays(hospital: string): HospitalHolidays {
  return useSyncExternalStore(
    subscribeHolidays,
    () => readHospitalHolidays(hospital),
    () => readHospitalHolidays(""),
  );
}

/* ------------------------------------------------------------------ */
/* Manage holidays                                                     */
/* ------------------------------------------------------------------ */

export function holidaysDialog(year: number) {
  return openDialog((done) => <HolidaysDialog year={year} done={() => done(undefined)} />);
}

function HolidaysDialog({ year: y0, done }: { year: number; done: () => void }) {
  const hospital = holidayHospital();
  const s = useHospitalHolidays(hospital);
  const edit = C.can("roster", 2);
  const [year, setYear] = useState(y0);
  const [date, setDate] = useState("");
  const [name, setName] = useState("");
  const [err, setErr] = useState("");
  const national = holidaysFor(year);
  const observed = hospitalHolidaysFor(year, s);
  const custom = s.added.filter((h) => h.date.startsWith(String(year)));
  const save = (v: HospitalHolidays) => writeHospitalHolidays(hospital, v);

  function toggle(h: Holiday) {
    const k = holidayKey(h);
    const off = s.off.includes(k);
    save({ ...s, off: off ? s.off.filter((x) => x !== k) : [...s.off, k] });
    toast(off ? `${h.name} is a holiday again.` : `${h.name} won’t be marked as a holiday.`);
  }

  /** An expected Eid date was announced for another day: stop the old one, prefill the new. */
  function move(h: Holiday) {
    const k = holidayKey(h);
    if (!s.off.includes(k)) save({ ...s, off: [...s.off, k] });
    setName(h.name.replace(/ holiday$/, ""));
    setDate("");
    setErr("Choose the announced date, then add it.");
  }

  function add(e: FormEvent) {
    e.preventDefault();
    if (!date) return setErr("Choose a date.");
    if (!name.trim()) return setErr("Give the holiday a name.");
    if (observed.some((h) => h.date === date && h.name.toLowerCase() === name.trim().toLowerCase()))
      return setErr("That holiday is already on the list.");
    save({
      ...s,
      added: [...s.added, { date, name: name.trim(), custom: true as const }].sort((a, b) =>
        a.date.localeCompare(b.date),
      ),
    });
    toast(`${name.trim()} added for ${fmt(date)}.`);
    setDate("");
    setName("");
    setErr("");
    if (!date.startsWith(String(year))) setYear(+date.slice(0, 4));
  }

  const row = (h: Holiday, kind: "national" | "custom") => {
    const off = kind === "national" && s.off.includes(holidayKey(h));
    return (
      <li key={kind + holidayKey(h)} className={cx("holiday-row", off && "is-off")}>
        <span className="holiday-row__date">{fmt(h.date)}</span>
        <span className="holiday-row__name">
          <b>{h.name}</b>{" "}
          {kind === "custom" ? (
            <Badge status="Hospital" tone="info" />
          ) : h.expected ? (
            <Badge status="Expected date" tone="warning" />
          ) : null}
          {off ? <span className="text-3"> · not observed</span> : null}
        </span>
        {edit ? (
          <span className="holiday-row__actions">
            {kind === "custom" ? (
              <button
                className="btn btn--ghost btn--sm"
                type="button"
                style={{ color: "var(--danger)" }}
                onClick={() => {
                  save({ ...s, added: s.added.filter((x) => holidayKey(x) !== holidayKey(h)) });
                  toast(`${h.name} removed.`);
                }}
              >
                Remove
              </button>
            ) : (
              <>
                {h.expected && !off ? (
                  <button className="btn btn--ghost btn--sm" type="button" onClick={() => move(h)}>
                    Change date
                  </button>
                ) : null}
                <button className="btn btn--ghost btn--sm" type="button" onClick={() => toggle(h)}>
                  {off ? "Observe" : "Don’t observe"}
                </button>
              </>
            )}
          </span>
        ) : null}
      </li>
    );
  };

  return (
    <Modal className="modal modal--md" onClose={done}>
      <ModalHead
        title="Public holidays"
        sub="Holidays show on the roster so you can plan cover for those days."
        onClose={done}
      />
      <div className="modal__body form-grid">
        <div className="row" style={{ "--gap": "8px" } as React.CSSProperties}>
          <button
            className="btn btn--secondary btn--icon"
            type="button"
            aria-label="Previous year"
            onClick={() => setYear(year - 1)}
          >
            <Icon name="chevron-left" />
          </button>
          <b style={{ minWidth: 56, textAlign: "center" }}>{year}</b>
          <button
            className="btn btn--secondary btn--icon"
            type="button"
            aria-label="Next year"
            onClick={() => setYear(year + 1)}
          >
            <Icon name="chevron-right" />
          </button>
        </div>
        <ul className="holiday-list">
          {[
            ...national.map((h) => ({ h, kind: "national" as const })),
            ...custom.map((h) => ({ h, kind: "custom" as const })),
          ]
            .sort((a, b) => a.h.date.localeCompare(b.h.date))
            .map(({ h, kind }) => row(h, kind))}
        </ul>
        {national.some((h) => h.expected) ? (
          <p className="field__hint">
            Eid dates follow the moon. Use <b>Change date</b> once the Federal Government announces
            them.
          </p>
        ) : null}
        {edit ? (
          <form noValidate onSubmit={add} className="form-grid">
            <span className="field__label">Add a holiday or hospital day off</span>
            <div className="form-grid form-grid--2">
              <label className="field">
                <span className="field__label">
                  Date <span className="req">*</span>
                </span>
                <DatePicker value={date} onChange={setDate} />
              </label>
              <label className="field">
                <span className="field__label">
                  Name <span className="req">*</span>
                </span>
                <input
                  className="input"
                  placeholder="e.g. Lagos State holiday"
                  value={name}
                  onChange={(e) => setName(e.target.value)}
                />
              </label>
            </div>
            <span className="field__error">{err}</span>
            <div>
              <button className="btn btn--primary btn--sm" type="submit">
                <Icon name="plus" className="icon--sm" />
                Add holiday
              </button>
            </div>
          </form>
        ) : null}
        <p className="text-3" style={{ fontSize: "var(--fs-sm)" }}>
          Saved on this device for now. Hospital-wide holiday settings come with a future update.
        </p>
      </div>
      <div className="modal__foot">
        <button className="btn btn--secondary" type="button" onClick={done}>
          Done
        </button>
      </div>
    </Modal>
  );
}

/* ------------------------------------------------------------------ */
/* Fill a holiday's cover                                              */
/* ------------------------------------------------------------------ */

type Band = "M" | "A" | "N";
const BANDS: Band[] = ["M", "A", "N"];

/** What the cover dialog needs: the day's people per department, with their shift if any. */
export interface CoverInput {
  date: string;
  holiday: string;
  departments: string[];
  people: {
    id: string;
    name: string;
    title: string;
    photo?: string;
    department: string;
    shift: { band: Band; label: string } | null;
  }[];
  presets: { key: Band; label: string; time: string; start: string; end: string }[];
}

/** Build the dialog's input from a GET /roster week (§12.1). */
export function coverFromView(view: RosterView, date: string, holiday: string, depts: string[]) {
  const shifts = view.shifts[date] ?? {};
  const people = view.staff.map((s) => ({
    id: s.id,
    name: s.name,
    title: s.title,
    photo: s.photo,
    department: s.departments[0] ?? "Other",
    shift: shifts[s.id] ? { band: shifts[s.id].band, label: shifts[s.id].label } : null,
  }));
  const present = new Set(people.map((p) => p.department));
  return {
    date,
    holiday,
    departments: [
      ...depts.filter((d) => present.has(d)),
      ...[...present].filter((d) => !depts.includes(d)),
    ],
    people,
    presets: view.presets,
  } satisfies CoverInput;
}

export function coverDialog(input: CoverInput, onSaved?: (view: RosterView) => void) {
  return openDialog((done) => (
    <CoverDialog input={input} onSaved={onSaved} done={() => done(undefined)} />
  ));
}

function CoverDialog({
  input,
  onSaved,
  done,
}: {
  input: CoverInput;
  onSaved?: (view: RosterView) => void;
  done: () => void;
}) {
  const [picks, setPicks] = useState<Record<string, Band | "">>({});
  const [busy, setBusy] = useState(false);
  const [err, setErr] = useState("");
  const preset = (b: Band) => input.presets.find((p) => p.key === b);
  const chosen = Object.entries(picks).filter(([, b]) => b) as [string, Band][];

  async function save() {
    if (!chosen.length) return done();
    setBusy(true);
    setErr("");
    const changes: ShiftChange[] = chosen.map(([staffId, b]) => ({
      date: input.date,
      staffId,
      start: preset(b)!.start,
      end: preset(b)!.end,
    }));
    const msg = `${plural(chosen.length)} added to ${input.holiday}.`;
    if (isApiMode) {
      const r = await runApi(() => rosterService.setShifts(changes), {
        success: msg,
        onFieldErrors: (f) => setErr(Object.values(f)[0]),
        onError: (e) => setErr(e.message),
      });
      setBusy(false);
      if (!r) return;
      onSaved?.(r);
    } else {
      try {
        changes.forEach((c) =>
          "start" in c ? C.setShift(c.date, c.staffId, { start: c.start, end: c.end }) : null,
        );
      } catch (e) {
        setBusy(false);
        return setErr((e as Error).message);
      }
      setBusy(false);
      toast(msg);
    }
    done();
  }

  return (
    <Modal className="modal modal--lg" onClose={done}>
      <ModalHead
        title={`Cover for ${input.holiday}`}
        sub={`${asDate(input.date).toLocaleDateString("en-GB", { weekday: "long", day: "numeric", month: "long" })} · give people who are off a shift to fill the gaps.`}
        onClose={done}
      />
      <div className="modal__body form-grid">
        {input.departments.map((d) => {
          const list = input.people.filter((p) => p.department === d);
          const on = (b: Band) =>
            list.filter((p) => p.shift?.band === b || (!p.shift && picks[p.id] === b));
          const off = list.filter((p) => !p.shift);
          return (
            <section key={d} className="cover-dept">
              <h4 className="cover-dept__title">{d}</h4>
              <div className="cover-bands">
                {BANDS.map((b) => {
                  const n = on(b);
                  return (
                    <div
                      key={b}
                      className={cx("cover-band", `shift--${b}`, !n.length && "is-gap")}
                      title={n.map((p) => p.name).join(", ")}
                    >
                      <span>{preset(b)?.label ?? b}</span>
                      <b>{n.length}</b>
                      <small>
                        {n.length
                          ? n.map((p) => p.name.replace(/^Dr\. /, "")).join(", ")
                          : "Nobody"}
                      </small>
                    </div>
                  );
                })}
              </div>
              {off.length ? (
                <ul className="cover-people">
                  {off.map((p) => (
                    <li key={p.id}>
                      <span className="member-cell">
                        <Avatar
                          person={{ name: p.name.replace(/^Dr\. /, ""), photo: p.photo }}
                          className="avatar--sm"
                        />
                        <span className="member-cell__text">
                          <b>{p.name}</b>
                          <span className="member-cell__meta">{p.title} · off</span>
                        </span>
                      </span>
                      <Select
                        aria-label={`Shift for ${p.name}`}
                        style={{ width: 190 }}
                        value={picks[p.id] ?? ""}
                        onChange={(x) => setPicks({ ...picks, [p.id]: x as Band | "" })}
                        options={[
                          { value: "", label: "Keep off" },
                          ...input.presets.map((pr) => ({
                            value: pr.key,
                            label: `${pr.label} · ${pr.time}`,
                          })),
                        ]}
                      />
                    </li>
                  ))}
                </ul>
              ) : (
                <p className="text-3" style={{ fontSize: "var(--fs-sm)" }}>
                  Everyone in {d} is already rostered.
                </p>
              )}
            </section>
          );
        })}
        <span className="field__error">{err}</span>
      </div>
      <div className="modal__foot">
        <button className="btn btn--secondary" type="button" onClick={done}>
          Cancel
        </button>
        <button className="btn btn--primary" type="button" disabled={busy} onClick={save}>
          {busy ? "Saving…" : chosen.length ? `Add ${plural(chosen.length)}` : "Done"}
        </button>
      </div>
    </Modal>
  );
}

const plural = (n: number) => (n === 1 ? "1 shift" : `${n} shifts`);
