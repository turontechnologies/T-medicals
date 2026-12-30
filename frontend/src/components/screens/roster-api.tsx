"use client";

/**
 * Roster against the real API (contract §12). The week grid, cover counts and warnings
 * come from GET /roster; the shift dialog sends one PUT /roster/shifts for the day and its
 * "also apply to" days; "Copy last week" is POST /roster/copy-week. Both writes return the
 * refreshed week, which goes straight into the cache. The markup is the prototype's
 * (`roster.tsx`).
 *
 * Author: Adedara Samuel
 */
import Link from "next/link";
import { type FormEvent, useState } from "react";

import { TimePicker } from "@/components/tm/fields";
import { Avatar, Icon } from "@/components/tm/icon";
import { PageSkeleton } from "@/components/tm/loading";
import { LoadError } from "@/components/tm/load-error";
import { confirm, Modal, openDialog } from "@/components/tm/overlay";
import { Screen } from "@/components/tm/screen";
import { routes } from "@/config/routes";
import { useRoster } from "@/hooks/queries/use-roster";
import { runApi } from "@/lib/api/run";
import { getQueryClient } from "@/lib/query/query-client";
import { queryKeys } from "@/lib/query/query-keys";
import * as C from "@/lib/tm/core";
import { cx } from "@/lib/tm/cx";
import { plural } from "@/lib/tm/format";
import { type Holiday, holidaysOn } from "@/lib/tm/holidays";
import { useSticky } from "@/lib/tm/use-sticky";
import { rosterService } from "@/services/roster.service";
import type { RosterPreset, RosterView, ShiftChange } from "@/types/api-models";

import { PageHeader } from "./common";
import {
  coverDialog,
  coverFromView,
  holidayHospital,
  holidaysDialog,
  useHospitalHolidays,
} from "./roster-holidays";

const BANDS = ["M", "A", "N"] as const;
/** Department order of the grid, as the prototype groups it. */
const DEPTS = [
  "Counter / Reception",
  "Consultation",
  "Pharmacy",
  "Laboratory",
  "Finance",
  "Administration",
];

const mondayOf = (d: Date) => {
  const x = new Date(d);
  x.setHours(0, 0, 0, 0);
  x.setDate(x.getDate() - ((x.getDay() + 6) % 7));
  return x;
};
const addDays = (d: Date, n: number) => {
  const x = new Date(d);
  x.setDate(x.getDate() + n);
  return x;
};
const asDate = (k: string) => new Date(k + "T00:00");
const noDr = (name: string) => name.replace(/^Dr\. /, "");

/** A write answers with the week: put it in the cache, and refresh what depends on shifts. */
function storeWeek(view: RosterView) {
  const qc = getQueryClient();
  qc.setQueryData(queryKeys.roster.week(view.week), view);
  void qc.invalidateQueries({ queryKey: queryKeys.staff.all });
  void qc.invalidateQueries({ queryKey: queryKeys.dashboard.all });
}

export function ApiRosterScreen() {
  return (
    <Screen title="Roster" perm={["roster", 1]}>
      <Roster />
    </Screen>
  );
}

function Roster() {
  const [week, setWeek] = useSticky("roster.week", 0);
  const mon = addDays(mondayOf(C.now()), week * 7);
  const monKey = C.day(mon);
  const q = useRoster(monKey);
  const edit = C.can("roster", 2);
  const [busy, setBusy] = useState(false);
  const hs = useHospitalHolidays(holidayHospital());

  if (q.isPending) return <PageSkeleton tiles={0} />;
  if (q.isError || !q.data) return <LoadError error={q.error} retry={() => q.refetch()} />;

  const r = q.data;
  const keys = r.days;
  const today = C.day();
  const groups = DEPTS.map((d) => ({ d, list: r.staff.filter((s) => s.departments[0] === d) }))
    .concat([
      {
        d: "Other",
        list: r.staff.filter((s) => !DEPTS.includes(s.departments[0] ?? "")),
      },
    ])
    .filter((g) => g.list.length);
  const sAt = (k: string, id: string) => r.shifts[k]?.[id] ?? null;
  const weekEmpty = keys.every((k) => !Object.keys(r.shifts[k] || {}).length);
  const clashes = r.warnings;
  const hol = holidaysOn(keys, hs);
  const holList = keys.flatMap((k) => (hol.get(k) ?? []).map((h) => ({ k, h })));
  const cover = (k: string, h: Holiday) =>
    coverDialog(coverFromView(r, k, h.name, DEPTS), storeWeek);
  const preset = (b: (typeof BANDS)[number]) =>
    r.presets.find((p) => p.key === b) ?? { key: b, label: C.SHIFTS[b].label };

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
    setBusy(true);
    const view = await runApi(() =>
      rosterService.copyWeek(C.day(addDays(mon, -7)), monKey, !weekEmpty),
    );
    setBusy(false);
    if (view) storeWeek(view);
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
            <button className="btn btn--primary" type="button" disabled={busy} onClick={copyLast}>
              <Icon name="refresh" className="icon--sm" />
              {busy ? "Copying…" : "Copy last week"}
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
      {holList.length ? <HolidayCallout list={holList} onCover={edit ? cover : undefined} /> : null}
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
      <section className={cx("panel roster-panel", q.isPlaceholderData && "is-loading")}>
        <div className="roster-scroll">
          <table className="roster">
            <colgroup>
              <col style={{ width: 210 }} />
              {keys.map((k) => (
                <col key={k} />
              ))}
              <col style={{ width: 64 }} />
            </colgroup>
            <thead>
              <tr>
                <th className="roster__name">Staff</th>
                {keys.map((k) => {
                  const d = asDate(k);
                  const h = hol.get(k);
                  return (
                    <th
                      key={k}
                      className={cx(k === today && "is-today", h && "is-holiday")}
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
                          <Avatar
                            person={{ name: noDr(s.name), photo: s.photo }}
                            className="avatar--sm"
                          />
                          <div className="member-cell__text">
                            <b>{s.name}</b>
                            <div className="member-cell__meta">{s.title}</div>
                          </div>
                        </Link>
                      </td>
                      {keys.map((k) => {
                        const d = asDate(k);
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
                                onClick={() => shiftDialog(k, s, r)}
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
                        <b>
                          {Math.round(
                            keys.reduce((n, k) => n + (sAt(k, s.id)?.hours || 0), 0) * 10,
                          ) / 10}
                        </b>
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
                        {preset(b).label}{" "}
                      </span>
                    ))}
                  </span>
                </td>
                {keys.map((k) => (
                  <td key={k}>
                    <div className="cover">
                      {BANDS.map((b) => {
                        const n = r.coverage[k]?.[b] ?? 0;
                        return (
                          <span
                            key={b}
                            className={`cover__n shift--${b}`}
                            title={`${n} on ${preset(b).label.toLowerCase()} shifts`}
                          >
                            {n}
                          </span>
                        );
                      })}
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

/** This week's public holidays, above the grid (shared with the demo roster). */
export function HolidayCallout({
  list,
  onCover,
}: {
  list: { k: string; h: Holiday }[];
  /** Editors get a "Fill cover" button per holiday. */
  onCover?: (k: string, h: Holiday) => void;
}) {
  const anyExpected = list.some((x) => x.h.expected);
  return (
    <div className="callout callout--holiday" style={{ alignItems: "flex-start" }}>
      <Icon name="calendar" className="icon--sm" />
      <div>
        <b>{list.length === 1 ? "Public holiday this week" : "Public holidays this week"}</b>
        <ul className="clash-list">
          {list.map(({ k, h }) => (
            <li key={k + h.name}>
              {asDate(k).toLocaleDateString("en-GB", {
                weekday: "short",
                day: "numeric",
                month: "short",
              })}
              : {h.name}
              {h.expected ? " (expected)" : ""}
              {onCover ? (
                <>
                  {" "}
                  <button
                    className="link-cta"
                    type="button"
                    style={{ fontSize: "inherit" }}
                    onClick={() => onCover(k, h)}
                  >
                    Fill cover
                  </button>
                </>
              ) : null}
            </li>
          ))}
        </ul>
        {anyExpected ? (
          <span className="text-3" style={{ fontSize: "var(--fs-sm)" }}>
            Expected dates depend on the Federal Government’s announcement.
          </span>
        ) : null}
      </div>
    </div>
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

type RosterStaff = RosterView["staff"][number];

function shiftDialog(date: string, s: RosterStaff, view: RosterView) {
  return openDialog((done) => (
    <ShiftDialog date={date} s={s} view={view} done={() => done(undefined)} />
  ));
}

function ShiftDialog({
  date,
  s,
  view,
  done,
}: {
  date: string;
  s: RosterStaff;
  view: RosterView;
  done: () => void;
}) {
  const cur = view.shifts[date]?.[s.id] ?? null;
  const [start, setStart] = useState(cur ? cur.start : "08:00");
  const [end, setEnd] = useState(cur ? cur.end : "16:00");
  const [also, setAlso] = useState<string[]>([]);
  const [err, setErr] = useState("");
  const [busy, setBusy] = useState(false);
  const dd = asDate(date);
  // Instant preview with the same band and hour rules the server applies (§12).
  const x = start && end && start !== end ? C.shiftInfo({ start, end }) : null;
  const first = s.name.split(" ")[0] === "Dr." ? s.name : s.name.split(" ")[0];
  const presets: RosterPreset[] = view.presets;

  async function send(shifts: ShiftChange[], success: string) {
    setBusy(true);
    setErr("");
    const r = await runApi(() => rosterService.setShifts(shifts), {
      success,
      onFieldErrors: (f) => setErr(Object.values(f)[0]),
      onError: (e) => setErr(e.message),
    });
    setBusy(false);
    if (r) {
      storeWeek(r);
      done();
    }
  }

  function save(e: FormEvent) {
    e.preventDefault();
    if (busy) return;
    if (!start || !end) return setErr("Choose a start and end time.");
    if (start === end) return setErr("The shift can’t start and end at the same time.");
    const targets = [date, ...also];
    void send(
      targets.map((k) => ({ date: k, staffId: s.id, start, end })),
      `${s.name}: ${x!.label}${targets.length > 1 ? ` on ${targets.length} days` : ""}.`,
    );
  }

  return (
    <Modal className="modal modal--md" onClose={done}>
      <form noValidate style={{ display: "contents" }} onSubmit={save}>
        <div className="modal__head">
          <div className="member-cell">
            <Avatar person={{ name: noDr(s.name), photo: s.photo }} />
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
              {presets.map((p) => (
                <button
                  key={p.key}
                  type="button"
                  className={cx(
                    "preset",
                    `shift--${p.key}`,
                    p.start === start && p.end === end && "is-on",
                  )}
                  onClick={() => {
                    setStart(p.start);
                    setEnd(p.end);
                  }}
                >
                  <b>{p.label}</b>
                  <small>{p.time}</small>
                </button>
              ))}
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
              {view.days.map((k) => {
                const d = asDate(k);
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
              disabled={busy}
              onClick={() =>
                send(
                  [{ date, staffId: s.id, remove: true }],
                  `${s.name} is off on ${dd.toLocaleDateString("en-GB", { weekday: "long" })}.`,
                )
              }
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
            <button className="btn btn--primary" type="submit" disabled={busy}>
              {busy ? "Saving…" : "Save shift"}
            </button>
          </div>
        </div>
      </form>
    </Modal>
  );
}
