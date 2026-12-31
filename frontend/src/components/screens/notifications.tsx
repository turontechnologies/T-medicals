"use client";

/**
 * Notifications (every signed-in user): All / Unread, filter by type, grouped
 * by day, Open (marks read), Mark as read, Mark all as read, Show more.
 *
 * Demo store version. With the API, `notifications-api.tsx` serves the same screen from §14.
 *
 * Author: Adedara Samuel
 */
import Link from "next/link";

import { Select } from "@/components/tm/fields";
import { Icon, type IconName } from "@/components/tm/icon";
import { toast } from "@/components/tm/overlay";
import { Screen } from "@/components/tm/screen";
import { isApiMode } from "@/config/data-source";
import * as C from "@/lib/tm/core";
import { cx } from "@/lib/tm/cx";
import { ago, date, plural, time } from "@/lib/tm/format";
import { useSticky } from "@/lib/tm/use-sticky";
import { useTM } from "@/lib/tm/use-tm";
import type { Notification } from "@/types/domain";

import { PageHeader, Tabs } from "./common";
import { ApiNotificationsScreen } from "./notifications-api";

type Kind = "consult" | "pharmacy" | "lab" | "bill" | "roster" | "other";
const KINDS: [Kind, string, IconName][] = [
  ["consult", "Consultation", "stethoscope"],
  ["pharmacy", "Pharmacy", "pill"],
  ["lab", "Laboratory", "flask"],
  ["bill", "Finance", "wallet"],
  ["roster", "Roster", "calendar"],
  ["other", "General", "bell"],
];
const kindOf = (n: Notification): Kind => {
  const l = n.link || "";
  if (l.includes("consult")) return "consult";
  if (l.includes("pharmacy")) return "pharmacy";
  if (l.includes("lab")) return "lab";
  if (l.includes("bill") || l.includes("finance")) return "bill";
  if (l.includes("roster") || l.includes("staff")) return "roster";
  return "other";
};
const PAGE = 20;

export function NotificationsScreen() {
  return isApiMode ? <ApiNotificationsScreen /> : <DemoNotificationsScreen />;
}

function DemoNotificationsScreen() {
  useTM();
  return (
    <Screen title="Notifications">
      <Notifications />
    </Screen>
  );
}

function Notifications() {
  const [ui, setUi] = useSticky("notes", {
    show: "all" as "all" | "unread",
    kind: "",
    shown: PAGE,
  });
  const all = C.myNotifications()
    .slice()
    .sort((a, b) => b.at.localeCompare(a.at));
  const unread = all.filter((n) => !n.read).length;
  const list = all.filter(
    (n) => (ui.show === "all" || !n.read) && (!ui.kind || kindOf(n) === ui.kind),
  );
  const today = C.day();
  const yesterday = C.day(new Date(C.now().getTime() - 86400000));
  const dayLabel = (at: string) => {
    const k = C.day(at);
    return k === today ? "Today" : k === yesterday ? "Yesterday" : date(at);
  };
  const groups: { g: string; items: Notification[] }[] = [];
  list.slice(0, ui.shown).forEach((n) => {
    const g = dayLabel(n.at);
    if (!groups.length || groups[groups.length - 1].g !== g) groups.push({ g, items: [] });
    groups[groups.length - 1].items.push(n);
  });
  const kinds = KINDS.filter(([k]) => all.some((n) => kindOf(n) === k));
  const refresh = () => setUi({ ...ui });

  return (
    <>
      <PageHeader
        title="Notifications"
        lede={`${unread ? `${plural(unread, "unread notification")}.` : "You’re all caught up."} Notifications marked “also emailed” were sent to your inbox too.`}
      >
        {unread ? (
          <button
            className="btn btn--secondary"
            type="button"
            onClick={() => {
              C.markRead();
              toast("All notifications marked as read.");
            }}
          >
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
              ["all", `All (${all.length})`],
              ["unread", `Unread (${unread})`],
            ]}
            value={ui.show}
            onChange={(k) => setUi({ ...ui, show: k, shown: PAGE })}
          />
          {kinds.length > 1 ? (
            <Select
              aria-label="Type"
              style={{ width: "auto" }}
              value={ui.kind}
              onChange={(k) => setUi({ ...ui, kind: k, shown: PAGE })}
              options={[
                { value: "", label: "All types" },
                ...kinds.map(([k, l]) => ({ value: k, label: l })),
              ]}
            />
          ) : null}
        </div>
        {list.length ? (
          <>
            {groups.map((g) => (
              <div key={g.g} className="np-group">
                <div className="np-day">{g.g}</div>
                {g.items.map((n) => {
                  const [, label, icon] = KINDS.find(([k]) => k === kindOf(n))!;
                  return (
                    <div key={n.id} className={cx("np-item", !n.read && "is-unread")}>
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
                        {n.link ? (
                          <Link
                            className="btn btn--secondary btn--sm"
                            href={n.link}
                            onClick={() => C.markRead(n.id)}
                          >
                            Open
                          </Link>
                        ) : null}
                        {n.read ? null : (
                          <button
                            className="btn btn--ghost btn--sm"
                            type="button"
                            onClick={() => {
                              C.markRead(n.id);
                              refresh();
                            }}
                          >
                            Mark as read
                          </button>
                        )}
                      </div>
                    </div>
                  );
                })}
              </div>
            ))}
            {list.length > ui.shown ? (
              <div style={{ textAlign: "center", marginTop: 16 }}>
                <button
                  className="btn btn--secondary"
                  type="button"
                  onClick={() => setUi({ ...ui, shown: ui.shown + PAGE })}
                >
                  Show more ({list.length - ui.shown} left)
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
    </>
  );
}
