"use client";

/**
 * DataTable: the design's paginated table (TM.table) as a React component.
 * - Client-side pagination with the same page list (1 … 4 5 6 … 12).
 * - Optional "View N per page" picker.
 * - Row click is ignored when the click lands on an input, button or link.
 *
 * When the backend paginates, pass the current page of rows plus
 * `total`/`page`/`onPage` (server mode) instead of every row.
 *
 * Author: Adedara Samuel
 */
import { cx } from "@/lib/tm/cx";
import { type CSSProperties, type MouseEvent, type ReactNode, useState } from "react";

export interface Column<T> {
  key: string;
  label: ReactNode;
  render?: (row: T) => ReactNode;
  className?: string;
  width?: string;
}

export interface DataTableProps<T> {
  columns: Column<T>[];
  rows: T[];
  rowId?: (row: T) => string;
  pageSize?: number;
  pageSizes?: number[];
  className?: string;
  empty?: { title?: string; text?: string };
  onRowClick?: (row: T) => void;
  rowClassName?: (row: T) => string;
  /** Changes reset the table to page 1 (e.g. a filter string). */
  resetKey?: string;
}

function pageList(n: number, cur: number): (number | "…")[] {
  if (n <= 7) return Array.from({ length: n }, (_, i) => i + 1);
  const list = [...new Set([1, n, cur, cur - 1, cur + 1])]
    .filter((p) => p >= 1 && p <= n)
    .sort((a, b) => a - b);
  const out: (number | "…")[] = [];
  list.forEach((p, i) => {
    if (i && p - list[i - 1] > 1) out.push("…");
    out.push(p);
  });
  return out;
}

export function DataTable<T>({
  columns,
  rows,
  rowId = (r) => String((r as { id?: string }).id),
  pageSize: initialSize = 5,
  pageSizes,
  className = "",
  empty = {},
  onRowClick,
  rowClassName,
  resetKey = "",
}: DataTableProps<T>) {
  const [size, setSize] = useState(initialSize);
  const [state, setState] = useState({ page: 1, key: resetKey });
  // a new filter (resetKey) starts again from page 1
  const pageRaw = state.key === resetKey ? state.page : 1;
  const pages = Math.max(1, Math.ceil(rows.length / size));
  const page = Math.min(pageRaw, pages);
  const goTo = (p: number) => setState({ page: Math.min(Math.max(1, p), pages), key: resetKey });

  const start = (page - 1) * size;
  const slice = rows.slice(start, start + size);
  const from = rows.length ? start + 1 : 0;
  const to = Math.min(page * size, rows.length);

  const onClick = (row: T) => (e: MouseEvent<HTMLTableRowElement>) => {
    if (!onRowClick) return;
    if ((e.target as HTMLElement).closest("input, button, a, select, label")) return;
    onRowClick(row);
  };

  return (
    <div className="stack" style={{ "--gap": "20px" } as CSSProperties}>
      <div className="table-wrap">
        <table className={cx("table", className)}>
          <thead>
            <tr>
              {columns.map((c) => (
                <th
                  key={c.key}
                  className={c.className}
                  style={c.width ? { width: c.width } : undefined}
                >
                  {c.label}
                </th>
              ))}
            </tr>
          </thead>
          <tbody>
            {slice.length ? (
              slice.map((r) => (
                <tr key={rowId(r)} onClick={onClick(r)} className={rowClassName?.(r)}>
                  {columns.map((c) => (
                    <td key={c.key} className={c.className}>
                      {c.render ? c.render(r) : String((r as Record<string, unknown>)[c.key] ?? "")}
                    </td>
                  ))}
                </tr>
              ))
            ) : (
              <tr>
                <td colSpan={columns.length} className="table-empty">
                  <strong>{empty.title || "Nothing here yet"}</strong>
                  {empty.text || ""}
                </td>
              </tr>
            )}
          </tbody>
        </table>
      </div>
      <div className="pagination" aria-label="Pagination" hidden={pages <= 1 && !pageSizes}>
        <div className="pagination__info">
          {pageSizes ? (
            <label className="pagination__size">
              View{" "}
              <select
                className="select select--sm"
                aria-label="Rows per page"
                value={size}
                onChange={(e) => {
                  setSize(+e.target.value);
                  setState({ page: 1, key: resetKey });
                }}
              >
                {pageSizes.map((s) => (
                  <option key={s}>{s}</option>
                ))}
              </select>{" "}
              per page
            </label>
          ) : null}
          <span>
            {from}–{to} of {rows.length}
          </span>
        </div>
        <div className="pagination__pages">
          <button
            className="pagination__btn"
            type="button"
            disabled={page === 1}
            onClick={() => goTo(page - 1)}
          >
            Previous
          </button>
          {pageList(pages, page).map((p, i) =>
            p === "…" ? (
              <span key={`gap-${i}`} className="pagination__gap">
                …
              </span>
            ) : (
              <button
                key={p}
                type="button"
                className={cx("pagination__btn", p === page && "is-current")}
                aria-current={p === page ? "page" : undefined}
                onClick={() => goTo(p)}
              >
                {p}
              </button>
            ),
          )}
          <button
            className="pagination__btn"
            type="button"
            disabled={page === pages}
            onClick={() => goTo(page + 1)}
          >
            Next
          </button>
        </div>
      </div>
    </div>
  );
}
