"use client";

/**
 * Staff records against the real API (contract §11): list, add/edit wizard, profile
 * (overview, work, shifts, activity), suspend and reactivate. The markup is the
 * prototype's (`staff.tsx`); only the data source differs. The server decides who may
 * edit or suspend (`can`), departments follow the role, and the add dialog checks the
 * email on step 1 with GET /staff/email-available.
 *
 * Author: Adedara Samuel
 */
import Link from "next/link";
import { type ChangeEvent, type FormEvent, type ReactNode, useState } from "react";

import { type Column, DataTable, usePaging } from "@/components/tm/data-table";
import { DatePicker, Select } from "@/components/tm/fields";
import { Avatar, Badge, EmptyState, Icon, PatientCell } from "@/components/tm/icon";
import { PageSkeleton } from "@/components/tm/loading";
import { LoadError } from "@/components/tm/load-error";
import { confirm, Modal, openDialog } from "@/components/tm/overlay";
import { Screen } from "@/components/tm/screen";
import { routes } from "@/config/routes";
import { useDashboard } from "@/hooks/queries/use-dashboard";
import {
  useRoles,
  useStaffActivity,
  useStaffList,
  useStaffMember,
  useStaffShifts,
  useStaffWork,
} from "@/hooks/queries/use-staff";
import { useDebounced } from "@/hooks/use-debounced";
import { ApiError } from "@/lib/api/api-error";
import { runApi } from "@/lib/api/run";
import { queryKeys } from "@/lib/query/query-keys";
import * as C from "@/lib/tm/core";
import { cx } from "@/lib/tm/cx";
import { ago, date, dateTime, plural } from "@/lib/tm/format";
import { go } from "@/lib/tm/go";
import { setSticky, useSticky } from "@/lib/tm/use-sticky";
import { staffService } from "@/services/staff.service";
import type {
  ApiRole,
  ApiStaff,
  StaffBody,
  StaffStatus,
  StaffWork,
  StaffWorkRow,
} from "@/types/api-models";

import { PageHeader, Panel, Tabs } from "./common";
import { cropPhoto, SplitSection } from "./patient-dialogs";

/** Department names exactly as the server takes them in `?department=` (§11.1). */
const DEPTS = [
  "Counter / Reception",
  "Consultation",
  "Pharmacy",
  "Laboratory",
  "Finance",
  "Administration",
];
const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
const statusTone = (s: { status: StaffStatus }) => (s.status === "Active" ? "success" : "danger");
/** Every change to a person touches lists, their profile, the roster and the dashboard. */
const STAFF_KEYS = [
  queryKeys.staff.all,
  queryKeys.roster.all,
  queryKeys.dashboard.all,
  queryKeys.settings.roles(),
];

function StaffPhoto({
  s,
  className = "",
}: {
  s: { name: string; photo?: string };
  className?: string;
}) {
  return (
    <Avatar person={{ name: s.name.replace(/^Dr\. /, ""), photo: s.photo }} className={className} />
  );
}

function StaffCell({ s }: { s: ApiStaff }) {
  return (
    <div className="member-cell">
      <StaffPhoto s={s} className="avatar--sm" />
      <div className="member-cell__text">
        <b>{s.name}</b>
        <div className="member-cell__meta">{`${s.id} · ${s.title}`}</div>
      </div>
    </div>
  );
}

/**
 * Today's shift per staff ID. The dashboard's `onDuty` (§4.1) already carries today's
 * roster for everyone, is open to all staff and is usually cached from the home screen,
 * so the list doesn't need roster access or an extra roster call.
 */
function useTodayShifts() {
  const d = useDashboard();
  const map = new Map<string, string>();
  d.data?.onDuty.bands.forEach((b) => b.people.forEach((p) => map.set(p.staff.id, p.label)));
  return map;
}

/* ------------------------------------------------------------------ */
/* List                                                                */
/* ------------------------------------------------------------------ */

export function ApiStaffScreen() {
  return (
    <Screen title="Staff Records" perm={["staff", 1]}>
      <StaffList />
    </Screen>
  );
}

function StaffList() {
  const [f, setF] = useSticky("staff.f", { q: "", dept: "", role: "", st: "" });
  const search = useDebounced(f.q.trim());
  const paging = usePaging(`${search}|${f.dept}|${f.role}|${f.st}`);
  const list = useStaffList({
    q: search,
    department: f.dept,
    roleId: f.role,
    status: f.st as StaffStatus | "",
    page: paging.apiPage,
    size: paging.size,
  });
  // The header counts active staff and their departments, as the prototype does.
  const active = useStaffList({ status: "Active", size: 100 });
  const roles = useRoles(C.can("settings") || C.can("staff", 2));
  const today = useTodayShifts();
  const activeCount = active.data?.totalElements ?? 0;
  const depts = new Set((active.data?.content ?? []).flatMap((s) => s.departments)).size;

  const columns: Column<ApiStaff>[] = [
    { key: "n", label: "Staff member", render: (s) => <StaffCell s={s} /> },
    {
      key: "d",
      label: "Department",
      render: (s) => <span style={{ fontSize: "var(--fs-sm)" }}>{s.departments.join(", ")}</span>,
    },
    { key: "r", label: "Role", className: "nowrap", render: (s) => s.role.name },
    { key: "p", label: "Phone", className: "nowrap", render: (s) => s.phone },
    {
      key: "on",
      label: "Today",
      className: "nowrap",
      render: (s) => {
        const label = s.status === "Active" ? today.get(s.id) : undefined;
        return label ? (
          <Badge status={`On duty · ${label}`} tone="info" />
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
  ];

  return (
    <>
      <PageHeader
        title="Staff records"
        lede={
          active.isPending
            ? "Loading staff…"
            : `${plural(activeCount, "active staff member")} across ${plural(depts, "department")}.`
        }
      >
        {C.can("staff", 2) ? (
          <button className="btn btn--primary" type="button" onClick={() => apiStaffDialog()}>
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
              onChange={(e) => setF({ ...f, q: e.target.value })}
            />
          </div>
          <Select
            style={{ width: "auto" }}
            aria-label="Department"
            value={f.dept}
            onChange={(x) => setF({ ...f, dept: x })}
            options={[{ value: "", label: "All departments" }, ...DEPTS]}
          />
          {roles.data ? (
            <Select
              style={{ width: "auto" }}
              aria-label="Role"
              value={f.role}
              onChange={(x) => setF({ ...f, role: x })}
              options={[
                { value: "", label: "All roles" },
                ...roles.data.map((r) => ({ value: r.id, label: r.name })),
              ]}
            />
          ) : null}
          <Select
            style={{ width: "auto" }}
            aria-label="Status"
            value={f.st}
            onChange={(x) => setF({ ...f, st: x })}
            options={[{ value: "", label: "Any status" }, "Active", "Suspended"]}
          />
        </div>
        <div style={{ marginTop: 16 }}>
          {list.isError ? (
            <LoadError error={list.error} retry={() => list.refetch()} />
          ) : (
            <DataTable
              rows={list.data?.content ?? []}
              loading={list.isPending}
              server={paging.server(list.data?.totalElements ?? 0)}
              className="table--clickable"
              empty={{ title: "No staff match", text: "" }}
              onRowClick={(s) => go(routes.staffMember(s.id))}
              columns={columns}
            />
          )}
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

/** Server field paths (§11.3) to the form's keys, and the step each one lives on. */
const FIELD: Record<string, SKey> = {
  "nok.name": "nokName",
  "nok.relationship": "nokRel",
  "nok.phone": "nokPhone",
  "nok.email": "nokEmail",
  "nok.address": "nokAddress",
};
const STEP2: SKey[] = ["nokName", "nokRel", "nokPhone", "nokEmail", "nokAddress"];

export function apiStaffDialog(s?: ApiStaff) {
  return openDialog((done) => <StaffDialog s={s} done={() => done(undefined)} />);
}

function formOf(s?: ApiStaff): SForm {
  const nok = s?.nok;
  return {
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
  };
}

function StaffDialog({ s, done }: { s?: ApiStaff; done: () => void }) {
  const [step, setStep] = useState<1 | 2>(1);
  const [pic, setPic] = useState<string | null>(s?.photo || null);
  const [err, setErr] = useState("");
  const [bad, setBad] = useState<SKey[]>([]);
  const [busy, setBusy] = useState(false);
  const [v, setV] = useState<SForm>(() => formOf(s));
  const rolesQ = useRoles();
  const roles: ApiRole[] = rolesQ.data ?? [];
  // As in the prototype: once someone exists, only Settings level 3 changes their role.
  const roleLocked = !!s && !C.can("settings", 3);
  // The server requires Female or Male on a new record (§11.3); an older record without
  // one can still be saved, since PATCH leaves an unsent field as it is.
  const sexRequired = !s || !!s.sex;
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

  /** POST sends everything; PATCH only what changed, with `null` to clear (§11.4). */
  function body(): StaffBody {
    const o = formOf(s);
    const t = (k: SKey) => v[k].trim();
    const nok =
      t("nokName") || t("nokPhone")
        ? {
            name: t("nokName"),
            relationship: v.nokRel,
            phone: t("nokPhone"),
            email: t("nokEmail"),
            address: t("nokAddress"),
          }
        : null;
    const full: StaffBody = {
      name: t("name"),
      title: t("title"),
      email: t("email").toLowerCase(),
      phone: t("phone"),
      sex: v.sex,
      dob: v.dob || null,
      employedAt: v.employedAt,
      licence: t("licence") || null,
      address: t("address") || null,
      photo: pic || null,
      roleId: v.roleId,
      nok,
    };
    if (!s) {
      const b: StaffBody = { ...full, nok: nok ?? undefined };
      (Object.keys(b) as (keyof StaffBody)[]).forEach((k) => b[k] === null && delete b[k]);
      return b;
    }
    const out: StaffBody = {};
    (["name", "title", "phone", "sex", "employedAt"] as const).forEach((k) => {
      if (t(k) !== o[k].trim()) out[k] = full[k] as string;
    });
    if (full.email !== o.email.toLowerCase()) out.email = full.email;
    if ((v.dob || "") !== o.dob) out.dob = full.dob;
    if (t("licence") !== o.licence) out.licence = full.licence;
    if (t("address") !== o.address) out.address = full.address;
    if ((pic || "") !== (s.photo || "")) out.photo = full.photo;
    if (!roleLocked && v.roleId !== s.roleId) out.roleId = v.roleId;
    if (STEP2.some((k) => t(k) !== o[k].trim())) out.nok = nok;
    return out;
  }

  async function submit(e: FormEvent) {
    e.preventDefault();
    if (busy) return;
    const req: SKey[] =
      step === 1
        ? [
            "name",
            "title",
            "email",
            "phone",
            "employedAt",
            ...(roleLocked ? [] : (["roleId"] as SKey[])),
            ...(sexRequired ? (["sex"] as SKey[]) : []),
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
      if (!s || email !== s.email.toLowerCase()) {
        setBusy(true);
        try {
          const r = await staffService.emailAvailable(email);
          if (!r.available) {
            setBad(["email"]);
            return setErr("Someone already uses that email.");
          }
        } catch {
          // The check is a convenience; the server checks again on save.
        } finally {
          setBusy(false);
        }
      }
      return setStep(2);
    }

    const b = body();
    if (s && !Object.keys(b).length) return done();
    setBusy(true);
    const r = await runApi(() => (s ? staffService.update(s.id, b) : staffService.create(b)), {
      invalidate: STAFF_KEYS,
      onFieldErrors: (fields) => {
        const keys = Object.keys(fields).map((k) => FIELD[k] ?? (k as SKey));
        setBad(keys);
        setErr(Object.values(fields)[0]);
        if (!keys.some((k) => STEP2.includes(k))) setStep(1);
      },
      onError: (ae: ApiError) => {
        if (/email/i.test(ae.message)) {
          setBad(["email"]);
          setStep(1);
        }
        setErr(ae.message);
      },
    });
    setBusy(false);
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
                    <span className="field__label">
                      Sex {sexRequired ? <span className="req">*</span> : null}
                    </span>
                    <Select
                      invalid={bad.includes("sex")}
                      value={v.sex}
                      placeholder="Choose sex"
                      onChange={(x) => setV({ ...v, sex: x })}
                      options={
                        sexRequired
                          ? ["Female", "Male"]
                          : [{ value: "", label: "Not recorded" }, "Female", "Male"]
                      }
                    />
                  </label>
                  <label className="field">
                    <span className="field__label">
                      Date of birth <span className="text-3">(optional)</span>
                    </span>
                    <DatePicker
                      invalid={bad.includes("dob")}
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
                      placeholder={rolesQ.isPending ? "Loading roles…" : "Choose a role"}
                      onChange={(x) => setV({ ...v, roleId: x })}
                      options={
                        roles.length
                          ? roles.map((r) => ({ value: r.id, label: r.name }))
                          : s
                            ? [{ value: s.roleId, label: s.role.name }]
                            : []
                      }
                    />
                    {C.can("settings") ? (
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
                    ) : null}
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
                    {C.MODULES.filter((m) => role.perms[m.key as keyof ApiRole["perms"]]).length
                      ? C.MODULES.filter((m) => role.perms[m.key as keyof ApiRole["perms"]]).map(
                          (m) => (
                            <span key={m.key} className="tag">
                              {m.label}
                            </span>
                          ),
                        )
                      : "nothing yet"}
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
                      {v.title} · {role?.name || s?.role.name || ""}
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
              <button className="btn btn--primary" type="submit" disabled={busy}>
                {busy ? "Checking…" : "Continue"} <Icon name="arrow-right" className="icon--sm" />
              </button>
            </>
          ) : (
            <>
              <button className="btn btn--secondary" type="button" onClick={() => setStep(1)}>
                <Icon name="arrow-left" className="icon--sm" />
                Back
              </button>
              <button className="btn btn--primary" type="submit" disabled={busy}>
                {busy ? "Saving…" : s ? "Save changes" : "Add and send invite"}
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

export function ApiStaffMemberScreen({ id }: { id: string }) {
  const q = useStaffMember(id);
  return (
    <Screen title={q.data?.name || "Staff"}>
      {q.isPending ? (
        <PageSkeleton tiles={0} />
      ) : q.isError || !q.data ? (
        q.error instanceof ApiError && (q.error.isNotFound || q.error.status === 403) ? (
          <div className="card">
            <EmptyState
              title={
                q.error.isNotFound
                  ? "Staff member not found"
                  : "You don’t have access to staff records"
              }
            />
          </div>
        ) : (
          <LoadError error={q.error} retry={() => q.refetch()} />
        )
      ) : (
        <Profile s={q.data} />
      )}
    </Screen>
  );
}

type TabKey = "overview" | "work" | "shifts" | "activity";

function Profile({ s }: { s: ApiStaff }) {
  const [tabs, setTabs] = useSticky<Record<string, TabKey>>("staff.tab", {});
  const [busy, setBusy] = useState(false);
  const workPaging = usePaging(s.id);
  const work = useStaffWork(s.id, workPaging.apiPage, workPaging.size);
  const today = useTodayShifts();
  const shift = s.status === "Active" ? today.get(s.id) : undefined;
  const canLog = C.can("staff", 2) || C.can("settings", 3);
  // Tab label as in the prototype: "Patients seen" for doctors, "Tasks" for everyone else.
  const workTab = work.data?.kind === "consultations" ? "Patients seen" : "Tasks";
  const list: [TabKey, string][] = [
    ["overview", "Overview"],
    ["work", workTab],
    ["shifts", "Shifts"],
    ...(canLog ? ([["activity", "Activity log"]] as [TabKey, string][]) : []),
  ];
  const tab = list.some(([k]) => k === tabs[s.id]) ? tabs[s.id] : "overview";

  async function toggle() {
    const off = s.status === "Active";
    if (
      off &&
      !(await confirm({
        title: `Suspend ${s.name}?`,
        text: "They won’t be able to sign in or be rostered until reactivated. Their records and history stay.",
        confirmLabel: "Suspend staff",
        tone: "danger",
      }))
    )
      return;
    setBusy(true);
    await runApi(() => staffService.setStatus(s.id, off ? "Suspended" : "Active"), {
      success: off ? `${s.name} is suspended.` : `${s.name} is active again.`,
      invalidate: STAFF_KEYS,
    });
    setBusy(false);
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
            {shift ? <Badge status={`On duty · ${shift}`} tone="info" /> : null}
          </div>
          <div className="profile-head__meta">
            {s.title} · {s.id} · {s.role.name}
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
          {s.can.edit ? (
            <button className="btn btn--secondary" type="button" onClick={() => apiStaffDialog(s)}>
              <Icon name="edit" className="icon--sm" />
              Edit
            </button>
          ) : null}
          {s.can.suspend ? (
            s.status === "Active" ? (
              <button className="btn btn--danger" type="button" disabled={busy} onClick={toggle}>
                Suspend staff
              </button>
            ) : (
              <button className="btn btn--primary" type="button" disabled={busy} onClick={toggle}>
                Reactivate staff
              </button>
            )
          ) : null}
        </div>
      </section>
      <Tabs tabs={list} value={tab} onChange={(k) => setTabs({ ...tabs, [s.id]: k })} />
      {tab === "overview" ? <Overview s={s} /> : null}
      {tab === "work" ? (
        work.isError ? (
          <LoadError error={work.error} retry={() => work.refetch()} />
        ) : (
          <WorkTab
            work={work.data}
            loading={work.isPending}
            server={workPaging.server(work.data?.rows.totalElements ?? 0)}
          />
        )
      ) : null}
      {tab === "shifts" ? <Shifts id={s.id} /> : null}
      {tab === "activity" ? <Activity s={s} /> : null}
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

function Overview({ s }: { s: ApiStaff }) {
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
            <Fact k="Role">{s.role.name}</Fact>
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
              {s.can.edit ? (
                <>
                  {" "}
                  <button
                    className="link-cta"
                    type="button"
                    style={{ fontSize: "inherit" }}
                    onClick={() => apiStaffDialog(s)}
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

/** Row link and columns per work kind (§11.6), as the prototype's `workFor`. */
function WorkTab({
  work,
  loading,
  server,
}: {
  work?: StaffWork;
  loading: boolean;
  server: ReturnType<ReturnType<typeof usePaging>["server"]>;
}) {
  const kind = work?.kind ?? "registrations";
  const patient: Column<StaffWorkRow> = {
    key: "p",
    label: "Patient",
    render: (r) => <PatientCell person={r.patient} />,
  };
  const status: Column<StaffWorkRow> = {
    key: "s",
    label: "Status",
    className: "nowrap",
    render: (r) => <Badge status={r.status} />,
  };
  const cols: Record<typeof kind, Column<StaffWorkRow>[]> = {
    consultations: [
      patient,
      { key: "d", label: "Date", className: "nowrap", render: (r) => dateTime(r.at) },
      { key: "dx", label: "Diagnosis", render: (r) => r.diagnosis || "—" },
      status,
    ],
    dispensings: [
      patient,
      { key: "rx", label: "Drugs", render: (r) => (r.drugs ?? []).join(", ") },
      { key: "d", label: "Dispensed", className: "nowrap", render: (r) => dateTime(r.at) },
      status,
    ],
    labResults: [
      patient,
      { key: "i", label: "Tests", render: (r) => (r.tests ?? []).join(", ") },
      { key: "d", label: "Result entered", className: "nowrap", render: (r) => dateTime(r.at) },
      status,
    ],
    registrations: [
      patient,
      { key: "d", label: "Registered", className: "nowrap", render: (r) => dateTime(r.at) },
      status,
    ],
  };
  const href: Record<typeof kind, (id: string) => string> = {
    consultations: routes.consult,
    dispensings: routes.pharmacyTask,
    labResults: routes.labTask,
    registrations: routes.patient,
  };
  return (
    <div className="stack" style={{ "--gap": "20px" } as React.CSSProperties}>
      <div className="mini-chips">
        {(work?.stats ?? []).map((st) => (
          <div key={st.label} className="mini-chip">
            <span>{st.label}</span>
            <b>{typeof st.value === "number" ? st.value.toLocaleString() : st.value}</b>
          </div>
        ))}
      </div>
      <Panel>
        <h3 className="panel__title">{work?.title ?? "Work"}</h3>
        <div style={{ marginTop: 14 }}>
          <DataTable
            rows={work?.rows.content ?? []}
            loading={loading}
            server={server}
            className="table--clickable"
            onRowClick={(r) => go(href[kind](r.id))}
            columns={cols[kind]}
            empty={{ title: "Nothing yet", text: "" }}
          />
        </div>
      </Panel>
    </div>
  );
}

function Shifts({ id }: { id: string }) {
  const q = useStaffShifts(id);
  if (q.isPending) return <PageSkeleton tiles={2} />;
  if (q.isError || !q.data) return <LoadError error={q.error} retry={() => q.refetch()} />;
  const today = C.day();
  return (
    <div className="stack" style={{ "--gap": "20px" } as React.CSSProperties}>
      <div className="mini-chips">
        <div className="mini-chip">
          <span>Hours this week</span>
          <b>{q.data.hoursThisWeek}</b>
        </div>
        <div className="mini-chip">
          <span>Shifts in next 14 days</span>
          <b>{q.data.upcoming14Days}</b>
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
          {q.data.days.map(({ date: d, shift: x }) => {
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

function Activity({ s }: { s: ApiStaff }) {
  const paging = usePaging(s.id, 12);
  const q = useStaffActivity(s.id, paging.apiPage, paging.size);
  return (
    <Panel>
      <h3 className="panel__title">Activity log</h3>
      <p className="text-2" style={{ fontSize: "var(--fs-sm)" }}>
        What {s.name} has done in T-Medical.
      </p>
      <div style={{ marginTop: 14 }}>
        {q.isError ? (
          <LoadError error={q.error} retry={() => q.refetch()} />
        ) : (
          <DataTable
            rows={q.data?.content ?? []}
            loading={q.isPending}
            server={paging.server(q.data?.totalElements ?? 0)}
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
                  a.patientId ? (
                    <Link href={routes.patient(a.patientId)}>{a.patientName || a.patientId}</Link>
                  ) : (
                    <span className="text-3">—</span>
                  ),
              },
            ]}
          />
        )}
      </div>
    </Panel>
  );
}
