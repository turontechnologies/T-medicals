"use client";

/**
 * Roster: a week grid of staff × days grouped by department, with shift
 * cells, weekly hours, cover counts per band and warnings (too little rest,
 * a department with nobody on a band). Editors set, change or remove a shift
 * per cell and can copy last week.
 *
 * Rules (docs/business-rules.md):
 * - A shift is { start, end } in "HH:mm"; an end before the start ends next day; max 16 hours.
 * - Bands come from the start time: Morning 05–12, Afternoon 12–19, Night otherwise.
 * - Under 8 hours' rest between two shifts is flagged, as is a band with no doctor/pharmacist.
 *
 * Author: Adedara Samuel
 */
import Link from "next/link";
import { type FormEvent, useState } from "react";

import { TimePicker } from "@/components/tm/fields";
import { Icon } from "@/components/tm/icon";
import { confirm, Modal, openDialog, toast } from "@/components/tm/overlay";
import { Screen } from "@/components/tm/screen";
import { isApiMode } from "@/config/data-source";
import { routes } from "@/config/routes";
import * as C from "@/lib/tm/core";
import { cx } from "@/lib/tm/cx";
import { plural } from "@/lib/tm/format";
import { type Holiday, holidaysOn } from "@/lib/tm/holidays";
import { useSticky } from "@/lib/tm/use-sticky";
import { act, useTM } from "@/lib/tm/use-tm";
import type { ShiftBand } from "@/types/domain";

import { PageHeader } from "./common";
import { ApiRosterScreen, HolidayCallout } from "./roster-api";
import {
  coverDialog,
  holidayHospital,
  holidaysDialog,
  useHospitalHolidays,
} from "./roster-holidays";
import { addDays, DEPTS, mondayOf, StaffPhoto } from "./staff";

const BANDS: ShiftBand[] = ["M", "A", "N"];

export function RosterScreen() {
  useTM();
  if (isApiMode) return <ApiRosterScreen />;
  return (
    <Screen title="Roster" perm={["roster", 1]}>
      <Roster />
    </Screen>
  );
}

function Roster() {
  const [week, setWeek] = useSticky("roster.week", 0);
  const mon = addDays(mondayOf(C.now()), week * 7);
  const days = Array.from({ length: 7 }, (_, i) => addDays(mon, i));
  const keys = days.map((d) => C.day(d));
  const r = C.roster();
  const edit = C.can("roster", 2);
  const hs = useHospitalHolidays(holidayHospital());
  const staff = C.byHosp(C.getState().staff).filter((s) => s.status === "Active");
  const clashes = C.rosterClashes(C.day(mon));
  const groups = DEPTS.map((d) => ({
    d,
    list: staff.filter((s) => s.departments[0] === d),
  })).filter((g) => g.list.length);
  const sAt = (k: string, id: string) => C.shiftInfo((r[k] || {})[id]);
  const cover = (k: string, b: ShiftBand) => staff.filter((s) => sAt(k, s.id)?.band === b).length;
  const weekEmpty = keys.every((k) => !Object.keys(r[k] || {}).length);
  const today = C.day();
  const hol = holidaysOn(keys, hs);
  const holList = keys.flatMap((k) => (hol.get(k) ?? []).map((h) => ({ k, h })));
  const fillCover = (k: string, h: Holiday) =>
    coverDialog({
      date: k,
      holiday: h.name,
      departments: groups.map((g) => g.d),
      people: staff.map((s) => {
        const x = sAt(k, s.id);
        return {
          id: s.id,
          name: s.name,
          title: s.title,
          photo: s.photo,
          department: s.departments[0],
          shift: x ? { band: x.band, label: x.label } : null,
        };
      }),
      presets: BANDS.map((b) => ({
        key: b,
        label: C.SHIFTS[b].label,
        time: C.SHIFTS[b].time,
        start: C.SHIFTS[b].start!,
        end: C.SHIFTS[b].end!,
      })),
    });

  async function copyLast() {
    if (
      !weekEmpty &&
      !(await confirm({
        title: "Replace this week?",
        text: "This week already has shifts. Copying last week will overwrite them.",
        confirmLabel: "Copy and replace",
      }))
    )
      return;
    act(() => C.copyWeek(C.day(addDays(mon, -7)), C.day(mon)), "Copied last week’s shifts.");
  }

  return (
    <>
      <PageHeader
        title="Roster"
        lede={
          edit
            ? "Click a day to set someone’s start and end time, or to remove their shift."
            : "Who’s working when this week."
        }
      >
        <div className="row" style={{ "--gap": "8px" } as React.CSSProperties}>
          <button
            className="btn btn--secondary btn--icon"
            type="button"
            aria-label="Previous week"
            onClick={() => setWeek(week - 1)}
          >
            <Icon name="chevron-left" />
          </button>
          <button className="btn btn--secondary" type="button" onClick={() => setWeek(0)}>
            {week
              ? "This week"
              : "Week of " + mon.toLocaleDateString("en-GB", { day: "numeric", month: "short" })}
          </button>
          <button
            className="btn btn--secondary btn--icon"
            type="button"
            aria-label="Next week"
            onClick={() => setWeek(week + 1)}
          >
            <Icon name="chevron-right" />
          </button>
          <button
            className="btn btn--secondary"
            type="button"
            onClick={() => holidaysDialog(mon.getFullYear())}
          >
            <Icon name="calendar" className="icon--sm" />
            Public holidays
          </button>
          {edit ? (
            <button className="btn btn--primary" type="button" onClick={copyLast}>
              <Icon name="refresh" className="icon--sm" />
              Copy last week
            </button>
          ) : null}
        </div>
      </PageHeader>
      {clashes.length ? (
        <div className="callout callout--warning" style={{ alignItems: "flex-start" }}>
          <Icon name="alert-triangle" className="icon--sm" />
          <div>
            <b>{plural(clashes.length, "thing")} to check this week</b>
            <ul className="clash-list">
              {clashes.slice(0, 6).map((c, i) => (
                <li key={i}>{c.text}</li>
              ))}
              {clashes.length > 6 ? <li>and {clashes.length - 6} more</li> : null}
            </ul>
          </div>
        </div>
      ) : null}
      {holList.length ? (
        <HolidayCallout list={holList} onCover={edit ? fillCover : undefined} />
      ) : null}
      {weekEmpty ? (
        <div className="callout">
          <Icon name="calendar" className="icon--sm" />{" "}
          <span>
            Nothing rostered for this week yet.
            {edit ? (
              <>
                {" "}
                Use <b>Copy last week</b> to start from the previous pattern.
              </>
            ) : null}
          </span>
        </div>
      ) : null}
      <section className="panel roster-panel">
        <div className="roster-scroll">
          <table className="roster">
            <colgroup>
              <col style={{ width: 210 }} />
              {days.map((_, i) => (
                <col key={i} />
              ))}
              <col style={{ width: 64 }} />
            </colgroup>
            <thead>
              <tr>
                <th className="roster__name">Staff</th>
                {days.map((d, i) => {
                  const h = hol.get(keys[i]);
                  return (
                    <th
                      key={i}
                      className={cx(keys[i] === today && "is-today", h && "is-holiday")}
                      title={h ? h.map((x) => x.name).join(", ") : undefined}
                    >
                      <span>{d.toLocaleDateString("en-GB", { weekday: "short" })}</span>
                      <b>{d.getDate()}</b>
                      {h ? <small className="holiday-tag">{h[0].name}</small> : null}
                    </th>
                  );
                })}
                <th className="num">Hours</th>
              </tr>
            </thead>
            <tbody>
              {groups.map((g) => (
                <RosterGroup key={g.d} title={g.d}>
                  {g.list.map((s) => (
                    <tr key={s.id}>
                      <td className="roster__name">
                        <Link className="member-cell" href={routes.staffMember(s.id)}>
                          <StaffPhoto s={s} className="avatar--sm" />
                          <div className="member-cell__text">
                            <b>{s.name}</b>
                            <div className="member-cell__meta">{s.title}</div>
                          </div>
                        </Link>
                      </td>
                      {days.map((d, i) => {
                        const k = keys[i];
                        const x = sAt(k, s.id);
                        const bad = clashes.some((c) => c.staffId === s.id && c.date === k);
                        const inner = x ? (
                          <>
                            <b>{x.label}</b>
                            <small>
                              {x.bandLabel}
                              {x.overnight ? " · ends next day" : ""}
                            </small>
                          </>
                        ) : (
                          <span>{edit ? "+ Add" : "Off"}</span>
                        );
                        const cls = cx(
                          "shift-cell",
                          `shift--${x ? x.band : "none"}`,
                          bad && "is-clash",
                        );
                        return (
                          <td
                            key={k}
                            className={cx(k === today && "is-today", hol.has(k) && "is-holiday")}
                          >
                            {edit ? (
                              <button
                                type="button"
                                className={cls}
                                aria-label={`${s.name}, ${d.toDateString()}: ${x ? x.label : "off"}. Edit shift`}
                                onClick={() => shiftDialog(k, s.id, keys)}
                              >
                                {inner}
                              </button>
                            ) : (
                              <div className={cx(cls, "is-static")}>{inner}</div>
                            )}
                          </td>
                        );
                      })}
                      <td className="num">
                        <b>{Math.round(C.sum(keys, (k) => sAt(k, s.id)?.hours || 0) * 10) / 10}</b>
                      </td>
                    </tr>
                  ))}
                </RosterGroup>
              ))}
              <tr className="roster__cover">
                <td className="roster__name">
                  On shift{" "}
                  <span className="cover-key">
                    {BANDS.map((b) => (
                      <span key={b}>
                        <i className={`shift--${b}`} />
                        {C.SHIFTS[b].label}{" "}
                      </span>
                    ))}
                  </span>
                </td>
                {keys.map((k) => (
                  <td key={k}>
                    <div className="cover">
                      {BANDS.map((b) => (
                        <span
                          key={b}
                          className={`cover__n shift--${b}`}
                          title={`${cover(k, b)} on ${C.SHIFTS[b].label.toLowerCase()} shifts`}
                        >
                          {cover(k, b)}
                        </span>
                      ))}
                    </div>
                  </td>
                ))}
                <td />
              </tr>
            </tbody>
          </table>
        </div>
      </section>
    </>
  );
}

function RosterGroup({ title, children }: { title: string; children: React.ReactNode }) {
  return (
    <>
      <tr className="roster__group">
        <td colSpan={9}>{title}</td>
      </tr>
      {children}
    </>
  );
}

/* ------------------------------------------------------------------ */
/* Shift dialog                                                        */
/* ------------------------------------------------------------------ */

function shiftDialog(date: string, staffId: string, weekDays: string[]) {
  return openDialog((done) => (
    <ShiftDialog date={date} staffId={staffId} weekDays={weekDays} done={() => done(undefined)} />
  ));
}

function ShiftDialog({
  date,
  staffId,
  weekDays,
  done,
}: {
  date: string;
  staffId: string;
  weekDays: string[];
  done: () => void;
}) {
  const s = C.staffMember(staffId);
  const cur = C.shiftInfo((C.roster()[date] || {})[staffId]);
  const [start, setStart] = useState(cur ? cur.start : "08:00");
  const [end, setEnd] = useState(cur ? cur.end : "16:00");
  const [also, setAlso] = useState<string[]>([]);
  const [err, setErr] = useState("");
  const dd = new Date(date + "T00:00");
  const x = start && end && start !== end ? C.shiftInfo({ start, end }) : null;
  const first = s.name.split(" ")[0] === "Dr." ? s.name : s.name.split(" ")[0];

  function save(e: FormEvent) {
    e.preventDefault();
    const shift = { start, end };
    const targets = [date, ...also];
    try {
      targets.forEach((k) => C.setShift(k, staffId, shift));
    } catch (er) {
      return setErr((er as Error).message);
    }
    done();
    toast(
      `${s.name}: ${C.shiftInfo(shift)!.label}${targets.length > 1 ? ` on ${targets.length} days` : ""}.`,
    );
  }

  return (
    <Modal className="modal modal--md" onClose={done}>
      <form noValidate style={{ display: "contents" }} onSubmit={save}>
        <div className="modal__head">
          <div className="member-cell">
            <StaffPhoto s={s} />
            <div className="member-cell__text">
              <h2 className="modal__title">{s.name}</h2>
              <p className="modal__sub">
                {dd.toLocaleDateString("en-GB", { weekday: "long", day: "numeric", month: "long" })}{" "}
                · {cur ? cur.label : "Not rostered"}
              </p>
            </div>
          </div>
          <button className="icon-btn" type="button" aria-label="Close" onClick={done}>
            <Icon name="x" />
          </button>
        </div>
        <div className="modal__body form-grid">
          <div className="field">
            <span className="field__label">Quick pick</span>
            <div className="preset-row">
              {BANDS.map((b) => {
                const p = C.SHIFTS[b];
                return (
                  <button
                    key={b}
                    type="button"
                    className={cx(
                      "preset",
                      `shift--${b}`,
                      p.start === start && p.end === end && "is-on",
                    )}
                    onClick={() => {
                      setStart(p.start!);
                      setEnd(p.end!);
                    }}
                  >
                    <b>{p.label}</b>
                    <small>{p.time}</small>
                  </button>
                );
              })}
            </div>
          </div>
          <div className="form-grid form-grid--2">
            <label className="field">
              <span className="field__label">
                Start time <span className="req">*</span>
              </span>
              <TimePicker value={start} onChange={setStart} aria-label="Start time" />
            </label>
            <label className="field">
              <span className="field__label">
                End time <span className="req">*</span>
              </span>
              <TimePicker value={end} onChange={setEnd} aria-label="End time" />
            </label>
          </div>
          <div className="shift-readout">
            {x ? (
              <>
                <Icon name="clock" className="icon--sm" />{" "}
                <span>
                  <b>{Math.round(x.hours * 10) / 10} hours</b> · {x.bandLabel} shift
                  {x.overnight ? " · ends the next morning" : ""}
                </span>
              </>
            ) : null}
          </div>
          <div className="field">
            <span className="field__label">Also apply to</span>
            <div className="day-chips">
              {weekDays.map((k) => {
                const d = new Date(k + "T00:00");
                return (
                  <label key={k} className="day-chip">
                    <input
                      type="checkbox"
                      value={k}
                      checked={k === date || also.includes(k)}
                      disabled={k === date}
                      onChange={(e) =>
                        setAlso(e.target.checked ? [...also, k] : also.filter((a) => a !== k))
                      }
                    />
                    <span>
                      {d.toLocaleDateString("en-GB", { weekday: "short" })} {d.getDate()}
                    </span>
                  </label>
                );
              })}
            </div>
            <span className="field__hint">
              Tick other days this week to give {first} the same hours.
            </span>
          </div>
          <span className="field__error">{err}</span>
        </div>
        <div className="modal__foot" style={{ justifyContent: "space-between" }}>
          {cur ? (
            <button
              className="btn btn--danger-soft"
              type="button"
              onClick={() => {
                if (
                  act(
                    () => C.setShift(date, staffId, null),
                    `${s.name} is off on ${dd.toLocaleDateString("en-GB", { weekday: "long" })}.`,
                  ) !== null
                )
                  done();
              }}
            >
              <Icon name="trash" className="icon--sm" />
              Remove shift
            </button>
          ) : (
            <span />
          )}
          <div className="row" style={{ "--gap": "10px" } as React.CSSProperties}>
            <button className="btn btn--secondary" type="button" onClick={done}>
              Cancel
            </button>
            <button className="btn btn--primary" type="submit">
              Save shift
            </button>
          </div>
        </div>
      </form>
    </Modal>
  );
}
