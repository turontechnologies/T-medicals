"use client";

/**
 * Hospital dashboard: stat tiles per module the role can open, the
 * consultation queue, "Needs your attention", recent activity and who is on duty.
 *
 * Author: Adedara Samuel
 */
import Link from "next/link";
import type { ReactNode } from "react";

import { DataTable } from "@/components/tm/data-table";
import { Avatar, Badge, Icon, PatientCell } from "@/components/tm/icon";
import { Screen } from "@/components/tm/screen";
import { isApiMode } from "@/config/data-source";
import { routes } from "@/config/routes";
import * as C from "@/lib/tm/core";
import { cx } from "@/lib/tm/cx";
import { ago, dateTime, greeting, isToday, money, plural } from "@/lib/tm/format";
import { go } from "@/lib/tm/go";
import { useTM } from "@/lib/tm/use-tm";

import { PageHeader, Panel, staffName } from "./common";
import { ApiDashboardScreen } from "./dashboard-api";
import { bookDialog, registerDialog } from "./patient-dialogs";

function Tile({
  label,
  value,
  sub,
  icon,
  cls = "",
  href,
}: {
  label: string;
  value: ReactNode;
  sub: ReactNode;
  icon: Parameters<typeof Icon>[0]["name"];
  cls?: string;
  href: string;
}) {
  return (
    <Link className="stat-tile" href={href}>
      <span className={cx("chip-icon", cls)}>
        <Icon name={icon} />
      </span>
      <div>
        <div className="stat-tile__label">{label}</div>
        <div className="stat-tile__value">{value}</div>
        <div className="stat-tile__sub">{sub}</div>
      </div>
    </Link>
  );
}

export function DashboardScreen() {
  useTM();
  if (isApiMode) return <ApiDashboardScreen />;
  return (
    <Screen title="Dashboard">
      <Dashboard />
    </Screen>
  );
}

function Dashboard() {
  const S = C.getState();
  const m = C.me()!;
  const today = C.day();
  const cons = C.byHosp(S.consultations).filter((c) => C.consultVisible(c));
  const pats = C.byHosp(S.patients);
  const rx = C.byHosp(S.pharmacyTasks);
  const labs = C.byHosp(S.labTasks);
  const txToday = C.byHosp(S.transactions).filter(
    (t) => t.status === "Successful" && C.day(t.at) === today,
  );

  const tiles: ReactNode[] = [];
  if (C.can("patients"))
    tiles.push(
      <Tile
        key="p"
        label="Patients registered today"
        value={pats.filter((p) => C.day(p.createdAt) === today).length}
        sub={plural(
          pats.filter((p) => p.status === "Pending payment").length,
          "awaiting fee payment",
          "awaiting fee payment",
        )}
        icon="user-plus"
        href={routes.patients}
      />,
    );
  if (C.can("consultation")) {
    const waiting = cons.filter((c) => c.status === "Waiting");
    const mine = waiting.filter((c) => c.doctorId === m.id || !c.doctorId);
    tiles.push(
      <Tile
        key="q"
        label="In the queue"
        value={waiting.length}
        sub={
          C.level("consultation") >= 3
            ? `${mine.length} for you or any doctor`
            : `${cons.filter((c) => c.status === "Awaiting payment").length} awaiting payment`
        }
        icon="stethoscope"
        cls="chip-icon--info"
        href={routes.consultation}
      />,
      <Tile
        key="s"
        label="Seen today"
        value={
          cons.filter(
            (c) => c.status === "Completed" && c.completedAt && C.day(c.completedAt) === today,
          ).length
        }
        sub={`${cons.filter((c) => c.status === "In progress").length} in progress now`}
        icon="check-circle"
        href={routes.consultation}
      />,
    );
  }
  if (C.can("pharmacy"))
    tiles.push(
      <Tile
        key="rx"
        label="Ready to dispense"
        value={rx.filter((t) => C.pharmStatus(t) === "Processing").length}
        sub={`${rx.filter((t) => C.pharmStatus(t) === "Pending").length} awaiting payment`}
        icon="pill"
        cls="chip-icon--violet"
        href={routes.pharmacy}
      />,
    );
  if (C.can("laboratory"))
    tiles.push(
      <Tile
        key="lab"
        label="Lab work to do"
        value={
          labs.filter((t) => t.paidAt && ["Pending", "Processing"].includes(C.labStatus(t))).length
        }
        sub={`${labs.filter((t) => !t.paidAt && C.labStatus(t) === "Pending").length} awaiting payment`}
        icon="flask"
        cls="chip-icon--warning"
        href={routes.laboratory}
      />,
    );
  if (C.can("finance")) {
    const pays = txToday.filter((t) => t.type === "Payment");
    tiles.push(
      <Tile
        key="fin"
        label="Collected today"
        value={money(C.sum(pays, (t) => t.amount))}
        sub={plural(pays.length, "payment")}
        icon="wallet"
        href={routes.finance}
      />,
    );
  }

  // Things for this person to act on
  const todo: { tone: string; text: string; href: string }[] = [];
  if (C.level("consultation") >= 3) {
    rx.filter((t) => t.doctorId === m.id).forEach((t) =>
      t.items.forEach((it) => {
        if (it.sub && it.sub.status === "Pending")
          todo.push({
            tone: "violet",
            text: `Pharmacy asks to swap ${it.name} for ${it.sub.name} (${C.patient(t.patientId).name})`,
            href: routes.pharmacyTask(t.id),
          });
      }),
    );
    labs
      .filter((t) => t.doctorId === m.id && t.completedAt && C.day(t.completedAt) === today)
      .forEach((t) =>
        todo.push({
          tone: "success",
          text: `Results ready for ${C.patient(t.patientId).name}`,
          href: routes.labTask(t.id),
        }),
      );
  }
  if (C.can("pharmacy")) {
    const low = C.byHosp(S.drugs).filter((d) =>
      ["Low stock", "Out of stock", "Expired"].includes(C.stockStatus(d)),
    );
    if (low.length)
      todo.push({
        tone: "warning",
        text: `${plural(low.length, "drug")} low, out of stock or expired`,
        href: routes.pharmacyInventory,
      });
  }
  if (C.can("finance", 3))
    C.byHosp(S.bills)
      .filter((b) => b.refund && b.refund.status === "Requested")
      .forEach((b) =>
        todo.push({
          tone: "danger",
          text: `Refund of ${money(b.refund!.amount)} on ${b.id} needs approval`,
          href: routes.bill(b.id),
        }),
      );
  if (C.can("finance", 2)) {
    const unpaid = C.byHosp(S.bills).filter(
      (b) => isToday(b.createdAt) && ["Unpaid", "Partially Paid"].includes(C.totals(b).status),
    );
    if (unpaid.length)
      todo.push({
        tone: "warning",
        text: `${plural(unpaid.length, "bill")} from today still to be paid`,
        href: routes.financeTransactions,
      });
  }

  // On duty today
  const r = C.roster()[today] || {};
  const duty = Object.entries(r)
    .map(([id, v]) => ({ s: C.staffMember(id), x: C.shiftInfo(v) }))
    .filter((d) => d.s && d.x)
    .sort((a, b) => a.x!.start.localeCompare(b.x!.start));

  const canBook = C.can("patients", 2) || C.can("consultation", 2);
  const queue = cons
    .filter((c) => ["Waiting", "In progress"].includes(c.status))
    .sort(
      (a, b) =>
        (a.status === "In progress" ? -1 : 1) || (a.queuedAt || "").localeCompare(b.queuedAt || ""),
    );
  const log = S.audit
    .filter((a) => a.hospitalId === C.hospitalId() && !/Bill created|Viewed/.test(a.action))
    .sort((a, b) => b.at.localeCompare(a.at))
    .slice(0, 8);

  return (
    <>
      <PageHeader
        title={greeting(m.name.replace(/^Dr\. /, ""))}
        lede={`Here’s what’s happening at ${C.hospital().name} today.`}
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
      <div className="stat-tiles">{tiles}</div>
      <div className={cx("dash-cols", !C.can("consultation") && "dash-cols--single")}>
        {C.can("consultation") ? (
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
                    render: (c) => <PatientCell person={C.patient(c.patientId)} />,
                  },
                  {
                    key: "d",
                    label: "Doctor",
                    className: "nowrap",
                    render: (c) => (
                      <>
                        {staffName(c.doctorId)}
                        <div className="muted" style={{ fontSize: "var(--fs-sm)" }}>
                          {C.consultType(c.typeId).name}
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
          {todo.length ? (
            <ul className="attention">
              {todo.slice(0, 8).map((i, n) => (
                <li key={n} className={`attention__item attention__item--${i.tone}`}>
                  <span className="attention__dot" />
                  <span>{i.text}</span>
                  <Link className="link-cta" href={i.href} style={{ fontSize: "var(--fs-sm)" }}>
                    Open
                  </Link>
                </li>
              ))}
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
              rows={log}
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
                    a.patientId && C.patient(a.patientId) ? (
                      <Link href={routes.patient(a.patientId)}>{C.patient(a.patientId).name}</Link>
                    ) : (
                      <span className="text-3">{a.entityId}</span>
                    ),
                },
                { key: "b", label: "By", className: "nowrap", render: (a) => a.by.name },
              ]}
            />
          </div>
        </Panel>
        <Panel className="panel--duty">
          <div className="panel__title-row">
            <div>
              <h3 className="panel__title">On duty today</h3>
              <p className="text-2" style={{ fontSize: "var(--fs-sm)", marginTop: 2 }}>
                {plural(duty.length, "person", "people")} rostered
              </p>
            </div>
            {C.can("roster") ? (
              <Link className="link-cta" href={routes.roster} style={{ fontSize: "var(--fs-sm)" }}>
                Full roster <Icon name="arrow-right" className="icon--sm" />
              </Link>
            ) : null}
          </div>
          <div className="duty-scroll">
            {duty.length ? (
              (["M", "A", "N"] as const).map((sh) => {
                const list = duty.filter((d) => d.x!.band === sh);
                return list.length ? (
                  <div className="duty" key={sh}>
                    <div className="duty__shift">
                      {C.SHIFTS[sh].label} <span>· {plural(list.length, "person", "people")}</span>
                    </div>
                    {list.map((d) => (
                      <Link key={d.s.id} className="duty__person" href={routes.staffMember(d.s.id)}>
                        <Avatar person={d.s} className="avatar--sm" />
                        <span>
                          <b>{d.s.name}</b>
                          <small>{d.s.title}</small>
                        </span>
                        <span className="duty__time">{d.x!.label}</span>
                      </Link>
                    ))}
                  </div>
                ) : null;
              })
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
