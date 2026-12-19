"use client";

/**
 * Charts drawn as SVG exactly like the design: an area chart (monotone
 * curves, gradient fill, hover cursor + tooltip, legend toggles), a grouped
 * bar chart and a donut with a value legend. Colours are CSS tokens
 * (e.g. "--brand-600") so light/dark themes just work.
 *
 * Author: Adedara Samuel
 */
import { cx } from "@/lib/tm/cx";
import { type CSSProperties, type PointerEvent, useEffect, useId, useRef, useState } from "react";

import { day, now, sum } from "@/lib/tm/core";
import { date, format, money } from "@/lib/tm/format";

export interface Series {
  key: string;
  name: string;
  /** A CSS custom property, e.g. "--brand-600". */
  color: string;
  values: number[];
}

/* ---------- helpers ---------- */

function niceMax(v: number) {
  const exp = Math.pow(10, Math.floor(Math.log10(v)));
  const f = v / exp;
  const nice = f <= 1 ? 1 : f <= 2 ? 2 : f <= 2.5 ? 2.5 : f <= 5 ? 5 : 10;
  return nice * exp;
}

/** Monotone cubic path (no overshoot below zero). */
function smoothPath(pts: [number, number][]) {
  const n = pts.length;
  if (n < 2) return n ? `M${pts[0][0]},${pts[0][1]}` : "";
  const dx: number[] = [];
  const m: number[] = [];
  const t: number[] = [];
  for (let i = 0; i < n - 1; i++) {
    dx[i] = pts[i + 1][0] - pts[i][0];
    m[i] = (pts[i + 1][1] - pts[i][1]) / dx[i];
  }
  t[0] = m[0];
  t[n - 1] = m[n - 2];
  for (let i = 1; i < n - 1; i++) t[i] = m[i - 1] * m[i] <= 0 ? 0 : (m[i - 1] + m[i]) / 2;
  for (let i = 0; i < n - 1; i++) {
    if (m[i] === 0) {
      t[i] = t[i + 1] = 0;
      continue;
    }
    const a = t[i] / m[i];
    const b = t[i + 1] / m[i];
    const s = a * a + b * b;
    if (s > 9) {
      const k = 3 / Math.sqrt(s);
      t[i] = k * a * m[i];
      t[i + 1] = k * b * m[i];
    }
  }
  let d = `M${pts[0][0]},${pts[0][1]}`;
  for (let i = 0; i < n - 1; i++) {
    const h = dx[i] / 3;
    d += `C${pts[i][0] + h},${pts[i][1] + t[i] * h} ${pts[i + 1][0] - h},${pts[i + 1][1] - t[i + 1] * h} ${pts[i + 1][0]},${pts[i + 1][1]}`;
  }
  return d;
}

/** Element size, kept up to date with a ResizeObserver. */
function useSize<T extends HTMLElement>() {
  const ref = useRef<T>(null);
  const [size, setSize] = useState({ w: 0, h: 0 });
  useEffect(() => {
    const el = ref.current;
    if (!el) return;
    const ro = new ResizeObserver(() => setSize({ w: el.clientWidth, h: el.clientHeight }));
    ro.observe(el);
    return () => ro.disconnect();
  }, []);
  return [ref, size] as const;
}

function Legend({
  series,
  hidden,
  onToggle,
}: {
  series: Series[];
  hidden: Set<string>;
  onToggle: (k: string) => void;
}) {
  return (
    <div className="chart-legend">
      {series.map((s) => (
        <button
          key={s.key}
          type="button"
          className="chart-legend__item"
          aria-pressed={!hidden.has(s.key)}
          style={{ "--c": `var(${s.color})` } as CSSProperties}
          onClick={() => onToggle(s.key)}
        >
          <span className="chart-legend__swatch" />
          {s.name}
        </button>
      ))}
    </div>
  );
}

function useHidden(series: Series[], initial: string[] = []) {
  const [hidden, setHidden] = useState(() => new Set(initial));
  const toggle = (k: string) =>
    setHidden((h) => {
      if (!h.has(k) && h.size === series.length - 1) return h; // keep at least one series
      const n = new Set(h);
      if (n.has(k)) n.delete(k);
      else n.add(k);
      return n;
    });
  return [hidden, toggle] as const;
}

type Tip = { left: number; top: number; i: number } | null;

function Tooltip({
  tip,
  title,
  rows,
}: {
  tip: Tip;
  title: string;
  rows: { name: string; color: string; value: string }[];
}) {
  return (
    <div
      className={cx("chart__tooltip", tip && "is-visible")}
      aria-hidden="true"
      style={tip ? { transform: `translate(${Math.max(0, tip.left)}px, ${tip.top}px)` } : undefined}
    >
      {tip ? (
        <>
          <div className="chart__tooltip-title">{title}</div>
          {rows.map((r) => (
            <div
              key={r.name}
              className="chart__tooltip-row"
              style={{ "--c": `var(${r.color})` } as CSSProperties}
            >
              <i />
              {r.name}
              <b>{r.value}</b>
            </div>
          ))}
        </>
      ) : null}
    </div>
  );
}

/* ---------- Area chart ---------- */

export function AreaChart({
  labels,
  series,
  xFormat = (l) => String(l),
  tipFormat = (l) => String(l),
  yFormat = format.nairaCompact,
  valueFormat = (v) => format.naira(v),
  ariaLabel = "Activity chart",
  legend = true,
  className = "",
  style,
}: {
  labels: string[];
  series: Series[];
  xFormat?: (l: string) => string;
  tipFormat?: (l: string, i: number) => string;
  yFormat?: (v: number) => string;
  valueFormat?: (v: number) => string;
  ariaLabel?: string;
  legend?: boolean;
  className?: string;
  style?: CSSProperties;
}) {
  const uid = useId().replace(/:/g, "");
  const [ref, { w: W, h: H }] = useSize<HTMLDivElement>();
  const [hidden, toggle] = useHidden(series);
  const [tip, setTip] = useState<Tip>(null);
  const tipRef = useRef<HTMLDivElement>(null);
  const [revealed, setRevealed] = useState(false);
  useEffect(() => {
    if (W && !revealed) {
      const t = setTimeout(() => setRevealed(true), 1200);
      return () => clearTimeout(t);
    }
  }, [W, revealed]);

  const pad = { t: 10, r: 12, b: 30, l: 56 };
  const vis = series.filter((s) => !hidden.has(s.key));
  const n = labels.length;
  const max = niceMax(Math.max(1, ...vis.flatMap((s) => s.values)));
  const step = n > 1 ? (W - pad.l - pad.r) / (n - 1) : 0;
  const x = (i: number) => pad.l + i * step;
  const y = (v: number) => pad.t + (H - pad.t - pad.b) * (1 - v / max);
  const every = Math.max(1, Math.ceil(n / Math.max(2, Math.floor((W - pad.l) / 64))));

  const showAt = (e: PointerEvent<SVGSVGElement>) => {
    if (!n) return;
    const r = e.currentTarget.getBoundingClientRect();
    const i = Math.min(n - 1, Math.max(0, Math.round((e.clientX - r.left - pad.l) / (step || 1))));
    const cx = x(i);
    const tw = tipRef.current?.firstElementChild
      ? (tipRef.current.firstElementChild as HTMLElement).offsetWidth
      : 160;
    const left = cx + 16 + tw > W ? cx - 16 - tw : cx + 16;
    setTip({ left, top: pad.t + 8, i });
  };

  return (
    <>
      <div ref={ref} className={cx("chart", className)} style={style}>
        {W && H ? (
          <svg
            role="img"
            aria-label={ariaLabel}
            onPointerMove={showAt}
            onPointerDown={showAt}
            onPointerLeave={() => setTip(null)}
          >
            <defs>
              {vis.map((s) => (
                <linearGradient key={s.key} id={`${uid}-${s.key}`} x1="0" y1="0" x2="0" y2="1">
                  <stop offset="0" stopColor={`var(${s.color})`} stopOpacity="0.2" />
                  <stop offset="1" stopColor={`var(${s.color})`} stopOpacity="0.02" />
                </linearGradient>
              ))}
            </defs>
            <g className="chart__grid">
              {[0, 1, 2, 3, 4].map((k) => {
                const yy = y((max * k) / 4);
                return <line key={k} x1={pad.l} x2={W - pad.r} y1={yy} y2={yy} />;
              })}
            </g>
            {[0, 1, 2, 3, 4].map((k) => {
              const v = (max * k) / 4;
              return (
                <text
                  key={k}
                  className="chart__ylabel"
                  x={pad.l - 12}
                  y={y(v) + 4}
                  textAnchor="end"
                >
                  {yFormat(v)}
                </text>
              );
            })}
            {labels.map((l, i) =>
              (i % every === 0 || i === n - 1) && !(i !== n - 1 && n - 1 - i < every / 2) ? (
                <text key={i} className="chart__xlabel" x={x(i)} y={H - 8} textAnchor="middle">
                  {xFormat(l)}
                </text>
              ) : null,
            )}
            <g className={revealed ? "" : "chart__reveal"}>
              {vis.map((s) => {
                const line = smoothPath(s.values.map((v, i) => [x(i), y(v)]));
                const area = `${line}L${x(n - 1)},${y(0)}L${x(0)},${y(0)}Z`;
                return (
                  <g key={s.key}>
                    <path d={area} fill={`url(#${uid}-${s.key})`} />
                    <path className="chart__line" d={line} stroke={`var(${s.color})`} />
                  </g>
                );
              })}
            </g>
            <g className="chart__hover" style={{ display: tip ? undefined : "none" }}>
              {tip ? (
                <>
                  <line
                    className="chart__cursor"
                    x1={x(tip.i)}
                    x2={x(tip.i)}
                    y1={pad.t}
                    y2={H - pad.b}
                  />
                  {vis.map((s) => (
                    <circle
                      key={s.key}
                      className="chart__dot"
                      r={5}
                      fill={`var(${s.color})`}
                      cx={x(tip.i)}
                      cy={y(s.values[tip.i])}
                    />
                  ))}
                </>
              ) : null}
            </g>
            <rect
              x={pad.l}
              y={0}
              width={Math.max(0, W - pad.l - pad.r)}
              height={H}
              fill="transparent"
            />
          </svg>
        ) : null}
        <div ref={tipRef} style={{ display: "contents" }}>
          <Tooltip
            tip={tip}
            title={tip ? tipFormat(labels[tip.i], tip.i) : ""}
            rows={
              tip
                ? vis.map((s) => ({
                    name: s.name,
                    color: s.color,
                    value: valueFormat(s.values[tip.i]),
                  }))
                : []
            }
          />
        </div>
      </div>
      {legend && series.length > 1 ? (
        <Legend series={series} hidden={hidden} onToggle={toggle} />
      ) : null}
    </>
  );
}

/* ---------- Grouped bar chart ---------- */

export function BarChart({
  labels,
  tipLabels,
  series,
  yFormat = format.nairaCompact,
  valueFormat = (v) => format.naira(v),
  ariaLabel = "Bar chart",
  legend = true,
  hiddenKeys,
  className = "",
  style,
}: {
  labels: string[];
  tipLabels?: string[];
  series: Series[];
  yFormat?: (v: number) => string;
  valueFormat?: (v: number) => string;
  ariaLabel?: string;
  legend?: boolean;
  hiddenKeys?: string[];
  className?: string;
  style?: CSSProperties;
}) {
  const [ref, { w: W, h: H }] = useSize<HTMLDivElement>();
  const [hidden, toggle] = useHidden(series, hiddenKeys);
  const [tip, setTip] = useState<Tip>(null);
  const tipRef = useRef<HTMLDivElement>(null);

  const pad = { t: 10, r: 8, b: 30, l: 56 };
  const n = labels.length;
  const vis = series.filter((s) => !hidden.has(s.key));
  const max = niceMax(Math.max(1, ...vis.flatMap((s) => s.values)));
  const gw = (W - pad.l - pad.r) / Math.max(1, n);
  const inner = gw * 0.72;
  const bw = vis.length ? Math.max(2, Math.min(28, inner / vis.length)) : 0;
  const y = (v: number) => pad.t + (H - pad.t - pad.b) * (1 - v / max);
  const every = Math.max(1, Math.ceil(n / Math.max(2, Math.floor((W - pad.l) / 58))));

  const move = (e: PointerEvent<SVGSVGElement>) => {
    const r = e.currentTarget.getBoundingClientRect();
    const i = Math.floor((e.clientX - r.left - pad.l) / gw);
    if (i < 0 || i >= n) {
      setTip(null);
      return;
    }
    const cx = pad.l + i * gw + gw / 2;
    const tw = tipRef.current?.firstElementChild
      ? (tipRef.current.firstElementChild as HTMLElement).offsetWidth
      : 160;
    setTip({ left: cx + 14 + tw > W ? cx - 14 - tw : cx + 14, top: 8, i });
  };

  return (
    <>
      <div ref={ref} className={cx("chart", className)} style={style}>
        {W && H ? (
          <svg
            role="img"
            aria-label={ariaLabel}
            onPointerMove={move}
            onPointerLeave={() => setTip(null)}
          >
            <g className="chart__grid">
              {[0, 1, 2, 3, 4].map((k) => {
                const v = (max * k) / 4;
                return (
                  <g key={k}>
                    <line x1={pad.l} x2={W - pad.r} y1={y(v)} y2={y(v)} />
                    <text className="chart__ylabel" x={pad.l - 10} y={y(v) + 4} textAnchor="end">
                      {yFormat(v)}
                    </text>
                  </g>
                );
              })}
            </g>
            <rect
              className="chart__band"
              y={pad.t}
              height={H - pad.t - pad.b}
              width={gw}
              x={pad.l + (tip?.i ?? 0) * gw}
              visibility={tip ? "visible" : "hidden"}
            />
            {labels.map((lab, i) => {
              const gx = pad.l + i * gw + (gw - bw * vis.length) / 2;
              return (
                <g key={i}>
                  {vis.map((s, k) => {
                    const v = s.values[i] || 0;
                    const top = y(v);
                    const h = Math.max(v ? 2 : 0, H - pad.b - top);
                    return (
                      <rect
                        key={s.key}
                        x={gx + k * bw + 1}
                        y={H - pad.b - h}
                        width={Math.max(1, bw - 2)}
                        height={h}
                        rx={3}
                        fill={`var(${s.color})`}
                      />
                    );
                  })}
                  {i % every === 0 ? (
                    <text
                      className="chart__xlabel"
                      x={pad.l + i * gw + gw / 2}
                      y={H - 8}
                      textAnchor="middle"
                    >
                      {lab}
                    </text>
                  ) : null}
                </g>
              );
            })}
          </svg>
        ) : null}
        <div ref={tipRef} style={{ display: "contents" }}>
          <Tooltip
            tip={tip}
            title={tip ? (tipLabels ? tipLabels[tip.i] : labels[tip.i]) : ""}
            rows={
              tip
                ? vis.map((s) => ({
                    name: s.name,
                    color: s.color,
                    value: valueFormat(s.values[tip.i] || 0),
                  }))
                : []
            }
          />
        </div>
      </div>
      {legend && series.length > 1 ? (
        <Legend series={series} hidden={hidden} onToggle={toggle} />
      ) : null}
    </>
  );
}

/* ---------- Donut ---------- */

export function Donut({
  items,
  centerLabel,
}: {
  items: { label: string; value: number; color: string }[];
  centerLabel: string;
}) {
  const [hot, setHot] = useState<number | null>(null);
  const total = sum(items, (i) => i.value);
  const R = 100;
  const r = 64;
  const ox = 100;
  const oy = 100;
  let a0 = -Math.PI / 2;
  const p = (a: number, rad: number) => `${ox + rad * Math.cos(a)} ${oy + rad * Math.sin(a)}`;
  const arc = (a1: number, a2: number) => {
    const big = a2 - a1 > Math.PI ? 1 : 0;
    return `M${p(a1, R)}A${R} ${R} 0 ${big} 1 ${p(a2, R)}L${p(a2, r)}A${r} ${r} 0 ${big} 0 ${p(a1, r)}Z`;
  };
  const paths = items.map((it, i) => {
    if (!it.value || !total) return null;
    const span = (it.value / total) * Math.PI * 2;
    const a1 = a0;
    const a2 = a0 + Math.min(span, Math.PI * 2 - 0.0001);
    a0 += span;
    return (
      <path
        key={i}
        d={arc(a1, a2)}
        fill={`var(${it.color})`}
        className={hot === i ? "is-hot" : undefined}
        onPointerOver={() => setHot(i)}
      >
        <title>{`${it.label}: ${money(it.value)}`}</title>
      </path>
    );
  });
  return (
    <div className="donut-wrap" onPointerLeave={() => setHot(null)}>
      <div className={cx("donut", hot != null && "is-hovering")}>
        <svg viewBox="0 0 200 200" role="img" aria-label={`${centerLabel} by hospital`}>
          {total ? (
            paths
          ) : (
            <circle
              cx={ox}
              cy={oy}
              r={(R + r) / 2}
              fill="none"
              stroke="var(--surface-2)"
              strokeWidth={R - r}
            />
          )}
        </svg>
        <div className="donut__center">
          <span>{hot == null ? centerLabel : items[hot].label}</span>
          <b>{money(hot == null ? total : items[hot].value)}</b>
        </div>
      </div>
      <ul className="donut-legend">
        {items.map((it, i) => (
          <li
            key={i}
            className={hot === i ? "is-hot" : undefined}
            style={{ "--c": `var(${it.color})` } as CSSProperties}
            onPointerOver={() => setHot(i)}
          >
            <i />
            <span>{it.label}</span>
            <b>
              {money(it.value)}
              <small>{total ? Math.round((it.value / total) * 100) : 0}%</small>
            </b>
          </li>
        ))}
      </ul>
    </div>
  );
}

/* ---------- Time series ---------- */

const MON = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"];
export type Period = "daily" | "weekly" | "monthly";

/** Totals per day (last 30), week (last 12) or month (last 12) for any dated records. */
export function timeSeries<T>(
  kind: Period,
  rows: T[],
  at: (r: T) => string,
  val: (r: T) => number,
) {
  const n = now();
  const keys: [string, string][] = [];
  const labels: string[] = [];
  const tips: string[] = [];
  if (kind === "daily")
    for (let i = 29; i >= 0; i--) {
      const d = new Date(n);
      d.setDate(d.getDate() - i);
      keys.push([day(d), day(d)]);
      labels.push(`${d.getDate()} ${MON[d.getMonth()]}`);
      tips.push(date(d));
    }
  if (kind === "weekly") {
    const mon = new Date(n);
    mon.setDate(mon.getDate() - ((mon.getDay() + 6) % 7));
    for (let i = 11; i >= 0; i--) {
      const a = new Date(mon);
      a.setDate(a.getDate() - i * 7);
      const b = new Date(a);
      b.setDate(b.getDate() + 6);
      keys.push([day(a), day(b)]);
      labels.push(`${a.getDate()} ${MON[a.getMonth()]}`);
      tips.push(`Week of ${date(a)}`);
    }
  }
  if (kind === "monthly")
    for (let i = 11; i >= 0; i--) {
      const a = new Date(n.getFullYear(), n.getMonth() - i, 1);
      const b = new Date(n.getFullYear(), n.getMonth() - i + 1, 0);
      keys.push([day(a), day(b)]);
      labels.push(MON[a.getMonth()]);
      tips.push(`${MON[a.getMonth()]} ${a.getFullYear()}`);
    }
  const values = keys.map(([a, b]) =>
    sum(
      rows.filter((r) => {
        const d = day(at(r));
        return d >= a && d <= b;
      }),
      val,
    ),
  );
  return { labels, tips, values };
}
