"use client";

/**
 * Hospital dashboard against the real API. GET /dashboard (contract §4) is planned, so this
 * builds the stat tiles from the light endpoints that exist: consultation counts (§6.2),
 * pharmacy counts (§7.2) and the patient total (§5.1, one row). Each tile only asks for the
 * modules the user can open, so a receptionist's phone doesn't fetch pharmacy figures.
 *
 * Author: Adedara Samuel
 */
import { useQuery } from "@tanstack/react-query";
import Link from "next/link";
import type { ReactNode } from "react";

import { Icon } from "@/components/tm/icon";
import { Screen } from "@/components/tm/screen";
import { moduleAvailable } from "@/config/data-source";
import { routes } from "@/config/routes";
import { usePatients } from "@/hooks/queries/use-patients";
import { queryKeys } from "@/lib/query/query-keys";
import * as C from "@/lib/tm/core";
import { cx } from "@/lib/tm/cx";
import { greeting, plural } from "@/lib/tm/format";
import { consultationsService } from "@/services/consultations.service";
import { pharmacyService } from "@/services/pharmacy.service";

import { PageHeader } from "./common";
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

const n = (v: number | undefined, pending: boolean) => (pending ? "…" : (v ?? 0).toLocaleString());

export function ApiDashboardScreen() {
  const m = C.me();
  const canPatients = C.can("patients");
  const canConsult = C.can("consultation") && moduleAvailable("consultation");
  const canPharmacy = C.can("pharmacy") && moduleAvailable("pharmacy");

  const patients = usePatients({ size: 1 }, canPatients);
  const pending = usePatients({ status: "Pending payment", size: 1 }, canPatients);
  const consult = useQuery({
    queryKey: queryKeys.consultations.counts(),
    queryFn: () => consultationsService.counts(),
    enabled: canConsult,
  });
  const pharmacy = useQuery({
    queryKey: queryKeys.pharmacyTasks.counts(),
    queryFn: () => pharmacyService.counts(),
    enabled: canPharmacy,
  });

  const hospital = m?.kind === "staff" ? m.hospital?.name : undefined;

  return (
    <Screen title="Dashboard">
      <PageHeader
        title={greeting(m?.name)}
        lede={hospital ? `Here’s what’s happening at ${hospital} today.` : undefined}
      >
        <div className="row" style={{ "--gap": "8px" } as React.CSSProperties}>
          {C.can("patients", 2) ? (
            <button className="btn btn--secondary" type="button" onClick={() => registerDialog()}>
              <Icon name="user-plus" className="icon--sm" />
              Register patient
            </button>
          ) : null}
          {C.can("patients", 2) || C.can("consultation", 2) ? (
            <button className="btn btn--primary" type="button" onClick={() => bookDialog()}>
              <Icon name="stethoscope" className="icon--sm" />
              Book consultation
            </button>
          ) : null}
        </div>
      </PageHeader>
      <div className="stat-tiles">
        {canPatients ? (
          <Tile
            label="Registered patients"
            value={n(patients.data?.totalElements, patients.isPending)}
            sub={
              pending.data?.totalElements
                ? `${plural(pending.data.totalElements, "registration")} awaiting payment`
                : "All registrations paid"
            }
            icon="users"
            href={routes.patients}
          />
        ) : null}
        {canConsult ? (
          <Tile
            label="In the queue"
            value={n(consult.data?.queue, consult.isPending)}
            sub={`${consult.data?.awaitingPayment ?? 0} awaiting payment · ${consult.data?.completedToday ?? 0} seen today`}
            icon="stethoscope"
            cls="chip-icon--info"
            href={routes.consultation}
          />
        ) : null}
        {canPharmacy ? (
          <Tile
            label="Prescriptions to fill"
            value={n(pharmacy.data?.ready, pharmacy.isPending)}
            sub={`${pharmacy.data?.pending ?? 0} awaiting payment · ${pharmacy.data?.completedToday ?? 0} done today`}
            icon="pill"
            cls="chip-icon--violet"
            href={routes.pharmacy}
          />
        ) : null}
        {C.can("finance") ? (
          <Tile
            label="Bills and payments"
            value={<Icon name="receipt" />}
            sub="Open the register"
            icon="wallet"
            cls="chip-icon--warning"
            href={routes.financeTransactions}
          />
        ) : null}
      </div>
    </Screen>
  );
}
