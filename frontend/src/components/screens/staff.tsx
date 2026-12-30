"use client";

/**
 * Staff records: list, add/edit wizard (details, then next of kin) and the
 * staff profile (overview, work done, shifts, activity log).
 *
 * Rules (docs/business-rules.md):
 * - A staff member's department follows from their role.
 * - Adding a staff member creates an "Invited" sign-in account and emails an invitation.
 * - Only Settings level 3 can change someone's role once they exist.
 * - Suspending stops sign-in and rostering; records and history stay.
 *
 * Author: Adedara Samuel
 */
import Link from "next/link";
import { type ChangeEvent, type FormEvent, type ReactNode, useState } from "react";

import { DataTable, type Column } from "@/components/tm/data-table";
import { DatePicker, Select } from "@/components/tm/fields";
import { Avatar, Badge, EmptyState, Icon, PatientCell } from "@/components/tm/icon";
import { confirm, Modal, openDialog } from "@/components/tm/overlay";
import { Screen } from "@/components/tm/screen";
import { isApiMode } from "@/config/data-source";
import { routes } from "@/config/routes";
import * as C from "@/lib/tm/core";
import { cx } from "@/lib/tm/cx";
import { ago, date, dateTime, isToday, money, plural } from "@/lib/tm/format";
import { go } from "@/lib/tm/go";
import { setSticky, useSticky } from "@/lib/tm/use-sticky";
import { act, useTM } from "@/lib/tm/use-tm";
import type { Department, Staff } from "@/types/domain";

import { PageHeader, Panel, Tabs } from "./common";
import { cropPhoto, SplitSection } from "./patient-dialogs";
import { ApiStaffMemberScreen, ApiStaffScreen } from "./staff-api";

export const DEPTS: Department[] = [
  "Counter / Reception",
  "Consultation",
  "Pharmacy",
  "Laboratory",
  "Finance",
  "Administration",
];
export const hospRoles = () => C.getState().roles.filter((r) => r.hospitalId === C.hospitalId());
const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
const statusTone = (s: Staff) => (s.status === "Active" ? "success" : "danger");

/** Staff avatar: photo, or initials without the "Dr." prefix. */
export function StaffPhoto({ s, className = "" }: { s: Staff; className?: string }) {
  return (
    <Avatar person={{ name: s.name.replace(/^Dr\. /, ""), photo: s.photo }} className={className} />
  );
}

export function StaffCell({ s, sub }: { s: Staff; sub?: ReactNode }) {
  return (
    <div className="member-cell">
      <StaffPhoto s={s} className="avatar--sm" />
      <div className="member-cell__text">
        <b>{s.name}</b>
        <div className="member-cell__meta">{sub ?? `${s.id} · ${s.title}`}</div>
      </div>
    </div>
  );
}

export const todayShift = (s: Staff) =>
  s.status === "Active" ? C.shiftInfo((C.roster()[C.day()] || {})[s.id]) : null;

/* ------------------------------------------------------------------ */
/* List                                                                */
/* ------------------------------------------------------------------ */

export function StaffScreen() {
  useTM();
  if (isApiMode) return <ApiStaffScreen />;
  return (
    <Screen title="Staff Records" perm={["staff", 1]}>
      <StaffList />
    </Screen>
  );
}

function StaffList() {
  const all = C.byHosp(C.getState().staff);
  const [f, setF] = useSticky("staff.f", { q: "", dept: "", role: "", st: "" });
  const q = f.q.toLowerCase();
  const rows = all.filter(
    (s) =>
      (!q || (s.name + s.id + s.email).toLowerCase().includes(q)) &&
      (!f.dept || s.departments.includes(f.dept as Department)) &&
      (!f.role || s.roleId === f.role) &&
      (!f.st || s.status === f.st),
  );
  const set = (k: keyof typeof f) => (e: ChangeEvent<HTMLInputElement | HTMLSelectElement>) =>
    setF({ ...f, [k]: e.target.value });

  return (
    <>
      <PageHeader
        title="Staff records"
        lede={`${plural(
          all.filter((s) => s.status === "Active").length,
          "active staff member",
        )} across ${new Set(all.flatMap((s) => s.departments)).size} departments.`}
      >
        {C.can("staff", 2) ? (
          <button className="btn btn--primary" type="button" onClick={() => staffDialog()}>
            <Icon name="user-plus" className="icon--sm" />
            Add staff
          </button>
        ) : null}
      </PageHeader>
      <section className="panel">
        <div className="table-toolbar__filters">
          <div className="input-icon" style={{ flex: "0 1 280px", minWidth: 200 }}>
            <Icon name="search" className="icon--sm" />
            <input
              className="input"
              placeholder="Search name, ID or email"
              value={f.q}
              onChange={set("q")}
            />
          </div>
          <Select
            style={{ width: "auto" }}
            aria-label="Department"
            value={f.dept}
            onChange={(x) => setF({ ...f, dept: x })}
            options={[{ value: "", label: "All departments" }, ...DEPTS]}
          />
          <Select
            style={{ width: "auto" }}
            aria-label="Role"
            value={f.role}
            onChange={(x) => setF({ ...f, role: x })}
            options={[
              { value: "", label: "All roles" },
              ...hospRoles().map((r) => ({ value: r.id, label: r.name })),
            ]}
          />
          <Select
            style={{ width: "auto" }}
            aria-label="Status"
            value={f.st}
            onChange={(x) => setF({ ...f, st: x })}
            options={[{ value: "", label: "Any status" }, "Active", "Suspended"]}
          />
        </div>
        <div style={{ marginTop: 16 }}>
          <DataTable
            rows={rows}
            resetKey={JSON.stringify(f)}
            pageSize={10}
            className="table--clickable"
            empty={{ title: "No staff match", text: "" }}
            onRowClick={(s) => go(routes.staffMember(s.id))}
            columns={[
              { key: "n", label: "Staff member", render: (s) => <StaffCell s={s} /> },
              {
                key: "d",
                label: "Department",
                render: (s) => (
                  <span style={{ fontSize: "var(--fs-sm)" }}>{s.departments.join(", ")}</span>
                ),
              },
              { key: "r", label: "Role", className: "nowrap", render: (s) => C.roleOf(s).name },
              { key: "p", label: "Phone", className: "nowrap", render: (s) => s.phone },
              {
                key: "on",
                label: "Today",
                className: "nowrap",
                render: (s) => {
                  const x = todayShift(s);
                  return x ? (
                    <Badge status={`On duty · ${x.label}`} tone="info" />
                  ) : (
                    <span className="text-3">Off</span>
                  );
                },
              },
              {
                key: "s",
                label: "Status",
                className: "nowrap",
                render: (s) => <Badge status={s.status} tone={statusTone(s)} />,
              },
            ]}
          />
        </div>
      </section>
    </>
  );
}

/* ------------------------------------------------------------------ */
/* Add / edit wizard                                                   */
/* ------------------------------------------------------------------ */

type SForm = Record<
  | "name"
  | "title"
  | "email"
  | "phone"
  | "sex"
  | "dob"
  | "employedAt"
  | "roleId"
  | "licence"
  | "address"
  | "nokName"
  | "nokRel"
  | "nokPhone"
  | "nokEmail"
  | "nokAddress",
  string
>;
type SKey = keyof SForm;

export function staffDialog(s?: Staff) {
  return openDialog((done) => <StaffDialog s={s} done={() => done(undefined)} />);
}

function StaffDialog({ s, done }: { s?: Staff; done: () => void }) {
  const nok = s?.nok;
  const [step, setStep] = useState<1 | 2>(1);
  const [pic, setPic] = useState<string | null>(s?.photo || null);
  const [err, setErr] = useState("");
  const [bad, setBad] = useState<SKey[]>([]);
  const [v, setV] = useState<SForm>({
    name: s?.name || "",
    title: s?.title || "",
    email: s?.email || "",
    phone: s?.phone || "",
    sex: s?.sex || "",
    dob: s?.dob || "",
    employedAt: s?.employedAt || C.day(),
    roleId: s?.roleId || "",
    licence: s?.licence || "",
    address: s?.address || "",
    nokName: nok?.name || "",
    nokRel: nok?.relationship || "",
    nokPhone: nok?.phone || "",
    nokEmail: nok?.email || "",
    nokAddress: nok?.address || "",
  });
  const roleLocked = !!s && !C.can("settings", 3);
  const roles = hospRoles();
  const role = roles.find((r) => r.id === v.roleId);
  const set = (k: SKey) => (e: ChangeEvent<HTMLInputElement | HTMLSelectElement>) =>
    setV({ ...v, [k]: e.target.value });

  const inp = (
    k: SKey,
    label: string,
    ph: string,
    req = true,
    extra: React.InputHTMLAttributes<HTMLInputElement> = {},
  ) => (
    <label className="field">
      <span className="field__label">
        {label} {req ? <span className="req">*</span> : <span className="text-3">(optional)</span>}
      </span>
      <input
        className={cx("input", bad.includes(k) && "is-invalid")}
        required={req}
        placeholder={ph}
        value={v[k]}
        onChange={set(k)}
        {...extra}
      />
    </label>
  );

  async function onPhoto(e: ChangeEvent<HTMLInputElement>) {
    const f = e.target.files?.[0];
    if (!f) return;
    if (f.size > 3 * 1024 * 1024) return setErr("Use a photo under 3 MB.");
    setPic(await cropPhoto(f));
  }

  function submit(e: FormEvent) {
    e.preventDefault();
    const req: SKey[] =
      step === 1
        ? [
            "name",
            "title",
            "email",
            "phone",
            "employedAt",
            ...(roleLocked ? [] : (["roleId"] as SKey[])),
          ]
        : ["nokName", "nokRel", "nokPhone"];
    const miss = req.filter((k) => !v[k].trim());
    const mails: SKey[] = step === 1 ? ["email"] : ["nokEmail"];
    const wrong = mails.filter((k) => v[k].trim() && !EMAIL.test(v[k].trim()));
    setBad([...miss, ...wrong]);
    if (miss.length) return setErr("Fill in the highlighted fields.");
    if (wrong.length) return setErr("Check the highlighted email address.");
    setErr("");
    if (step === 1) {
      const email = v.email.trim().toLowerCase();
      if (C.getState().staff.some((x) => x.email.toLowerCase() === email && (!s || x.id !== s.id)))
        return setErr("Someone already uses that email.");
      return setStep(2);
    }
    const data = {
      name: v.name.trim(),
      title: v.title.trim(),
      email: v.email.trim().toLowerCase(),
      phone: v.phone.trim(),
      sex: v.sex,
      dob: v.dob,
      employedAt: v.employedAt,
      licence: v.licence.trim(),
      address: v.address.trim(),
      photo: pic || undefined,
      nok: {
        name: v.nokName.trim(),
        relationship: v.nokRel,
        phone: v.nokPhone.trim(),
        email: v.nokEmail.trim(),
        address: v.nokAddress.trim(),
      },
      ...(roleLocked || (s && s.roleId === v.roleId) ? {} : { roleId: v.roleId }),
    };
    const r = act(
      () => C.saveStaff(s ? { id: s.id, ...data } : data),
      s
        ? "Staff record saved."
        : (x: Staff) => `${x.name} added. An invite was sent to ${x.email}.`,
    );
    if (r) {
      done();
      if (!s) go(routes.staffMember(r.id));
    }
  }

  const stepsBar = (
    <div className="wiz-steps">
      {(
        [
          ["Staff details", 1],
          ["Next of kin", 2],
        ] as const
      ).map(([l, n], i) => (
        <span key={n} style={{ display: "contents" }}>
          {i ? <span className="wiz-line" /> : null}
          <span className={cx("wiz-step", step === n && "is-current", step > n && "is-done")}>
            <span className="wiz-step__n">{step > n ? <Icon name="check" /> : n}</span>
            {l}
          </span>
        </span>
      ))}
    </div>
  );

  return (
    <Modal className="modal modal--split" onClose={done}>
      <form noValidate style={{ display: "contents" }} onSubmit={submit}>
        <div className="modal__head">
          <div>
            <h2 className="modal__title">{s ? `Edit ${s.name}` : "Add a staff member"}</h2>
            <p className="modal__sub">
              Step {step} of 2 ·{" "}
              {s
                ? "Changes are recorded in the activity log."
                : "They’ll get an email to set up their T-Medical sign-in."}
            </p>
          </div>
          <button className="icon-btn" type="button" aria-label="Close" onClick={done}>
            <Icon name="x" />
          </button>
        </div>
        <div className="modal__body form-grid">
          {stepsBar}
          {step === 1 ? (
            <>
              <SplitSection
                title="Profile"
                text="Who they are. The photo appears on the roster, staff records and anything they sign off."
              >
                <div className="photo-pick">
                  <span className="avatar avatar--xl">
                    {/* eslint-disable-next-line @next/next/no-img-element -- cropped data URI */}
                    {pic ? <img src={pic} alt="" /> : <Icon name="user" />}
                  </span>
                  <div>
                    <label className="btn btn--secondary btn--sm">
                      <Icon name="upload" className="icon--sm" />
                      {pic ? "Change photo" : "Upload photo"}
                      <input type="file" accept="image/*" className="sr-only" onChange={onPhoto} />
                    </label>
                    <p className="field__hint" style={{ marginTop: 6 }}>
                      A clear head-and-shoulders photo. JPG or PNG.
                    </p>
                  </div>
                </div>
                <div className="form-grid form-grid--2">
                  {inp("name", "Full name", "e.g. Adaobi Nwankwo")}
                  {inp("title", "Job title", "e.g. Medical Officer")}
                  <label className="field">
                    <span className="field__label">Sex</span>
                    <Select
                      value={v.sex}
                      onChange={(x) => setV({ ...v, sex: x })}
                      options={[{ value: "", label: "Prefer not to say" }, "Female", "Male"]}
                    />
                  </label>
                  <label className="field">
                    <span className="field__label">
                      Date of birth <span className="text-3">(optional)</span>
                    </span>
                    <DatePicker
                      max={C.day()}
                      value={v.dob}
                      onChange={(x) => setV({ ...v, dob: x })}
                    />
                  </label>
                </div>
              </SplitSection>
              <SplitSection
                title="Contact and sign-in"
                text="Their email is how they sign in. We send an invitation to set a password."
              >
                <div className="form-grid form-grid--2">
                  {inp("email", "Email (used to sign in)", "e.g. adaobi@hospital.ng", true, {
                    type: "email",
                  })}
                  {inp("phone", "Phone", "0803 000 0000", true, { inputMode: "tel" })}
                </div>
                {inp("address", "Home address", "House number, street, area", false)}
              </SplitSection>
              <SplitSection
                title="Employment"
                text="Their role decides which modules they can use and which department they’re rostered under."
              >
                <div className="form-grid form-grid--2">
                  <label className="field">
                    <span className="field__label">
                      Role <span className="req">*</span>
                    </span>
                    <Select
                      invalid={bad.includes("roleId")}
                      disabled={roleLocked}
                      value={v.roleId}
                      placeholder="Choose a role"
                      onChange={(x) => setV({ ...v, roleId: x })}
                      options={roles.map((r) => ({ value: r.id, label: r.name }))}
                    />
                    <span className="field__hint">
                      <Link
                        href={routes.settings}
                        onClick={() => {
                          setSticky("set.tab", "roles");
                          done();
                        }}
                      >
                        Manage roles
                      </Link>
                    </span>
                  </label>
                  <label className="field">
                    <span className="field__label">
                      Employment date <span className="req">*</span>
                    </span>
                    <DatePicker
                      invalid={bad.includes("employedAt")}
                      value={v.employedAt}
                      onChange={(x) => setV({ ...v, employedAt: x })}
                    />
                  </label>
                </div>
                {inp("licence", "Licence number", "e.g. MDCN/2020/12345 (clinicians)", false)}
                {role ? (
                  <div className="perm-preview">
                    <b>{role.name} can use:</b>{" "}
                    {C.MODULES.filter((m) => role.perms[m.key]).length
                      ? C.MODULES.filter((m) => role.perms[m.key]).map((m) => (
                          <span key={m.key} className="tag">
                            {m.label}
                          </span>
                        ))
                      : "nothing yet"}
                    <span className="text-3"> · Department: {C.deptForRole(role.id)}</span>
                  </div>
                ) : null}
              </SplitSection>
            </>
          ) : (
            <>
              <SplitSection
                title="Staff member"
                text="You’re adding the emergency contact for this person."
              >
                <div className="review-box">
                  <Avatar person={{ name: v.name, photo: pic || undefined }} />
                  <div>
                    <b>{v.name}</b>
                    <div className="text-2" style={{ fontSize: "var(--fs-sm)" }}>
                      {v.title} · {role?.name || ""}
                    </div>
                  </div>
                </div>
              </SplitSection>
              <SplitSection
                title="Next of kin"
                text="Who the hospital should contact in an emergency, and how they’re related."
              >
                <div className="form-grid form-grid--2">
                  {inp("nokName", "Full name", "e.g. Chidi Nwankwo")}
                  <label className="field">
                    <span className="field__label">
                      Relationship <span className="req">*</span>
                    </span>
                    <Select
                      invalid={bad.includes("nokRel")}
                      value={v.nokRel}
                      onChange={(x) => setV({ ...v, nokRel: x })}
                      options={[
                        "Spouse",
                        "Parent",
                        "Child",
                        "Sibling",
                        "Relative",
                        "Friend",
                        "Guardian",
                      ]}
                    />
                  </label>
                  {inp("nokPhone", "Phone", "0803 000 0000", true, { inputMode: "tel" })}
                  {inp("nokEmail", "Email", "e.g. chidi@gmail.com", false, { type: "email" })}
                </div>
                {inp("nokAddress", "Address", "If different from the staff member’s", false)}
              </SplitSection>
            </>
          )}
          <span className="field__error">{err}</span>
        </div>
        <div className="modal__foot">
          {step === 1 ? (
            <>
              <button className="btn btn--secondary" type="button" onClick={done}>
                Cancel
              </button>
              <button className="btn btn--primary" type="submit">
                Continue <Icon name="arrow-right" className="icon--sm" />
              </button>
            </>
          ) : (
            <>
              <button className="btn btn--secondary" type="button" onClick={() => setStep(1)}>
                <Icon name="arrow-left" className="icon--sm" />
                Back
              </button>
              <button className="btn btn--primary" type="submit">
                {s ? "Save changes" : "Add and send invite"}
              </button>
            </>
          )}
        </div>
      </form>
    </Modal>
  );
}

/* ------------------------------------------------------------------ */
/* Profile                                                             */
/* ------------------------------------------------------------------ */

export function StaffMemberScreen({ id }: { id: string }) {
  useTM();
  if (isApiMode) return <ApiStaffMemberScreen id={id} />;
  return <DemoStaffMember id={id} />;
}

function DemoStaffMember({ id }: { id: string }) {
  const s = C.staffMember(id);
  return (
    <Screen title={s?.name || "Staff"}>
      <Profile id={id} />
    </Screen>
  );
}

export const mondayOf = (d: Date) => {
  const x = new Date(d);
  x.setHours(0, 0, 0, 0);
  x.setDate(x.getDate() - ((x.getDay() + 6) % 7));
  return x;
};
export const addDays = (d: Date, n: number) => {
  const x = new Date(d);
  x.setDate(x.getDate() + n);
  return x;
};

type TabKey = "overview" | "work" | "shifts" | "activity";

function Profile({ id }: { id: string }) {
  const s = C.staffMember(id);
  const m = C.me();
  const [tabs, setTabs] = useSticky<Record<string, TabKey>>("staff.tab", {});
  if (!s || s.hospitalId !== C.hospitalId())
    return (
      <div className="card">
        <EmptyState title="Staff member not found" />
      </div>
    );
  if (!C.can("staff") && id !== m?.id)
    return (
      <div className="card">
        <EmptyState title="You don’t have access to staff records" />
      </div>
    );
  const role = C.roleOf(s);
  const work = workFor(s);
  const list: [TabKey, string][] = [
    ["overview", "Overview"],
    ["work", work.tab],
    ["shifts", "Shifts"],
    ...(C.can("staff", 2) || C.can("settings", 3)
      ? ([["activity", "Activity log"]] as [TabKey, string][])
      : []),
  ];
  const tab = list.some(([k]) => k === tabs[id]) ? tabs[id] : "overview";
  const today = todayShift(s);

  async function toggle() {
    const off = s!.status === "Active";
    if (
      off &&
      !(await confirm({
        title: `Suspend ${s!.name}?`,
        text: "They won’t be able to sign in or be rostered until reactivated. Their records and history stay.",
        confirmLabel: "Suspend staff",
        tone: "danger",
      }))
    )
      return;
    act(
      () => C.saveStaff({ id: s!.id, status: off ? "Suspended" : "Active" }),
      off ? `${s!.name} is suspended.` : `${s!.name} is active again.`,
    );
  }

  return (
    <>
      {C.can("staff") ? (
        <Link className="back-link" href={routes.staff}>
          <Icon name="arrow-left" className="icon--sm" />
          Back to staff
        </Link>
      ) : null}
      <section className="panel profile-head">
        <StaffPhoto s={s} className="avatar--xl" />
        <div className="profile-head__main">
          <div className="row" style={{ "--gap": "10px" } as React.CSSProperties}>
            <h2 className="profile-head__name">{s.name}</h2>
            <Badge status={s.status} tone={statusTone(s)} />
            {today ? <Badge status={`On duty · ${today.label}`} tone="info" /> : null}
          </div>
          <div className="profile-head__meta">
            {s.title} · {s.id} · {role.name}
          </div>
          <div className="tags">
            {s.departments.map((d) => (
              <span key={d} className="tag">
                {d}
              </span>
            ))}
            {s.licence ? (
              <span className="tag">
                <Icon name="shield" className="icon--sm" />
                {s.licence}
              </span>
            ) : null}
          </div>
        </div>
        <div className="profile-head__actions">
          {C.can("staff", 2) ? (
            <>
              <button className="btn btn--secondary" type="button" onClick={() => staffDialog(s)}>
                <Icon name="edit" className="icon--sm" />
                Edit
              </button>
              {s.id !== m?.id ? (
                s.status === "Active" ? (
                  <button className="btn btn--danger" type="button" onClick={toggle}>
                    Suspend staff
                  </button>
                ) : (
                  <button className="btn btn--primary" type="button" onClick={toggle}>
                    Reactivate staff
                  </button>
                )
              ) : null}
            </>
          ) : null}
        </div>
      </section>
      <Tabs tabs={list} value={tab} onChange={(k) => setTabs({ ...tabs, [id]: k })} />
      {tab === "overview" ? <Overview s={s} /> : null}
      {tab === "work" ? (
        <div className="stack" style={{ "--gap": "20px" } as React.CSSProperties}>
          <div className="mini-chips">
            {work.stats.map(([l, val]) => (
              <div key={l} className="mini-chip">
                <span>{l}</span>
                <b>{val}</b>
              </div>
            ))}
          </div>
          <Panel>
            <h3 className="panel__title">{work.title}</h3>
            <div style={{ marginTop: 14 }}>{work.table}</div>
          </Panel>
        </div>
      ) : null}
      {tab === "shifts" ? <Shifts s={s} /> : null}
      {tab === "activity" ? (
        <Panel>
          <h3 className="panel__title">Activity log</h3>
          <p className="text-2" style={{ fontSize: "var(--fs-sm)" }}>
            What {s.name} has done in T-Medical.
          </p>
          <div style={{ marginTop: 14 }}>
            <DataTable
              rows={C.getState()
                .audit.filter((a) => a.by.id === s.id)
                .sort((a, b) => b.at.localeCompare(a.at))}
              pageSize={12}
              className="table--compact"
              empty={{ title: "No activity yet", text: "" }}
              columns={[
                { key: "at", label: "When", className: "nowrap", render: (a) => dateTime(a.at) },
                {
                  key: "a",
                  label: "Action",
                  render: (a) => (
                    <>
                      {a.action} <span className="text-3">· {a.entityId}</span>
                    </>
                  ),
                },
                {
                  key: "p",
                  label: "Patient",
                  render: (a) =>
                    a.patientId && C.patient(a.patientId) ? (
                      <Link href={routes.patient(a.patientId)}>{C.patient(a.patientId).name}</Link>
                    ) : (
                      <span className="text-3">—</span>
                    ),
                },
              ]}
            />
          </div>
        </Panel>
      ) : null}
    </>
  );
}

function Fact({ k, children }: { k: string; children?: ReactNode }) {
  return (
    <div>
      <dt>{k}</dt>
      <dd>{children || <span className="text-3">N/A</span>}</dd>
    </div>
  );
}

function Overview({ s }: { s: Staff }) {
  const nk = s.nok;
  const years = Math.max(0, Math.floor((+C.now() - +new Date(s.employedAt)) / 31557600000));
  return (
    <>
      <section className="detail-card">
        <div className="detail-card__head">
          <h3 className="detail-card__title">Staff Details</h3>
        </div>
        <div className="detail-card__body">
          <dl className="dgrid">
            <Fact k="Staff ID">{s.id}</Fact>
            <Fact k="Full name">{s.name}</Fact>
            <Fact k="Status">
              <Badge status={s.status} tone={statusTone(s)} />
            </Fact>
            <Fact k="Job title">{s.title}</Fact>
            <Fact k="Role">{C.roleOf(s).name}</Fact>
            <Fact k="Department">{s.departments.join(", ")}</Fact>
            <Fact k="Email">{s.email}</Fact>
            <Fact k="Phone">{s.phone}</Fact>
            <Fact k="Sex">{s.sex}</Fact>
            <Fact k="Date of birth">{s.dob ? date(s.dob) : ""}</Fact>
            <Fact k="Home address">{s.address}</Fact>
            <Fact k="Licence number">{s.licence}</Fact>
            <Fact k="Employed">
              {date(s.employedAt)} <span className="text-3">· {years} yrs</span>
            </Fact>
            <Fact k="Sign-in">
              <Badge status={s.account.status} />{" "}
              {s.account.lastSignIn ? (
                <span className="text-3">· last {ago(s.account.lastSignIn)}</span>
              ) : null}
            </Fact>
          </dl>
        </div>
      </section>
      <section className="detail-card">
        <div className="detail-card__head">
          <h3 className="detail-card__title">Next of Kin</h3>
        </div>
        <div className="detail-card__body">
          {nk?.name ? (
            <dl className="dgrid">
              <Fact k="Name">{nk.name}</Fact>
              <Fact k="Relationship">{nk.relationship}</Fact>
              <Fact k="Phone">{nk.phone}</Fact>
              {nk.email || nk.address ? (
                <>
                  <Fact k="Email">{nk.email}</Fact>
                  <Fact k="Address">{nk.address}</Fact>
                </>
              ) : null}
            </dl>
          ) : (
            <p className="text-2">
              No next of kin recorded.
              {C.can("staff", 2) ? (
                <>
                  {" "}
                  <button
                    className="link-cta"
                    type="button"
                    style={{ fontSize: "inherit" }}
                    onClick={() => staffDialog(s)}
                  >
                    Add one
                  </button>
                </>
              ) : null}
            </p>
          )}
        </div>
      </section>
    </>
  );
}

function Shifts({ s }: { s: Staff }) {
  const r = C.roster();
  const days: string[] = [];
  for (let i = -7; i < 14; i++) days.push(C.day(addDays(C.now(), i)));
  const sh = (d: string) => C.shiftInfo((r[d] || {})[s.id]);
  const hrs = (from: string, to: string) =>
    Math.round(
      C.sum(
        days.filter((d) => d >= from && d <= to),
        (d) => sh(d)?.hours || 0,
      ) * 10,
    ) / 10;
  const mon = mondayOf(C.now());
  const today = C.day();
  return (
    <div className="stack" style={{ "--gap": "20px" } as React.CSSProperties}>
      <div className="mini-chips">
        <div className="mini-chip">
          <span>Hours this week</span>
          <b>{hrs(C.day(mon), C.day(addDays(mon, 6)))}</b>
        </div>
        <div className="mini-chip">
          <span>Shifts in next 14 days</span>
          <b>{days.filter((d) => d > today && sh(d)).length}</b>
        </div>
      </div>
      <Panel>
        <div className="panel__title-row">
          <h3 className="panel__title">Shifts</h3>
          {C.can("roster") ? (
            <Link className="link-cta" href={routes.roster} style={{ fontSize: "var(--fs-sm)" }}>
              Open roster
            </Link>
          ) : null}
        </div>
        <div className="shift-strip">
          {days.map((d) => {
            const x = sh(d);
            const dd = new Date(d + "T00:00");
            return (
              <div
                key={d}
                className={cx("shift-day", d === today && "is-today", d < today && "is-past")}
              >
                <span>{dd.toLocaleDateString("en-GB", { weekday: "short" })}</span>
                <b>{dd.getDate()}</b>
                <span className={`shift shift--${x ? x.band : "none"}`}>
                  {x ? x.bandLabel : "Off"}
                </span>
                {x ? <small className="text-3">{x.label}</small> : null}
              </div>
            );
          })}
        </div>
        <p className="text-3" style={{ fontSize: "var(--fs-sm)", marginTop: 12 }}>
          Each day shows the shift band and its hours.
        </p>
      </Panel>
    </div>
  );
}

/** The "work" tab changes with what the person does. */
function workFor(s: Staff): {
  tab: string;
  title: string;
  stats: [string, ReactNode][];
  table: ReactNode;
} {
  const st = C.getState();
  const pat = (id: string) => C.patient(id) || { name: id, id };
  const perms = C.roleOf(s).perms;
  const table = <T,>(rows: T[], columns: Column<T>[], click: (r: T) => void) => (
    <DataTable
      rows={rows}
      pageSize={10}
      className="table--clickable"
      onRowClick={click}
      columns={columns}
      empty={{ title: "Nothing yet", text: "" }}
    />
  );

  if ((perms.consultation || 0) >= 3 && s.departments.includes("Consultation")) {
    const rows = st.consultations
      .filter((c) => c.doctorId === s.id && c.status !== "Awaiting payment")
      .sort((a, b) => (b.completedAt || b.bookedAt).localeCompare(a.completedAt || a.bookedAt));
    return {
      tab: "Patients seen",
      title: "Consultations",
      stats: [
        [
          "Seen today",
          rows.filter((c) => c.status === "Completed" && isToday(c.completedAt)).length,
        ],
        ["Waiting now", rows.filter((c) => c.status === "Waiting").length],
        ["Patients all time", new Set(rows.map((c) => c.patientId)).size],
      ],
      table: table(
        rows,
        [
          { key: "p", label: "Patient", render: (c) => <PatientCell person={pat(c.patientId)} /> },
          {
            key: "d",
            label: "Date",
            className: "nowrap",
            render: (c) => dateTime(c.completedAt || c.bookedAt),
          },
          { key: "dx", label: "Diagnosis", render: (c) => c.diagnosis || "—" },
          {
            key: "s",
            label: "Status",
            className: "nowrap",
            render: (c) => <Badge status={c.status} />,
          },
        ],
        (c) => go(routes.consult(c.id)),
      ),
    };
  }
  if ((perms.pharmacy || 0) >= 2) {
    const rows = st.pharmacyTasks
      .filter((t) => t.dispensings.some((d) => d.by.id === s.id))
      .sort((a, b) => b.createdAt.localeCompare(a.createdAt));
    return {
      tab: "Tasks",
      title: "Prescriptions dispensed",
      stats: [
        [
          "Dispensed today",
          rows.filter((t) => t.dispensings.some((d) => d.by.id === s.id && isToday(d.at))).length,
        ],
        ["All time", rows.length],
      ],
      table: table(
        rows,
        [
          { key: "p", label: "Patient", render: (t) => <PatientCell person={pat(t.patientId)} /> },
          { key: "rx", label: "Drugs", render: (t) => t.items.map((i) => i.name).join(", ") },
          {
            key: "d",
            label: "Dispensed",
            className: "nowrap",
            render: (t) => dateTime(t.dispensings.filter((d) => d.by.id === s.id).slice(-1)[0].at),
          },
          {
            key: "s",
            label: "Status",
            className: "nowrap",
            render: (t) => <Badge status={C.pharmStatus(t)} />,
          },
        ],
        (t) => go(routes.pharmacyTask(t.id)),
      ),
    };
  }
  if ((perms.laboratory || 0) >= 2) {
    const rows = st.labTasks
      .filter((t) => t.tests.some((x) => x.result && x.result.by.id === s.id))
      .sort((a, b) => b.createdAt.localeCompare(a.createdAt));
    return {
      tab: "Tasks",
      title: "Lab requests processed",
      stats: [
        [
          "Results today",
          C.sum(
            rows,
            (t) =>
              t.tests.filter((x) => x.result && x.result.by.id === s.id && isToday(x.result.at))
                .length,
          ),
        ],
        ["Requests all time", rows.length],
      ],
      table: table(
        rows,
        [
          { key: "p", label: "Patient", render: (t) => <PatientCell person={pat(t.patientId)} /> },
          { key: "i", label: "Tests", render: (t) => t.tests.map((x) => x.name).join(", ") },
          { key: "d", label: "Requested", className: "nowrap", render: (t) => date(t.createdAt) },
          {
            key: "s",
            label: "Status",
            className: "nowrap",
            render: (t) => <Badge status={C.labStatus(t)} />,
          },
        ],
        (t) => go(routes.labTask(t.id)),
      ),
    };
  }
  const reg = st.patients.filter((p) => p.createdBy && p.createdBy.id === s.id);
  const pays = st.transactions.filter((t) => t.recordedBy.id === s.id);
  return {
    tab: "Tasks",
    title: "Patients registered",
    stats: [
      ["Registered today", reg.filter((p) => isToday(p.createdAt)).length],
      ["Payments taken today", pays.filter((t) => isToday(t.at)).length],
      [
        "Collected today",
        money(
          C.sum(
            pays.filter((t) => isToday(t.at) && t.type === "Payment"),
            (t) => t.amount,
          ),
        ),
      ],
    ],
    table: table(
      reg,
      [
        { key: "p", label: "Patient", render: (p) => <PatientCell person={p} /> },
        {
          key: "d",
          label: "Registered",
          className: "nowrap",
          render: (p) => dateTime(p.createdAt),
        },
        {
          key: "s",
          label: "Status",
          className: "nowrap",
          render: (p) => <Badge status={p.status} />,
        },
      ],
      (p) => go(routes.patient(p.id)),
    ),
  };
}
