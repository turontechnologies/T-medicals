/**
 * Loading states.
 *
 * - <AppSplash/>: full-screen branded loader while the app boots or redirects
 *   (logo, spinning ring, indeterminate progress bar).
 * - <PageSkeleton/>: shimmer placeholder shaped like a T-Medical page (header,
 *   stat tiles, a table panel). Used by route loading.tsx files and Suspense
 *   fallbacks, so navigation never shows a blank screen.
 * - <TableSkeleton rows cols/>: shimmer rows for a table that is fetching.
 *
 * When the backend lands, TanStack Query's isPending maps onto these.
 * Styles: "Loading" section of src/app/globals.css.
 *
 * Author: Adedara Samuel
 */
import type { CSSProperties } from "react";

import { Icon } from "./icon";

export function AppSplash({ label = "Loading T-Medical" }: { label?: string }) {
  return (
    <div className="tm-splash" role="status" aria-live="polite">
      <div className="tm-splash__mark">
        <span className="tm-splash__ring" aria-hidden="true" />
        <span className="sidebar__logo tm-logo tm-splash__logo">
          <Icon name="activity" />
        </span>
      </div>
      <div className="tm-splash__name">T-Medical</div>
      <div className="tm-splash__bar" aria-hidden="true">
        <span />
      </div>
      <span className="sr-only">{label}…</span>
    </div>
  );
}

/** A shimmering block. */
export function Bone({
  w = "100%",
  h = 14,
  r,
  style,
}: {
  w?: number | string;
  h?: number | string;
  r?: number;
  style?: CSSProperties;
}) {
  return (
    <span
      className="bone"
      style={{ width: w, height: h, borderRadius: r, ...style }}
      aria-hidden="true"
    />
  );
}

export function TableSkeleton({ rows = 6, cols = 5 }: { rows?: number; cols?: number }) {
  return (
    <div className="sk-table" aria-hidden="true">
      <div className="sk-table__head">
        {Array.from({ length: cols }, (_, i) => (
          <Bone key={i} w={`${50 + ((i * 17) % 40)}%`} h={10} />
        ))}
      </div>
      {Array.from({ length: rows }, (_, r) => (
        <div key={r} className="sk-table__row" style={{ animationDelay: `${r * 60}ms` }}>
          <div className="sk-cell-person">
            <Bone w={32} h={32} r={999} />
            <div style={{ flex: 1, display: "grid", gap: 6 }}>
              <Bone w="70%" h={12} />
              <Bone w="45%" h={10} />
            </div>
          </div>
          {Array.from({ length: cols - 1 }, (_, c) => (
            <Bone key={c} w={`${45 + (((r + 1) * (c + 3) * 13) % 45)}%`} h={12} />
          ))}
        </div>
      ))}
    </div>
  );
}

export function PageSkeleton({ tiles = 4 }: { tiles?: number }) {
  return (
    <div className="sk-page" role="status" aria-live="polite">
      <span className="sr-only">Loading…</span>
      <div className="sk-page__header">
        <div style={{ display: "grid", gap: 10, flex: 1 }}>
          <Bone w={240} h={26} r={8} />
          <Bone w={380} h={14} style={{ maxWidth: "80%" }} />
        </div>
        <Bone w={140} h={42} r={12} />
      </div>
      {tiles ? (
        <div className="sk-tiles">
          {Array.from({ length: tiles }, (_, i) => (
            <div key={i} className="sk-tile">
              <Bone w={44} h={44} r={12} />
              <div style={{ display: "grid", gap: 8, flex: 1 }}>
                <Bone w="60%" h={11} />
                <Bone w="40%" h={22} r={6} />
              </div>
            </div>
          ))}
        </div>
      ) : null}
      <section className="panel">
        <div className="sk-toolbar">
          <Bone w={280} h={40} r={12} style={{ maxWidth: "100%" }} />
          <Bone w={150} h={40} r={12} />
          <Bone w={150} h={40} r={12} />
        </div>
        <TableSkeleton />
      </section>
    </div>
  );
}
