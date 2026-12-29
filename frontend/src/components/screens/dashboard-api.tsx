"use client";

/**
 * Hospital dashboard against the real API: one call to GET /dashboard (contract §4.1).
 * The server sends only the parts the caller's role may see (tiles, queue, attention,
 * recent activity, on duty), so this screen renders whatever comes back and works out
 * nothing itself. The layout matches the prototype's dashboard in `dashboard.tsx`.
 *
 * Author: Adedara Samuel
 */
import Link from "next/link";

import { DataTable } from "@/components/tm/data-table";
import { Avatar, Badge, Icon, PatientCell } from "@/components/tm/icon";
import { PageSkeleton } from "@/components/tm/loading";
import { LoadError } from "@/components/tm/load-error";
import { Screen } from "@/components/tm/screen";
import { routes } from "@/config/routes";
import { useDashboard } from "@/hooks/queries/use-dashboard";
import { refHref } from "@/lib/api/refs";
import * as C from "@/lib/tm/core";
import { cx } from "@/lib/tm/cx";
import { ago, dateTime, greeting, money, plural } from "@/lib/tm/format";
import { go } from "@/lib/tm/go";
import type { Dashboard, DashboardTile, DashboardTileKey } from "@/types/api-models";

import { PageHeader, Panel } from "./common";
import { bookDialog, registerDialog } from "./patient-dialogs";

type IconName = Parameters<typeof Icon>[0]["name"];

/** Icon and colour per tile, as in the prototype. Unknown keys fall back to a plain tile. */
const TILE_LOOK: Record<DashboardTileKey, { icon: IconName; cls?: string }> = {
  registered: { icon: "user-plus" },
  queue: { icon: "stethoscope", cls: "chip-icon--info" },
  seen: { icon: "check-circle" },
  dispense: { icon: "pill", cls: "chip-icon--violet" },
  lab: { icon: "flask", cls: "chip-icon--warning" },
  collected: { icon: "wallet" },
};

function Tile({ t }: { t: DashboardTile }) {
  const look = TILE_LOOK[t.key] ?? { icon: "activity" as IconName };
  return (
    <Link className="stat-tile" href={t.href}>
      <span className={cx("chip-icon", look.cls)}>
        <Icon name={look.icon} />
      </span>
      <div>
        <div className="stat-tile__label">{t.label}</div>
        <div className="stat-tile__value">
          {t.money ? money(t.value) : t.value.toLocaleString()}
        </div>
        <div className="stat-tile__sub">{t.sub}</div>
      </div>
    </Link>
  );
}

export function ApiDashboardScreen() {
  const q = useDashboard();
  return (
    <Screen title="Dashboard">
      {q.isPending ? (
        <PageSkeleton tiles={4} />
      ) : q.isError || !q.data ? (
        <LoadError error={q.error} retry={() => q.refetch()} />
      ) : (
        <DashboardView d={q.data} />
      )}
    </Screen>
  );
}

function DashboardView({ d }: { d: Dashboard }) {
  const canBook = C.can("patients", 2) || C.can("consultation", 2);
  // The server leaves `queue` out below consultation 1, so its presence decides the panel.
  const queue = d.queue ?? null;
  const duty = d.onDuty;

  return (
    <>
      <PageHeader
        title={greeting(d.greetingName)}
        lede={`Here’s what’s happening at ${d.hospitalName} today.`}
      >
        <div className="row" style={{ "--gap": "10px" } as React.CSSProperties}>
          {C.can("patients", 2) ? (
            <button className="btn btn--secondary" type="button" onClick={() => registerDialog()}>
              <Icon name="user-plus" className="icon--sm" />
              Register patient
            </button>
          ) : null}
          {canBook ? (
            <button className="btn btn--primary" type="button" onClick={() => bookDialog()}>
              <Icon name="plus" className="icon--sm" />
              Book consultation
            </button>
          ) : null}
        </div>
      </PageHeader>

      {d.tiles.length ? (
        <div className="stat-tiles">
          {d.tiles.map((t) => (
            <Tile key={t.key} t={t} />
          ))}
        </div>
      ) : null}

      <div className={cx("dash-cols", !queue && "dash-cols--single")}>
        {queue ? (
          <Panel>
            <div className="panel__title-row">
              <h3 className="panel__title">Consultation queue</h3>
              <Link
                className="link-cta"
                href={routes.consultation}
                style={{ fontSize: "var(--fs-sm)" }}
              >
                Open queue <Icon name="arrow-right" className="icon--sm" />
              </Link>
            </div>
            <div style={{ marginTop: 14 }}>
              <DataTable
                rows={queue}
                pageSize={6}
                className="table--clickable table--compact table--fit"
                empty={{ title: "No one is waiting", text: "Paid consultations appear here." }}
                onRowClick={(c) => go(routes.consult(c.id))}
                columns={[
                  {
                    key: "p",
                    label: "Patient",
                    render: (c) => <PatientCell person={c.patient} />,
                  },
                  {
                    key: "d",
                    label: "Doctor",
                    className: "nowrap",
                    render: (c) => (
                      <>
                        {c.doctor?.name ?? "Any doctor"}
                        <div className="muted" style={{ fontSize: "var(--fs-sm)" }}>
                          {c.type.name}
                        </div>
                      </>
                    ),
                  },
                  {
                    key: "w",
                    label: "Waiting",
                    className: "nowrap",
                    render: (c) => (c.queuedAt ? ago(c.queuedAt) : "—"),
                  },
                  {
                    key: "s",
                    label: "Status",
                    className: "nowrap",
                    render: (c) => <Badge status={c.status} />,
                  },
                ]}
              />
            </div>
          </Panel>
        ) : null}
        <Panel>
          <h3 className="panel__title">Needs your attention</h3>
          {d.attention.length ? (
            <ul className="attention">
              {d.attention.map((i, n) => {
                const href = refHref(i.link);
                return (
                  <li key={n} className={`attention__item attention__item--${i.tone}`}>
                    <span className="attention__dot" />
                    <span>{i.text}</span>
                    {href ? (
                      <Link className="link-cta" href={href} style={{ fontSize: "var(--fs-sm)" }}>
                        Open
                      </Link>
                    ) : null}
                  </li>
                );
              })}
            </ul>
          ) : (
            <div className="callout" style={{ marginTop: 14 }}>
              <Icon name="check-circle" className="icon--sm" /> Nothing waiting on you right now.
            </div>
          )}
        </Panel>
      </div>

      <div className="dash-cols dash-cols--even">
        <Panel>
          <div className="panel__title-row">
            <h3 className="panel__title">Recent activity</h3>
          </div>
          <div style={{ marginTop: 14 }}>
            <DataTable
              rows={d.recentActivity}
              pageSize={8}
              className="table--compact table--fit"
              empty={{ title: "No activity yet", text: "" }}
              columns={[
                {
                  key: "w",
                  label: "When",
                  className: "nowrap",
                  render: (a) => <span title={dateTime(a.at)}>{ago(a.at)}</span>,
                },
                {
                  key: "a",
                  label: "Action",
                  render: (a) => (
                    <b style={{ color: "var(--text)", fontWeight: 600 }}>{a.action}</b>
                  ),
                },
                {
                  key: "r",
                  label: "Record",
                  className: "nowrap",
                  render: (a) =>
                    a.patient ? (
                      <Link href={routes.patient(a.patient.id)}>{a.patient.name}</Link>
                    ) : (
                      <span className="text-3">{a.entityId}</span>
                    ),
                },
                {
                  key: "b",
                  label: "By",
                  className: "nowrap",
                  render: (a) => <span title={a.by.role}>{a.by.name}</span>,
                },
              ]}
            />
          </div>
        </Panel>
        <Panel className="panel--duty">
          <div className="panel__title-row">
            <div>
              <h3 className="panel__title">On duty today</h3>
              <p className="text-2" style={{ fontSize: "var(--fs-sm)", marginTop: 2 }}>
                {plural(duty.count, "person", "people")} rostered
              </p>
            </div>
            {C.can("roster") ? (
              <Link className="link-cta" href={routes.roster} style={{ fontSize: "var(--fs-sm)" }}>
                Full roster <Icon name="arrow-right" className="icon--sm" />
              </Link>
            ) : null}
          </div>
          <div className="duty-scroll">
            {duty.bands.length ? (
              duty.bands.map((b) => (
                <div className="duty" key={b.band}>
                  <div className="duty__shift">
                    {b.label} <span>· {plural(b.people.length, "person", "people")}</span>
                  </div>
                  {b.people.map((p) => (
                    <Link
                      key={p.staff.id}
                      className="duty__person"
                      href={
                        refHref({ type: "staff", id: p.staff.id }) ?? routes.staffMember(p.staff.id)
                      }
                    >
                      <Avatar person={p.staff} className="avatar--sm" />
                      <span>
                        <b>{p.staff.name}</b>
                        <small>{p.staff.title}</small>
                      </span>
                      <span className="duty__time">{p.label}</span>
                    </Link>
                  ))}
                </div>
              ))
            ) : (
              <p className="text-2" style={{ marginTop: 12 }}>
                No one is rostered today.
              </p>
            )}
          </div>
        </Panel>
      </div>
    </>
  );
}
