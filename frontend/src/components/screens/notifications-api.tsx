"use client";

/**
 * Notifications against the real API (contract §14): the page (All / Unread, filter by
 * type, grouped by day, Open, Mark as read, Mark all as read, Show more) and the top-bar
 * bell. Same markup as the demo (`notifications.tsx`, `app-shell.tsx`); only the data
 * source differs. The server sends `type` and a `{ type, id }` link, and the unread count.
 *
 * Author: Adedara Samuel
 */
import Link from "next/link";
import { useEffect, useRef, useState } from "react";

import { Select } from "@/components/tm/fields";
import { Icon, type IconName } from "@/components/tm/icon";
import { LoadError } from "@/components/tm/load-error";
import { TableSkeleton } from "@/components/tm/loading";
import { toast } from "@/components/tm/overlay";
import { Screen } from "@/components/tm/screen";
import { useOutside } from "@/components/tm/use-outside";
import { routes } from "@/config/routes";
import {
  markAllRead,
  markRead,
  useNotificationPages,
  useNotifications,
  useUnreadCount,
} from "@/hooks/queries/use-notifications";
import { ApiError } from "@/lib/api/api-error";
import { refHref } from "@/lib/api/refs";
import { getQueryClient } from "@/lib/query/query-client";
import { queryKeys } from "@/lib/query/query-keys";
import * as C from "@/lib/tm/core";
import { cx } from "@/lib/tm/cx";
import { ago, date, plural, time } from "@/lib/tm/format";
import { useSticky } from "@/lib/tm/use-sticky";
import type { ApiNotification, NotificationType } from "@/types/api-models";

import { PageHeader, Tabs } from "./common";

const KINDS: [NotificationType, string, IconName][] = [
  ["consult", "Consultation", "stethoscope"],
  ["pharmacy", "Pharmacy", "pill"],
  ["lab", "Laboratory", "flask"],
  ["bill", "Finance", "wallet"],
  ["roster", "Roster", "calendar"],
  ["other", "General", "bell"],
];
const kindOf = (t: NotificationType) => KINDS.find(([k]) => k === t) ?? KINDS[5];

/** The server's unread count wins over the bell's last poll. */
function syncUnread(unread: number | undefined) {
  if (unread === undefined) return;
  getQueryClient().setQueryData(queryKeys.notifications.unread(), { unread });
}

async function readAll() {
  try {
    await markAllRead();
    toast("All notifications marked as read.");
  } catch (e) {
    toast(ApiError.from(e).message, { tone: "danger" });
  }
}

/* ------------------------------------------------------------------ */
/* Page                                                                */
/* ------------------------------------------------------------------ */

export function ApiNotificationsScreen() {
  const [ui, setUi] = useSticky("notes.api", {
    show: "all" as "all" | "unread",
    kind: "" as NotificationType | "",
  });
  const q = useNotificationPages({ show: ui.show, type: ui.kind });
  // "All (n)" needs the total of every notification, whatever the filter: one tiny call.
  const total = useNotifications({ size: 1 });
  const first = q.data?.pages[0];
  const unread = first?.unread ?? total.data?.unread ?? 0;
  useEffect(() => syncUnread(first?.unread), [first?.unread]);

  const list = q.data?.pages.flatMap((p) => p.content) ?? [];
  const types = total.data?.types ?? first?.types ?? [];
  const kinds = KINDS.filter(([k]) => types.includes(k));
  const left = (first?.totalElements ?? 0) - list.length;

  const today = C.day();
  const yesterday = C.day(new Date(C.now().getTime() - 86400000));
  const dayLabel = (at: string) => {
    const k = C.day(at);
    return k === today ? "Today" : k === yesterday ? "Yesterday" : date(at);
  };
  const groups: { g: string; items: ApiNotification[] }[] = [];
  list.forEach((n) => {
    const g = dayLabel(n.at);
    if (!groups.length || groups[groups.length - 1].g !== g) groups.push({ g, items: [] });
    groups[groups.length - 1].items.push(n);
  });

  return (
    <Screen title="Notifications">
      <PageHeader
        title="Notifications"
        lede={`${unread ? `${plural(unread, "unread notification")}.` : "You’re all caught up."} Notifications marked “also emailed” were sent to your inbox too.`}
      >
        {unread ? (
          <button className="btn btn--secondary" type="button" onClick={() => void readAll()}>
            <Icon name="check" className="icon--sm" />
            Mark all as read
          </button>
        ) : null}
      </PageHeader>
      <section className="panel">
        <div className="panel__title-row">
          <Tabs
            style={{ width: "auto", border: 0 }}
            tabs={[
              ["all", `All (${total.data?.totalElements ?? "…"})`],
              ["unread", `Unread (${unread})`],
            ]}
            value={ui.show}
            onChange={(k) => setUi({ ...ui, show: k })}
          />
          {kinds.length > 1 ? (
            <Select
              aria-label="Type"
              style={{ width: "auto" }}
              value={ui.kind}
              onChange={(k) => setUi({ ...ui, kind: k as NotificationType | "" })}
              options={[
                { value: "", label: "All types" },
                ...kinds.map(([k, l]) => ({ value: k, label: l })),
              ]}
            />
          ) : null}
        </div>
        {q.isError ? (
          <LoadError error={q.error} retry={() => q.refetch()} />
        ) : q.isPending ? (
          <TableSkeleton rows={5} cols={2} />
        ) : list.length ? (
          <>
            {groups.map((g) => (
              <div key={g.g} className="np-group">
                <div className="np-day">{g.g}</div>
                {g.items.map((n) => (
                  <Item key={n.id} n={n} />
                ))}
              </div>
            ))}
            {q.hasNextPage ? (
              <div style={{ textAlign: "center", marginTop: 16 }}>
                <button
                  className="btn btn--secondary"
                  type="button"
                  disabled={q.isFetchingNextPage}
                  onClick={() => void q.fetchNextPage()}
                >
                  {q.isFetchingNextPage ? "Loading…" : `Show more (${left} left)`}
                </button>
              </div>
            ) : null}
          </>
        ) : (
          <div className="empty-state">
            <span className="chip-icon">
              <Icon name="bell" className="icon--lg" />
            </span>
            <h2>{ui.show === "unread" ? "No unread notifications" : "No notifications yet"}</h2>
            <p>
              Updates about your work, like results ready or refunds to approve, will show here.
            </p>
          </div>
        )}
      </section>
    </Screen>
  );
}

function Item({ n }: { n: ApiNotification }) {
  const [, label, icon] = kindOf(n.type);
  const href = refHref(n.link);
  return (
    <div className={cx("np-item", !n.read && "is-unread")}>
      <span className="np-icon">
        <Icon name={icon} className="icon--sm" />
      </span>
      <div className="np-body">
        <div className="np-text">{n.text}</div>
        <div className="np-meta">
          {label} · {time(n.at)} · {ago(n.at)}
          {n.email ? (
            <>
              {" · "}
              <span className="np-mail">
                <Icon name="mail" className="icon--sm" /> also emailed
              </span>
            </>
          ) : null}
        </div>
      </div>
      <div className="np-actions">
        {href ? (
          <Link
            className="btn btn--secondary btn--sm"
            href={href}
            onClick={() => void (n.read ? null : markRead(n.id))}
          >
            Open
          </Link>
        ) : null}
        {n.read ? null : (
          <button
            className="btn btn--ghost btn--sm"
            type="button"
            onClick={() => void markRead(n.id)}
          >
            Mark as read
          </button>
        )}
      </div>
    </div>
  );
}

/* ------------------------------------------------------------------ */
/* Top-bar bell                                                        */
/* ------------------------------------------------------------------ */

export function ApiNotes() {
  const [open, setOpen] = useState(false);
  const btn = useRef<HTMLButtonElement>(null);
  const box = useRef<HTMLDivElement>(null);
  useOutside([btn, box], open, () => setOpen(false));

  const count = useUnreadCount();
  // The dropdown's list (§14.1: ?size=30) is fetched only while it is open.
  const q = useNotifications({ size: 30 }, open);
  useEffect(() => syncUnread(q.data?.unread), [q.data?.unread]);
  const unread = count.data?.unread ?? 0;
  const list = q.data?.content ?? [];

  return (
    <>
      <button
        ref={btn}
        className="icon-btn"
        type="button"
        aria-haspopup="true"
        aria-expanded={open}
        aria-label={unread ? `Notifications, ${unread} unread` : "Notifications"}
        onClick={() => setOpen((v) => !v)}
      >
        <Icon name="bell" />
        <span className="icon-btn__dot" hidden={!unread} />
      </button>
      <div className="notes" ref={box} hidden={!open}>
        {open ? (
          <>
            <div className="notes__head">
              <b>Notifications</b>
              {unread ? (
                <button
                  className="link-cta"
                  type="button"
                  style={{ fontSize: "var(--fs-sm)" }}
                  onClick={() => void readAll()}
                >
                  Mark all read
                </button>
              ) : null}
            </div>
            {q.isError ? (
              <div style={{ padding: 12 }}>
                <LoadError error={q.error} retry={() => q.refetch()} />
              </div>
            ) : q.isPending ? (
              <p className="text-2" style={{ padding: 16 }}>
                Loading…
              </p>
            ) : list.length ? (
              <div className="notes__list">
                {list.map((n) => (
                  <Link
                    key={n.id}
                    className={cx("note", !n.read && "is-unread")}
                    href={refHref(n.link) ?? routes.notifications}
                    onClick={() => {
                      if (!n.read) void markRead(n.id);
                      setOpen(false);
                    }}
                  >
                    <span className="note__dot" />
                    <span>
                      <span className="note__text">{n.text}</span>
                      <span className="note__meta">
                        {ago(n.at)}
                        {n.email ? " · also emailed" : ""}
                      </span>
                    </span>
                  </Link>
                ))}
              </div>
            ) : (
              <p className="text-2" style={{ padding: 16 }}>
                You’re all caught up.
              </p>
            )}
            <Link
              className="notes__foot"
              href={routes.notifications}
              onClick={() => setOpen(false)}
            >
              View all notifications <Icon name="arrow-right" className="icon--sm" />
            </Link>
          </>
        ) : null}
      </div>
    </>
  );
}
