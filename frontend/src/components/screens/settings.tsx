"use client";

/**
 * Hospital settings: Hospital info, Fees (registration, consultation types,
 * lab tests), Users (sign-in accounts) and Roles (permissions).
 *
 * Rules (docs/business-rules.md):
 * - Settings level 2 edits details and fees; level 3 manages users and roles.
 * - Fee changes apply to bills created afterwards; issued bills keep their prices.
 * - Removing a consultation type or lab test archives it (old records still resolve);
 *   at least one consultation type must remain.
 * - The Global Admin role is fixed; the last Global Admin's role can't change.
 * - A role still held by staff can't be deleted.
 *
 * Author: Adedara Samuel
 */
import Link from "next/link";
import { type ChangeEvent, type FormEvent, useState } from "react";

import { DataTable } from "@/components/tm/data-table";
import { Select } from "@/components/tm/fields";
import { Badge, Icon } from "@/components/tm/icon";
import { confirm, Modal, ModalHead, openDialog, toast } from "@/components/tm/overlay";
import { roleDialog } from "@/components/tm/perm-checklist";
import { Screen } from "@/components/tm/screen";
import { isApiMode } from "@/config/data-source";
import { routes } from "@/config/routes";
import * as C from "@/lib/tm/core";
import { cx } from "@/lib/tm/cx";
import { ago, money, plural } from "@/lib/tm/format";
import { useSticky } from "@/lib/tm/use-sticky";
import { act, useTM } from "@/lib/tm/use-tm";
import type { ConsultType, Fees, Hospital, LabTestDef, Staff } from "@/types/domain";

import { PageHeader, Panel, Tabs } from "./common";
import { cropPhoto, SplitSection } from "./patient-dialogs";
import { ApiSettingsScreen } from "./settings-api";
import { hospRoles, StaffCell, StaffPhoto } from "./staff";

type SetTab = "details" | "fees" | "users" | "roles";

export function SettingsScreen() {
  useTM();
  if (isApiMode) return <ApiSettingsScreen />;
  return <DemoSettings />;
}

function DemoSettings() {
  const [tab, setTab] = useSticky<SetTab>("set.tab", "details");
  return (
    <Screen title="Settings" perm={["settings", 1]}>
      <PageHeader
        title="Settings"
        lede={`${C.hospital().name} settings. Your light or dark preference is the moon icon at the top.`}
      />
      <Tabs
        tabs={[
          ["details", "Hospital info"],
          ["fees", "Fees"],
          ["users", "Users"],
          ["roles", "Roles"],
        ]}
        value={tab}
        onChange={setTab}
      />
      {tab === "details" ? <Details key={C.hospital().id} /> : null}
      {tab === "fees" ? <FeesTab /> : null}
      {tab === "users" ? <Users /> : null}
      {tab === "roles" ? <Roles /> : null}
    </Screen>
  );
}

/* ------------------------------------------------------------------ */
/* Hospital details                                                    */
/* ------------------------------------------------------------------ */

type DKey =
  "name" | "type" | "reg" | "beds" | "email" | "phone" | "website" | "address" | "city" | "state";

function Details() {
  const h = C.hospital();
  const ed = C.can("settings", 2);
  const [logo, setLogo] = useState<string | undefined>(h.logo);
  const [v, setV] = useState<Record<DKey, string>>({
    name: h.name,
    type: h.type,
    reg: h.reg,
    beds: String(h.beds ?? ""),
    email: h.email,
    phone: h.phone,
    website: h.website,
    address: h.address,
    city: h.city,
    state: h.state,
  });
  const f = (k: DKey, label: string, ph: string, type = "text") => (
    <label className="field">
      <span className="field__label">{label}</span>
      <input
        className="input"
        type={type}
        min={type === "number" ? 0 : undefined}
        placeholder={ph}
        value={v[k]}
        readOnly={!ed}
        onChange={(e) => setV({ ...v, [k]: e.target.value })}
      />
    </label>
  );
  const ro = (label: string, value: React.ReactNode, hint?: string) => (
    <div className="field">
      <span className="field__label">{label}</span>
      <div className="readout">{value}</div>
      {hint ? <span className="field__hint">{hint}</span> : null}
    </div>
  );

  async function onLogo(e: ChangeEvent<HTMLInputElement>) {
    const file = e.target.files?.[0];
    if (!file) return;
    if (file.size > 2 * 1024 * 1024) return toast("Use a logo under 2 MB.", { tone: "danger" });
    if (file.type === "image/svg+xml") {
      const rd = new FileReader();
      rd.onload = () => setLogo(rd.result as string);
      rd.readAsDataURL(file);
      return;
    }
    setLogo(await cropPhoto(file));
  }
  function submit(e: FormEvent) {
    e.preventDefault();
    if (!v.name.trim()) return toast("The hospital needs a name.", { tone: "danger" });
    act(
      () => C.saveHospitalDetails(h.id, { ...v, beds: +v.beds || 0, logo } as Partial<Hospital>),
      "Hospital details saved.",
    );
  }

  return (
    <Panel>
      <form noValidate onSubmit={submit}>
        <SplitSection
          title="Hospital details"
          text="How the hospital appears on receipts, bills and patient records."
        >
          <div className="logo-pick">
            <span className="hosp-logo hosp-logo--xl">
              {/* eslint-disable-next-line @next/next/no-img-element -- uploaded data URI */}
              {logo ? <img src={logo} alt="" /> : h.code}
            </span>
            {ed ? (
              <div>
                <label className="btn btn--secondary btn--sm">
                  <Icon name="upload" className="icon--sm" />
                  Change logo
                  <input
                    type="file"
                    accept="image/png,image/jpeg,image/svg+xml"
                    className="sr-only"
                    onChange={onLogo}
                  />
                </label>
                <p className="field__hint" style={{ marginTop: 6 }}>
                  Square PNG, JPG or SVG, under 2 MB.
                </p>
              </div>
            ) : null}
          </div>
          <div className="form-grid form-grid--2">
            {f("name", "Hospital name", "e.g. Harmony Specialist Hospital")}
            {f("type", "Type", "e.g. Specialist hospital")}
            {f("reg", "Registration / licence number", "e.g. LSMOH/HF/2019/0412")}
            {f("beds", "Number of beds", "e.g. 40", "number")}
          </div>
        </SplitSection>
        <SplitSection
          title="Contact"
          text="Where patients and T-Medical reach the hospital. Shown on receipts."
        >
          <div className="form-grid form-grid--2">
            {f("email", "Email", "e.g. info@hospital.ng", "email")}
            {f("phone", "Phone", "e.g. 0801 234 5678", "tel")}
          </div>
          {f("website", "Website", "e.g. https://hospital.ng", "url")}
        </SplitSection>
        <SplitSection title="Address" text="The hospital’s physical location.">
          {f("address", "Street address", "Street address")}
          <div className="form-grid form-grid--2">
            {f("city", "City", "e.g. Ikeja")}
            {f("state", "State", "e.g. Lagos")}
          </div>
        </SplitSection>
        <SplitSection
          title="Account"
          text="Set by T-Medical when the hospital was onboarded. Contact support to change these."
        >
          <div className="form-grid form-grid--3">
            {ro("Hospital code", h.code, "Used in patient IDs")}
            {ro("Currency", h.currency || "NGN")}
            {ro("Status", <Badge status={h.status} />)}
          </div>
        </SplitSection>
        {ed ? (
          <div className="form-actions">
            <button className="btn btn--primary" type="submit">
              Save details
            </button>
          </div>
        ) : null}
      </form>
    </Panel>
  );
}

/* ------------------------------------------------------------------ */
/* Fees                                                                */
/* ------------------------------------------------------------------ */

const copyFees = (): Fees => JSON.parse(JSON.stringify(C.fees()));

function FeesTab() {
  const ed = C.can("settings", 2);
  const f0 = C.fees();
  const [reg, setReg] = useState(String(f0.registration));
  const [q, setQ] = useState("");
  const st = C.getState();
  const usedCt = (id: string) => C.byHosp(st.consultations).filter((c) => c.typeId === id).length;

  async function remove(kind: "ct" | "lt", item: ConsultType | LabTestDef) {
    if (kind === "ct" && C.fees().consultTypes.filter((t) => !t.archived).length < 2)
      return toast("Keep at least one consultation type.", { tone: "danger" });
    if (
      !(await confirm({
        title: `Remove ${item.name}?`,
        text: "It won’t be offered for new bookings or requests. Past records that used it aren’t affected.",
        confirmLabel: "Remove",
        tone: "danger",
      }))
    )
      return;
    const f = copyFees();
    const list: { id: string; archived?: boolean }[] = kind === "ct" ? f.consultTypes : f.labTests;
    list.find((t) => t.id === item.id)!.archived = true;
    act(() => C.saveFees(f), `${item.name} removed.`);
  }
  const actions = (kind: "ct" | "lt", item: ConsultType | LabTestDef) =>
    ed ? (
      <>
        <button
          className="btn btn--ghost btn--sm"
          type="button"
          onClick={() => feeDialog(kind, item)}
        >
          Edit
        </button>
        <button
          className="btn btn--ghost btn--sm"
          type="button"
          style={{ color: "var(--danger)" }}
          onClick={() => remove(kind, item)}
        >
          Remove
        </button>
      </>
    ) : null;

  return (
    <div className="stack" style={{ "--gap": "20px" } as React.CSSProperties}>
      <Panel>
        <form
          noValidate
          onSubmit={(e) => {
            e.preventDefault();
            if (reg === "" || !(+reg >= 0))
              return toast("Enter the registration fee.", { tone: "danger" });
            const f = copyFees();
            f.registration = +reg;
            act(() => C.saveFees(f), "Registration fee saved.");
          }}
        >
          <SplitSection
            title="Registration fee"
            text="Paid once by each new patient. Registration completes when it’s paid."
          >
            <label className="field" style={{ maxWidth: 280 }}>
              <span className="field__label">Registration fee</span>
              <div className="input-icon">
                <span className="input-prefix">₦</span>
                <input
                  className="input"
                  type="number"
                  min={0}
                  value={reg}
                  readOnly={!ed}
                  style={{ paddingLeft: 34 }}
                  placeholder="e.g. 2000"
                  onChange={(e) => setReg(e.target.value)}
                />
              </div>
            </label>
            {ed ? (
              <div>
                <button className="btn btn--primary" type="submit">
                  Save changes
                </button>
              </div>
            ) : null}
          </SplitSection>
        </form>
      </Panel>
      <Panel>
        <div className="panel__title-row">
          <div>
            <h3 className="panel__title">Consultation types</h3>
            <p className="text-2" style={{ fontSize: "var(--fs-sm)", marginTop: 2 }}>
              Reception picks one when booking; its fee is billed to the patient.
            </p>
          </div>
          {ed ? (
            <button
              className="btn btn--primary btn--sm"
              type="button"
              onClick={() => feeDialog("ct")}
            >
              <Icon name="plus" className="icon--sm" />
              Add type
            </button>
          ) : null}
        </div>
        <div style={{ marginTop: 14 }}>
          <DataTable
            rows={f0.consultTypes.filter((t) => !t.archived)}
            pageSize={10}
            empty={{ title: "No consultation types", text: "Add one so reception can book." }}
            columns={[
              {
                key: "n",
                label: "Type",
                render: (t) => (
                  <>
                    <b style={{ color: "var(--text)" }}>{t.name}</b>
                    {t.description ? (
                      <div className="text-3" style={{ fontSize: "var(--fs-xs)" }}>
                        {t.description}
                      </div>
                    ) : null}
                  </>
                ),
              },
              {
                key: "f",
                label: "Fee",
                className: "num nowrap",
                render: (t) => <b style={{ color: "var(--text)" }}>{money(t.fee)}</b>,
              },
              {
                key: "u",
                label: "Booked so far",
                className: "num nowrap",
                render: (t) => usedCt(t.id).toLocaleString(),
              },
              { key: "x", label: "", className: "num nowrap", render: (t) => actions("ct", t) },
            ]}
          />
        </div>
      </Panel>
      <Panel>
        <div className="panel__title-row">
          <div>
            <h3 className="panel__title">Laboratory tests</h3>
            <p className="text-2" style={{ fontSize: "var(--fs-sm)", marginTop: 2 }}>
              Each test a doctor requests is a line on the lab bill.
            </p>
          </div>
          {ed ? (
            <button
              className="btn btn--primary btn--sm"
              type="button"
              onClick={() => feeDialog("lt")}
            >
              <Icon name="plus" className="icon--sm" />
              Add test
            </button>
          ) : null}
        </div>
        <div className="table-toolbar__filters" style={{ marginTop: 14 }}>
          <div className="input-icon" style={{ flex: "0 1 280px", minWidth: 200 }}>
            <Icon name="search" className="icon--sm" />
            <input
              className="input"
              placeholder="Search tests"
              value={q}
              onChange={(e) => setQ(e.target.value)}
            />
          </div>
        </div>
        <div style={{ marginTop: 14 }}>
          <DataTable
            rows={f0.labTests.filter(
              (t) => !t.archived && (!q || t.name.toLowerCase().includes(q.toLowerCase())),
            )}
            resetKey={q}
            pageSize={8}
            empty={{ title: "No tests match", text: "" }}
            columns={[
              {
                key: "n",
                label: "Test",
                render: (t) => <b style={{ color: "var(--text)" }}>{t.name}</b>,
              },
              {
                key: "p",
                label: "Price",
                className: "num nowrap",
                render: (t) => <b style={{ color: "var(--text)" }}>{money(t.price)}</b>,
              },
              { key: "u", label: "Unit", className: "nowrap", render: (t) => t.unit || "—" },
              { key: "r", label: "Reference range", render: (t) => t.range || "—" },
              { key: "x", label: "", className: "num nowrap", render: (t) => actions("lt", t) },
            ]}
          />
        </div>
      </Panel>
      <p className="text-3" style={{ fontSize: "var(--fs-sm)" }}>
        Changes apply to bills created from now on. Bills already issued keep their prices.
      </p>
    </div>
  );
}

function feeDialog(kind: "ct" | "lt", item?: ConsultType | LabTestDef) {
  return openDialog((done) => <FeeDialog kind={kind} item={item} done={() => done(undefined)} />);
}

function FeeDialog({
  kind,
  item,
  done,
}: {
  kind: "ct" | "lt";
  item?: ConsultType | LabTestDef;
  done: () => void;
}) {
  const isCt = kind === "ct";
  const it = (item || {}) as Partial<ConsultType & LabTestDef>;
  const [v, setV] = useState({
    name: it.name || "",
    fee: it.fee != null ? String(it.fee) : "",
    description: it.description || "",
    price: it.price != null ? String(it.price) : "",
    unit: it.unit || "",
    range: it.range || "",
  });
  const [err, setErr] = useState("");
  const [bad, setBad] = useState<string[]>([]);
  const amountKey = isCt ? "fee" : "price";

  const fld = (k: keyof typeof v, label: string, ph: string, req = true) => (
    <label className="field">
      <span className="field__label">
        {label} {req ? <span className="req">*</span> : <span className="text-3">(optional)</span>}
      </span>
      <input
        className={cx("input", bad.includes(k) && "is-invalid")}
        placeholder={ph}
        value={v[k]}
        onChange={(e) => setV({ ...v, [k]: e.target.value })}
      />
    </label>
  );
  const amount = (label: string) => (
    <label className="field">
      <span className="field__label">
        {label} <span className="req">*</span>
      </span>
      <div className="input-icon">
        <span className="input-prefix">₦</span>
        <input
          className={cx("input", bad.includes(amountKey) && "is-invalid")}
          type="number"
          min={0}
          placeholder="e.g. 5000"
          value={v[amountKey]}
          style={{ paddingLeft: 34 }}
          onChange={(e) => setV({ ...v, [amountKey]: e.target.value })}
        />
      </div>
    </label>
  );

  function submit(e: FormEvent) {
    e.preventDefault();
    const miss = ["name", amountKey].filter((k) => !v[k as keyof typeof v].trim());
    setBad(miss);
    if (miss.length) return setErr("Fill in the highlighted fields.");
    const f = copyFees();
    const name = v.name.trim();
    const list: (ConsultType | LabTestDef)[] = isCt ? f.consultTypes : f.labTests;
    if (
      list.some(
        (t) =>
          !t.archived && t.name.trim().toLowerCase() === name.toLowerCase() && t.id !== item?.id,
      )
    )
      return setErr(`There’s already one called ${name}.`);
    const rec = isCt
      ? { name, fee: +v.fee, description: v.description.trim() }
      : { name, price: +v.price, unit: v.unit.trim(), range: v.range.trim() };
    if (item)
      Object.assign(
        list.find((t) => t.id === item.id)!,
        rec,
      );
    else (list as unknown[]).push({ id: (isCt ? "ct" : "lt") + Date.now().toString(36), ...rec });
    if (act(() => C.saveFees(f), item ? `${name} updated.` : `${name} added.`) !== null) done();
  }

  return (
    <Modal className="modal modal--md" onClose={done}>
      <form noValidate style={{ display: "contents" }} onSubmit={submit}>
        <ModalHead
          title={item ? `Edit ${item.name}` : isCt ? "Add a consultation type" : "Add a lab test"}
          sub={
            isCt
              ? "Shown to reception when booking."
              : "Shown to doctors when requesting investigations."
          }
          onClose={done}
        />
        <div className="modal__body form-grid">
          {isCt ? (
            <>
              {fld("name", "Name", "e.g. Antenatal")}
              {amount("Fee")}
              {fld("description", "Description", "e.g. For pregnant patients", false)}
            </>
          ) : (
            <>
              {fld("name", "Test name", "e.g. Thyroid Function Test")}
              {amount("Price")}
              <div className="form-grid form-grid--2">
                {fld("unit", "Unit", "e.g. mmol/L", false)}
                {fld("range", "Reference range", "e.g. 3.9 – 5.6", false)}
              </div>
            </>
          )}
          <span className="field__error">{err}</span>
        </div>
        <div className="modal__foot">
          <button className="btn btn--secondary" type="button" onClick={done}>
            Cancel
          </button>
          <button className="btn btn--primary" type="submit">
            {item ? "Save changes" : isCt ? "Add type" : "Add test"}
          </button>
        </div>
      </form>
    </Modal>
  );
}

/* ------------------------------------------------------------------ */
/* Users                                                               */
/* ------------------------------------------------------------------ */

function Users() {
  const manage = C.can("settings", 3);
  const me = C.me();
  const [f, setF] = useSticky("set.users", { q: "", r: "", s: "" });
  const q = f.q.toLowerCase();
  const rows = C.byHosp(C.getState().staff).filter(
    (s) =>
      (!q || (s.name + s.email).toLowerCase().includes(q)) &&
      (!f.r || s.roleId === f.r) &&
      (!f.s || s.account.status === f.s),
  );

  async function toggle(s: Staff) {
    const dis = s.account.status !== "Disabled";
    if (
      dis &&
      !(await confirm({
        title: `Disable ${s.name}’s sign-in?`,
        text: "They’ll be signed out and can’t sign back in until you enable them again.",
        confirmLabel: "Disable",
        tone: "danger",
      }))
    )
      return;
    act(
      () => C.setAccount(s.id, dis ? "Disabled" : "Active"),
      dis ? "Account disabled." : "Account enabled.",
    );
  }

  return (
    <Panel>
      <div className="panel__title-row">
        <div>
          <h3 className="panel__title">Users</h3>
          <p className="text-2" style={{ fontSize: "var(--fs-sm)", marginTop: 2 }}>
            Sign-in accounts for staff. New people are added in{" "}
            <Link href={routes.staff}>Staff Records</Link>; their account is created with them.
          </p>
        </div>
      </div>
      <div className="table-toolbar__filters" style={{ marginTop: 14 }}>
        <div className="input-icon" style={{ flex: "0 1 280px", minWidth: 200 }}>
          <Icon name="search" className="icon--sm" />
          <input
            className="input"
            placeholder="Search name or email"
            value={f.q}
            onChange={(e) => setF({ ...f, q: e.target.value })}
          />
        </div>
        <Select
          aria-label="Role"
          style={{ width: "auto" }}
          value={f.r}
          onChange={(x) => setF({ ...f, r: x })}
          options={[
            { value: "", label: "All roles" },
            ...hospRoles().map((r) => ({ value: r.id, label: r.name })),
          ]}
        />
        <Select
          aria-label="Account"
          style={{ width: "auto" }}
          value={f.s}
          onChange={(x) => setF({ ...f, s: x })}
          options={[{ value: "", label: "Any account status" }, "Active", "Invited", "Disabled"]}
        />
      </div>
      <div style={{ marginTop: 14 }}>
        <DataTable
          rows={rows}
          resetKey={JSON.stringify(f)}
          pageSize={10}
          empty={{ title: "No users match", text: "" }}
          columns={[
            {
              key: "n",
              label: "Name",
              render: (s) => (
                <StaffCell
                  s={s}
                  sub={
                    <>
                      {s.id}
                      {s.id === me?.id ? (
                        <span className="text-3" style={{ fontWeight: 500 }}>
                          {" "}
                          (you)
                        </span>
                      ) : null}
                    </>
                  }
                />
              ),
            },
            { key: "e", label: "Email", render: (s) => s.email },
            { key: "r", label: "Role", className: "nowrap", render: (s) => C.roleOf(s).name },
            {
              key: "l",
              label: "Last sign-in",
              className: "nowrap",
              render: (s) =>
                s.account.lastSignIn ? (
                  ago(s.account.lastSignIn)
                ) : (
                  <span className="text-3">Never</span>
                ),
            },
            {
              key: "a",
              label: "Status",
              className: "nowrap",
              render: (s) => <Badge status={s.account.status} />,
            },
            {
              key: "x",
              label: "",
              className: "num nowrap",
              render: (s) =>
                manage ? (
                  <>
                    <button
                      className="btn btn--ghost btn--sm"
                      type="button"
                      onClick={() => userDialog(s)}
                    >
                      Edit
                    </button>
                    {s.id === me?.id ? null : (
                      <button
                        className="btn btn--ghost btn--sm"
                        type="button"
                        style={
                          s.account.status === "Disabled" ? undefined : { color: "var(--danger)" }
                        }
                        onClick={() => toggle(s)}
                      >
                        {s.account.status === "Disabled" ? "Enable" : "Disable"}
                      </button>
                    )}
                  </>
                ) : null,
            },
          ]}
        />
      </div>
    </Panel>
  );
}

function userDialog(s: Staff) {
  return openDialog((done) => <UserDialog s={s} done={() => done(undefined)} />);
}

function UserDialog({ s, done }: { s: Staff; done: () => void }) {
  const staff = C.byHosp(C.getState().staff);
  const locked = !!C.roleOf(s).locked && staff.filter((x) => C.roleOf(x).locked).length < 2;
  const [roleId, setRoleId] = useState(s.roleId);
  const roles = hospRoles();
  return (
    <Modal className="modal modal--md" onClose={done}>
      <form
        noValidate
        style={{ display: "contents" }}
        onSubmit={(e) => {
          e.preventDefault();
          if (roleId === s.roleId) return done();
          const name = roles.find((r) => r.id === roleId)?.name;
          if (act(() => C.saveStaff({ id: s.id, roleId }), `${s.name} is now ${name}.`) !== null)
            done();
        }}
      >
        <div className="modal__head">
          <div className="member-cell">
            <StaffPhoto s={s} />
            <div className="member-cell__text">
              <h2 className="modal__title">Edit {s.name}</h2>
              <p className="modal__sub">{s.email} · Changes are recorded in the activity log.</p>
            </div>
          </div>
          <button className="icon-btn" type="button" aria-label="Close" onClick={done}>
            <Icon name="x" />
          </button>
        </div>
        <div className="modal__body form-grid">
          <label className="field">
            <span className="field__label">
              Role <span className="req">*</span>
            </span>
            <Select
              disabled={locked}
              value={roleId}
              onChange={setRoleId}
              options={roles.map((r) => ({
                value: r.id,
                label: r.description ? `${r.name} · ${r.description}` : r.name,
              }))}
            />
            <span className="field__hint">
              {locked
                ? "The hospital needs at least one Global Admin, so this role can’t change."
                : "Their menu changes the next time they sign in or refresh."}
            </span>
          </label>
          <div className="field">
            <span className="field__label">Sign-in</span>
            <div className="review-box" style={{ justifyContent: "space-between" }}>
              <span>
                <Badge status={s.account.status} />{" "}
                <span className="text-2" style={{ fontSize: "var(--fs-sm)" }}>
                  {s.account.lastSignIn
                    ? `Last signed in ${ago(s.account.lastSignIn)}`
                    : "Hasn’t signed in yet"}
                </span>
              </span>
              <button
                className="btn btn--secondary btn--sm"
                type="button"
                onClick={() => act(() => C.sendAccountEmail(s.id), `Email sent to ${s.email}.`)}
              >
                {s.account.status === "Invited" ? "Resend invite" : "Send password reset"}
              </button>
            </div>
          </div>
        </div>
        <div className="modal__foot">
          <button className="btn btn--secondary" type="button" onClick={done}>
            Cancel
          </button>
          <button className="btn btn--primary" type="submit" disabled={locked}>
            Save changes
          </button>
        </div>
      </form>
    </Modal>
  );
}

/* ------------------------------------------------------------------ */
/* Roles                                                               */
/* ------------------------------------------------------------------ */

const FIXED: [string, string][] = [["Dashboard", "Can view dashboard (everyone)"]];

function Roles() {
  const manage = C.can("settings", 3);
  const list = hospRoles();
  const people = (id: string) => C.byHosp(C.getState().staff).filter((s) => s.roleId === id).length;

  async function del(id: string, name: string) {
    const n = people(id);
    if (n)
      return toast(
        `${plural(n, "person", "people")} still ${n === 1 ? "has" : "have"} this role. Move them to another role first.`,
        { tone: "danger" },
      );
    if (
      !(await confirm({
        title: `Delete ${name}?`,
        text: "This can’t be undone.",
        confirmLabel: "Delete role",
        tone: "danger",
      }))
    )
      return;
    act(() => C.deleteRole(id), `${name} deleted.`);
  }

  return (
    <Panel>
      <div className="panel__title-row">
        <div>
          <h3 className="panel__title">Roles and permissions</h3>
          <p className="text-2" style={{ fontSize: "var(--fs-sm)", marginTop: 2 }}>
            What each role can see and do. A module with nothing ticked doesn’t appear in that
            role’s menu.
          </p>
        </div>
        {manage ? (
          <button
            className="btn btn--primary"
            type="button"
            onClick={() =>
              roleDialog({
                title: "Create a role",
                sub: "Choose what people with this role can see and do.",
                areas: C.MODULES,
                fixed: FIXED,
                onSave: (v) => {
                  C.saveRole(v);
                  toast(`${v.name} created.`);
                },
              })
            }
          >
            <Icon name="plus" className="icon--sm" />
            Add role
          </button>
        ) : null}
      </div>
      <div style={{ marginTop: 16 }}>
        <DataTable
          rows={list}
          pageSize={10}
          columns={[
            {
              key: "n",
              label: "Role",
              className: "nowrap",
              render: (r) => (
                <>
                  <b style={{ color: "var(--text)" }}>{r.name}</b>
                  {r.locked ? (
                    <>
                      {" "}
                      <Icon name="lock" className="icon--sm text-3" />
                    </>
                  ) : null}
                </>
              ),
            },
            { key: "d", label: "Description", render: (r) => r.description || "—" },
            {
              key: "a",
              label: "Access",
              render: (r) =>
                r.locked ? (
                  <span className="tag">Full access to every module</span>
                ) : (
                  <div className="tags" style={{ margin: 0 }}>
                    {C.MODULES.filter((m) => r.perms[m.key]).length ? (
                      C.MODULES.filter((m) => r.perms[m.key]).map((m) => (
                        <span key={m.key} className="tag">
                          {m.label}: {m.levels[r.perms[m.key]!]}
                        </span>
                      ))
                    ) : (
                      <span className="text-3">No access</span>
                    )}
                  </div>
                ),
            },
            { key: "u", label: "Staff", className: "num nowrap", render: (r) => people(r.id) },
            {
              key: "x",
              label: "",
              className: "num nowrap",
              render: (r) =>
                r.locked ? (
                  <span className="text-3" style={{ fontSize: "var(--fs-sm)" }}>
                    Fixed
                  </span>
                ) : manage ? (
                  <>
                    <button
                      className="btn btn--ghost btn--sm"
                      type="button"
                      onClick={() =>
                        roleDialog({
                          title: `Edit ${r.name}`,
                          sub: "Changes apply to everyone with this role the next time they sign in or refresh.",
                          areas: C.MODULES,
                          role: r,
                          fixed: FIXED,
                          onSave: (v) => {
                            C.saveRole({ id: r.id, ...v });
                            toast(`${v.name} saved.`);
                          },
                        })
                      }
                    >
                      Edit
                    </button>
                    <button
                      className="btn btn--ghost btn--sm"
                      type="button"
                      style={{ color: "var(--danger)" }}
                      onClick={() => del(r.id, r.name)}
                    >
                      Delete
                    </button>
                  </>
                ) : null,
            },
          ]}
        />
      </div>
    </Panel>
  );
}
