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

import { Select } from "./fields";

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
  /**
   * Server paging (API lists): `rows` is the current page only. `page` is 1-based.
   * Pair it with `usePaging()` so filters reset to page 1.
   */
  server?: ServerPaging;
  /** Show skeleton rows (first load). */
  loading?: boolean;
}

export interface ServerPaging {
  page: number;
  size: number;
  total: number;
  onPage: (page: number) => void;
  onSize?: (size: number) => void;
}

/** Page state for a server-paged table that resets to page 1 when `resetKey` changes. */
export function usePaging(resetKey: string, initialSize = 10) {
  const [state, setState] = useState({ page: 1, size: initialSize, key: resetKey });
  const page = state.key === resetKey ? state.page : 1;
  return {
    page,
    size: state.size,
    /** zero-based page for the API */
    apiPage: page - 1,
    setPage: (p: number) => setState({ page: p, size: state.size, key: resetKey }),
    setSize: (s: number) => setState({ page: 1, size: s, key: resetKey }),
    /** props for <DataTable server> once the total is known */
    server: (total: number): ServerPaging => ({
      page,
      size: state.size,
      total,
      onPage: (p) => setState({ page: p, size: state.size, key: resetKey }),
      onSize: (s) => setState({ page: 1, size: s, key: resetKey }),
    }),
  };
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
  server,
  loading = false,
}: DataTableProps<T>) {
  const [localSize, setLocalSize] = useState(initialSize);
  const [state, setState] = useState({ page: 1, key: resetKey });
  const size = server ? server.size : localSize;
  const count = server ? server.total : rows.length;
  // a new filter (resetKey) starts again from page 1
  const pageRaw = server ? server.page : state.key === resetKey ? state.page : 1;
  const pages = Math.max(1, Math.ceil(count / size));
  const page = Math.min(pageRaw, pages);
  const goTo = (p: number) => {
    const next = Math.min(Math.max(1, p), pages);
    if (server) server.onPage(next);
    else setState({ page: next, key: resetKey });
  };
  const setSize = (n: number) => {
    if (server) server.onSize?.(n);
    else {
      setLocalSize(n);
      setState({ page: 1, key: resetKey });
    }
  };

  const start = (page - 1) * size;
  const slice = server ? rows : rows.slice(start, start + size);
  const from = count ? start + 1 : 0;
  const to = Math.min(page * size, count);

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
          <tbody aria-busy={loading || undefined}>
            {loading && !slice.length ? (
              Array.from({ length: Math.min(size, 6) }, (_, i) => (
                <tr key={`sk-${i}`} aria-hidden>
                  {columns.map((c) => (
                    <td key={c.key}>
                      <span
                        className="bone"
                        style={{
                          display: "block",
                          height: 12,
                          width: `${50 + ((i * 17 + c.key.length * 7) % 40)}%`,
                        }}
                      />
                    </td>
                  ))}
                </tr>
              ))
            ) : slice.length ? (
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
              <Select
                className="select--sm"
                aria-label="Rows per page"
                value={String(size)}
                options={pageSizes.map(String)}
                onChange={(x) => setSize(+x)}
              />{" "}
              per page
            </label>
          ) : null}
          <span>
            {from}–{to} of {count}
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
