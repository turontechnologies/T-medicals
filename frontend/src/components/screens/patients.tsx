"use client";

/**
 * Patients list and the patient profile (Overview, Medical history, Bills,
 * Activity log). The profile is also used read-only by T-Medical admins
 * (every such view is written to the audit log).
 *
 * Author: Adedara Samuel
 */
import Link from "next/link";
import { useEffect } from "react";

import { Select } from "@/components/tm/fields";
import { DataTable } from "@/components/tm/data-table";
import { Avatar, Badge, Icon, PatientCell } from "@/components/tm/icon";
import { openPay } from "@/components/tm/payment";
import { Screen } from "@/components/tm/screen";
import { isApiMode } from "@/config/data-source";
import { routes } from "@/config/routes";
import * as C from "@/lib/tm/core";
import { ago, date, dateTime, money, plural } from "@/lib/tm/format";
import { go } from "@/lib/tm/go";
import { useSticky } from "@/lib/tm/use-sticky";
import { useTM } from "@/lib/tm/use-tm";

import {
  auditColumns,
  BackLink,
  billColumns,
  billModal,
  DField,
  PageHeader,
  Panel,
  staffName,
  Tabs,
  visibility,
  visitModal,
} from "./common";
import { bookDialog, registerDialog } from "./patient-dialogs";
import { ApiPatientScreen, ApiPatientsScreen } from "./patients-api";

const lastVisit = (id: string) =>
  C.getState()
    .consultations.filter((c) => c.patientId === id && c.status === "Completed")
    .map((c) => c.completedAt || "")
    .sort()
    .pop();

/* ------------------------------------------------------------------ */
/* List                                                                */
/* ------------------------------------------------------------------ */

export function PatientsScreen() {
  useTM();
  if (isApiMode) return <ApiPatientsScreen />;
  return (
    <Screen title="Patients" perm={["patients", 1]}>
      <PatientList />
    </Screen>
  );
}

function PatientList() {
  const all = C.byHosp(C.getState().patients);
  const [q, setQ] = useSticky("patients.q", "");
  const [status, setStatus] = useSticky("patients.status", "");
  const [sex, setSex] = useSticky("patients.sex", "");
  const s = q.trim().toLowerCase().replace(/\s/g, "");
  const rows = all.filter(
    (p) =>
      (!s || (p.name + p.id + p.phone).toLowerCase().replace(/\s/g, "").includes(s)) &&
      (!status || p.status === status) &&
      (!sex || p.sex === sex),
  );
  return (
    <>
      <PageHeader
        title="Patients"
        lede={`${plural(all.length, "registered patient")} at ${C.hospital().name}.`}
      >
        {C.can("patients", 2) ? (
          <button className="btn btn--primary" type="button" onClick={() => registerDialog()}>
            <Icon name="user-plus" className="icon--sm" />
            Register patient
          </button>
        ) : null}
      </PageHeader>
      <section className="panel">
        <div className="table-toolbar__filters">
          <div className="input-icon" style={{ flex: "0 1 340px", minWidth: 220 }}>
            <Icon name="search" className="icon--sm" />
            <input
              className="input"
              placeholder="Search name, patient ID or phone"
              value={q}
              onChange={(e) => setQ(e.target.value)}
            />
          </div>
          <Select
            style={{ width: "auto" }}
            aria-label="Status"
            value={status}
            onChange={setStatus}
            options={[{ value: "", label: "All statuses" }, "Active", "Pending payment"]}
          />
          <Select
            style={{ width: "auto" }}
            aria-label="Sex"
            value={sex}
            onChange={setSex}
            options={[{ value: "", label: "Any sex" }, "Female", "Male"]}
          />
        </div>
        <div style={{ marginTop: 16 }}>
          <DataTable
            rows={rows}
            resetKey={q + status + sex}
            pageSize={10}
            pageSizes={[10, 25, 50]}
            className="table--clickable"
            empty={{
              title: "No patients match",
              text: "Try a different search, or register the patient.",
            }}
            onRowClick={(p) => go(routes.patient(p.id))}
            columns={[
              { key: "n", label: "Patient", render: (p) => <PatientCell person={p} /> },
              {
                key: "a",
                label: "Sex / age",
                className: "nowrap",
                render: (p) => `${p.sex} · ${C.age(p.dob)}`,
              },
              { key: "ph", label: "Phone", className: "nowrap", render: (p) => p.phone },
              {
                key: "h",
                label: "HMO",
                className: "nowrap",
                render: (p) => (p.hmo ? p.hmo.provider : <span className="text-3">Self-pay</span>),
              },
              {
                key: "lv",
                label: "Last visit",
                className: "nowrap",
                render: (p) => {
                  const v = lastVisit(p.id);
                  return v ? date(v) : <span className="text-3">No visits yet</span>;
                },
              },
              {
                key: "s",
                label: "Status",
                className: "nowrap",
                render: (p) =>
                  p.status === "Active" ? (
                    <Badge status="Active" />
                  ) : (
                    <>
                      <Badge status={p.status} />
                      {p.status === "Pending payment" &&
                      C.can("finance", 2) &&
                      p.registrationBillId ? (
                        <>
                          {" "}
                          <button
                            className="btn btn--soft btn--sm"
                            type="button"
                            style={{ marginLeft: 6 }}
                            onClick={() => openPay(p.registrationBillId!)}
                          >
                            Take fee
                          </button>
                        </>
                      ) : null}
                    </>
                  ),
              },
            ]}
          />
        </div>
      </section>
    </>
  );
}

/* ------------------------------------------------------------------ */
/* Profile                                                             */
/* ------------------------------------------------------------------ */

export function PatientScreen({ id }: { id: string }) {
  useTM();
  if (isApiMode) return <ApiPatientScreen id={id} />;
  const p = C.patient(id);
  return (
    <Screen title={p?.name || "Patient"} perm={["patients", 1]}>
      <PatientProfile id={id} back={routes.patients} />
    </Screen>
  );
}

type PTab = "overview" | "history" | "bills" | "activity";

export function PatientProfile({
  id,
  readOnly = false,
  back,
}: {
  id: string;
  readOnly?: boolean;
  back: string;
}) {
  const S = C.getState();
  const p = C.patient(id);
  const [tabPick, setTab] = useSticky<PTab>(`patient.tab.${id}`, "overview");

  // Every Super Admin view of a patient record is audited.
  useEffect(() => {
    if (readOnly && C.patient(id)) C.logPatientView(id);
  }, [readOnly, id]);

  if (!p || (!readOnly && p.hospitalId !== C.hospitalId()))
    return (
      <div className="card">
        <div className="empty-state">
          <h2>Patient not found</h2>
          <Link className="btn btn--primary" href={back}>
            Back
          </Link>
        </div>
      </div>
    );

  const v = visibility(readOnly);
  const tabs = (
    [
      ["overview", "Overview"],
      v.notes || v.rx || v.lab ? ["history", "Medical history"] : null,
      v.bills ? ["bills", "Bills"] : null,
      !readOnly && v.activity ? ["activity", "Activity log"] : null,
    ] as ([PTab, string] | null)[]
  ).filter((x): x is [PTab, string] => !!x);
  const tab = tabs.some(([k]) => k === tabPick) ? tabPick : "overview";
  const open = S.consultations.find((c) => c.patientId === id && c.status !== "Completed");

  return (
    <>
      <BackLink href={back} />
      <section className="panel profile-head">
        <Avatar person={p} className="avatar--xl" />
        <div className="profile-head__main">
          <div className="row" style={{ "--gap": "10px" } as React.CSSProperties}>
            <h2 className="profile-head__name">{p.name}</h2>
            <Badge status={p.status} />
            {p.credit ? <span className="badge badge--info">{money(p.credit)} credit</span> : null}
          </div>
          <div className="profile-head__meta">
            {p.id} · {p.sex}, {C.age(p.dob)} years · {p.phone}
            {readOnly ? ` · ${C.hospital(p.hospitalId).name}` : ""}
          </div>
          <div className="tags">
            {p.blood ? (
              <span className="tag">
                <Icon name="droplet" className="icon--sm" />
                {p.blood}
              </span>
            ) : null}
            {p.genotype ? <span className="tag">Genotype {p.genotype}</span> : null}
            {(p.allergies || []).length ? (
              <span className="tag tag--danger">
                <Icon name="alert-triangle" className="icon--sm" />
                Allergic to {p.allergies!.join(", ")}
              </span>
            ) : (
              <span className="tag">No known allergies</span>
            )}
            {p.hmo ? (
              <span className="tag">
                <Icon name="shield" className="icon--sm" />
                {p.hmo.provider}
              </span>
            ) : (
              <span className="tag">Self-pay</span>
            )}
          </div>
        </div>
        {readOnly ? null : (
          <div className="profile-head__actions">
            {p.status === "Pending payment" && C.can("finance", 2) && p.registrationBillId ? (
              <button
                className="btn btn--primary"
                type="button"
                onClick={() => openPay(p.registrationBillId!)}
              >
                <Icon name="wallet" className="icon--sm" />
                Take registration fee
              </button>
            ) : null}
            {p.status === "Active" && (C.can("patients", 2) || C.can("consultation", 2)) ? (
              open ? (
                <Link className="btn btn--secondary" href={routes.consult(open.id)}>
                  Open {open.status.toLowerCase()} consultation
                </Link>
              ) : (
                <button className="btn btn--primary" type="button" onClick={() => bookDialog(p.id)}>
                  <Icon name="stethoscope" className="icon--sm" />
                  Book consultation
                </button>
              )
            ) : null}
            {C.can("patients", 3) ? (
              <button
                className="btn btn--secondary"
                type="button"
                onClick={() => registerDialog(p)}
              >
                <Icon name="edit" className="icon--sm" />
                Edit
              </button>
            ) : null}
          </div>
        )}
      </section>
      {p.status === "Pending payment" && p.registrationBillId ? (
        <div className="callout callout--warning">
          <Icon name="alert" className="icon--sm" />{" "}
          <span>
            Registration isn’t complete. The {money(C.totals(C.bill(p.registrationBillId)).total)}{" "}
            fee must be paid before this patient can be booked.
          </span>
        </div>
      ) : null}
      {p.status === "Suspended" ? (
        <div className="callout callout--danger">
          <Icon name="alert" className="icon--sm" />{" "}
          <span>This record is suspended{p.suspendedReason ? `: ${p.suspendedReason}` : ""}.</span>
        </div>
      ) : null}
      <Tabs tabs={tabs} value={tab} onChange={setTab} />
      <div>
        {tab === "overview" ? (
          <>
            {!readOnly && open ? (
              <div className="callout" style={{ marginBottom: 20 }}>
                <Icon name="clock" className="icon--sm" />{" "}
                <span>
                  Consultation {open.status.toLowerCase()} · booked {ago(open.bookedAt)} ·{" "}
                  <Link href={routes.consult(open.id)}>Open</Link>
                </span>
              </div>
            ) : null}
            <section className="detail-card">
              <div className="detail-card__head">
                <h3 className="detail-card__title">Patient Details</h3>
              </div>
              <div className="detail-card__body">
                <dl className="dgrid">
                  <DField k="Patient ID">{p.id}</DField>
                  <DField k="Name">{p.name}</DField>
                  <DField k="Status">
                    <Badge status={p.status} />
                  </DField>
                  <DField k="Sex">{p.sex}</DField>
                  <DField k="Date of birth">
                    {date(p.dob)} <span className="text-3">({C.age(p.dob)} years)</span>
                  </DField>
                  <DField k="Phone">{p.phone}</DField>
                  <DField k="Email">{p.email}</DField>
                  <DField k="Address">{p.address}</DField>
                  <DField k="Registered">{dateTime(p.registeredAt || p.createdAt)}</DField>
                  <DField k="Blood group">{p.blood}</DField>
                  <DField k="Genotype">{p.genotype}</DField>
                  <DField k="Allergies">{(p.allergies || []).join(", ") || "None known"}</DField>
                  <DField k="Existing conditions">
                    {(p.conditions || []).join(", ") || "None recorded"}
                  </DField>
                  <DField k="Current medications">
                    {(p.medications || []).join(", ") || "None recorded"}
                  </DField>
                  <DField k="HMO">{p.hmo ? p.hmo.provider : "Self-pay"}</DField>
                  <DField k="HMO number">{p.hmo ? p.hmo.number : ""}</DField>
                  {readOnly ? (
                    <DField k="Hospital">{C.hospital(p.hospitalId).name}</DField>
                  ) : (
                    <DField k="Registered by">{p.createdBy?.name}</DField>
                  )}
                </dl>
              </div>
            </section>
            <section className="detail-card">
              <div className="detail-card__head">
                <h3 className="detail-card__title">Next of Kin</h3>
              </div>
              <div className="detail-card__body">
                <dl className="dgrid">
                  <DField k="Name">{p.nok?.name}</DField>
                  <DField k="Relationship">{p.nok?.relationship}</DField>
                  <DField k="Phone">{p.nok?.phone}</DField>
                  {p.nok && (p.nok.email || p.nok.address) ? (
                    <>
                      <DField k="Email">{p.nok.email}</DField>
                      <DField k="Address">{p.nok.address}</DField>
                    </>
                  ) : null}
                </dl>
              </div>
            </section>
          </>
        ) : null}
        {tab === "history" ? (
          <Panel>
            <DataTable
              rows={S.consultations
                .filter((c) => c.patientId === id && c.status !== "Awaiting payment")
                .sort((a, b) =>
                  (b.completedAt || b.bookedAt).localeCompare(a.completedAt || a.bookedAt),
                )}
              pageSize={10}
              className="table--clickable"
              onRowClick={(c) => visitModal(c, v, readOnly)}
              empty={{
                title: "No visits yet",
                text: "Consultations, prescriptions and results will build up here.",
              }}
              columns={[
                {
                  key: "d",
                  label: "Date",
                  className: "nowrap",
                  render: (c) => date(c.completedAt || c.bookedAt),
                },
                {
                  key: "id",
                  label: "Visit",
                  className: "nowrap",
                  render: (c) => <b style={{ color: "var(--text)" }}>{c.id}</b>,
                },
                {
                  key: "t",
                  label: "Type",
                  className: "nowrap",
                  render: (c) => C.consultType(c.typeId, c.hospitalId).name,
                },
                {
                  key: "doc",
                  label: "Doctor",
                  className: "nowrap",
                  render: (c) => staffName(c.doctorId),
                },
                ...(v.notes
                  ? [
                      {
                        key: "dx",
                        label: "Diagnosis",
                        render: (c: (typeof S.consultations)[number]) => c.diagnosis || "—",
                      },
                    ]
                  : []),
                ...(v.rx
                  ? [
                      {
                        key: "rx",
                        label: "Prescription",
                        className: "nowrap",
                        render: (c: (typeof S.consultations)[number]) =>
                          c.pharmacyTaskId ? (
                            plural(C.pharmTask(c.pharmacyTaskId).items.length, "item")
                          ) : (
                            <span className="text-3">None</span>
                          ),
                      },
                    ]
                  : []),
                ...(v.lab
                  ? [
                      {
                        key: "lab",
                        label: "Tests",
                        className: "nowrap",
                        render: (c: (typeof S.consultations)[number]) =>
                          c.labTaskId ? (
                            plural(C.labTask(c.labTaskId).tests.length, "test")
                          ) : (
                            <span className="text-3">None</span>
                          ),
                      },
                    ]
                  : []),
                {
                  key: "s",
                  label: "Status",
                  className: "nowrap",
                  render: (c) => <Badge status={c.status} />,
                },
              ]}
            />
          </Panel>
        ) : null}
        {tab === "bills" ? (
          <Panel>
            <DataTable
              rows={S.bills.filter((b) => b.patientId === id)}
              pageSize={10}
              className="table--clickable"
              onRowClick={(b) => billModal(b, readOnly)}
              empty={{ title: "No bills yet", text: "" }}
              columns={[
                ...billColumns(true),
                {
                  key: "n",
                  label: "Payments",
                  className: "num nowrap",
                  render: (b) => S.transactions.filter((t) => t.billId === b.id).length,
                },
              ]}
            />
          </Panel>
        ) : null}
        {tab === "activity" ? (
          <Panel>
            <h3 className="panel__title">Activity log</h3>
            <p className="text-2" style={{ fontSize: "var(--fs-sm)" }}>
              Every change to this patient’s records, with who made it.
            </p>
            <div style={{ marginTop: 14 }}>
              <DataTable
                rows={S.audit
                  .filter((a) => a.patientId === id)
                  .sort((a, b) => b.at.localeCompare(a.at))}
                pageSize={15}
                className="table--compact"
                columns={auditColumns()}
              />
            </div>
          </Panel>
        ) : null}
      </div>
    </>
  );
}
