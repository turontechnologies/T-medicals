"use client";

/**
 * Hospital settings against the real API (contract §13): Hospital info (§13.1–13.2), Fees
 * (§13.3: registration, consultation types, lab tests), Users (§13.5) and Roles (§13.4).
 * The markup is the prototype's (`settings.tsx`). "Remove" archives, as the server does.
 *
 * Gaps against the design, listed in backend-handoff.md: the hospital's status and each
 * consultation type's "Booked so far" count aren't in the API, so those two readouts are
 * left out; the Users tab filters by role on the device.
 *
 * Author: Adedara Samuel
 */
import Link from "next/link";
import { type ChangeEvent, type FormEvent, useState } from "react";

import { DataTable, usePaging } from "@/components/tm/data-table";
import { Select } from "@/components/tm/fields";
import { Avatar, Badge, Icon } from "@/components/tm/icon";
import { PageSkeleton } from "@/components/tm/loading";
import { LoadError } from "@/components/tm/load-error";
import { confirm, Modal, ModalHead, openDialog, toast } from "@/components/tm/overlay";
import { roleDialog } from "@/components/tm/perm-checklist";
import { Screen } from "@/components/tm/screen";
import { routes } from "@/config/routes";
import {
  useFees,
  useHospitalSettings,
  useLabTestList,
  useModules,
  useSettingsUsers,
} from "@/hooks/queries/use-settings";
import { useRoles } from "@/hooks/queries/use-staff";
import { useDebounced } from "@/hooks/use-debounced";
import { ApiError } from "@/lib/api/api-error";
import { runApi } from "@/lib/api/run";
import { getQueryClient } from "@/lib/query/query-client";
import { queryKeys } from "@/lib/query/query-keys";
import * as C from "@/lib/tm/core";
import { cx } from "@/lib/tm/cx";
import { ago, money, plural } from "@/lib/tm/format";
import { useSticky } from "@/lib/tm/use-sticky";
import { settingsService } from "@/services/settings.service";
import type {
  ApiConsultType,
  ApiLabTestDef,
  ApiModuleDef,
  ApiRole,
  HospitalBody,
  HospitalSettings,
  SettingsUser,
} from "@/types/api-models";
import type { AccountStatus } from "@/types/domain";

import { PageHeader, Panel, Tabs } from "./common";
import { cropPhoto, SplitSection } from "./patient-dialogs";

type SetTab = "details" | "fees" | "users" | "roles";

/** Fees feed booking (§6.3) and the doctor's test picker (§8), so refresh those too. */
const FEE_KEYS = [queryKeys.settings.all, queryKeys.dashboard.all];
const ACCESS_KEYS = [queryKeys.settings.all, queryKeys.staff.all, queryKeys.dashboard.all];

export function ApiSettingsScreen() {
  const [tab, setTab] = useSticky<SetTab>("set.tab", "details");
  const m = C.me();
  const hospital = m?.kind === "staff" ? m.hospital?.name : "";
  // Users and Roles need settings 3 to change; the server lets settings 1 read roles, but
  // GET /settings/users needs 3 (§13.5), so the Users tab is shown from level 3.
  const tabs: [SetTab, string][] = [
    ["details", "Hospital info"],
    ["fees", "Fees"],
    ...(C.can("settings", 3) ? ([["users", "Users"]] as [SetTab, string][]) : []),
    ["roles", "Roles"],
  ];
  const cur = tabs.some(([k]) => k === tab) ? tab : "details";
  return (
    <Screen title="Settings" perm={["settings", 1]}>
      <PageHeader
        title="Settings"
        lede={`${hospital} settings. Your light or dark preference is the moon icon at the top.`}
      />
      <Tabs tabs={tabs} value={cur} onChange={setTab} />
      {cur === "details" ? <DetailsTab /> : null}
      {cur === "fees" ? <FeesTab /> : null}
      {cur === "users" ? <Users /> : null}
      {cur === "roles" ? <Roles /> : null}
    </Screen>
  );
}

/* ------------------------------------------------------------------ */
/* Hospital details                                                    */
/* ------------------------------------------------------------------ */

type DKey =
  "name" | "type" | "reg" | "beds" | "email" | "phone" | "website" | "address" | "city" | "state";

function DetailsTab() {
  const q = useHospitalSettings();
  if (q.isPending) return <PageSkeleton tiles={0} />;
  if (q.isError || !q.data) return <LoadError error={q.error} retry={() => q.refetch()} />;
  return <Details key={q.dataUpdatedAt} h={q.data} />;
}

function Details({ h }: { h: HospitalSettings }) {
  const ed = C.can("settings", 2);
  const [logo, setLogo] = useState<string | undefined>(h.logo || undefined);
  const [busy, setBusy] = useState(false);
  const [bad, setBad] = useState<string[]>([]);
  const [v, setV] = useState<Record<DKey, string>>({
    name: h.name || "",
    type: h.type || "",
    reg: h.reg || "",
    beds: h.beds != null ? String(h.beds) : "",
    email: h.email || "",
    phone: h.phone || "",
    website: h.website || "",
    address: h.address || "",
    city: h.city || "",
    state: h.state || "",
  });
  const f = (k: DKey, label: string, ph: string, type = "text") => (
    <label className="field">
      <span className="field__label">{label}</span>
      <input
        className={cx("input", bad.includes(k) && "is-invalid")}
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

  async function submit(e: FormEvent) {
    e.preventDefault();
    if (busy) return;
    if (!v.name.trim()) {
      setBad(["name"]);
      return toast("The hospital needs a name.", { tone: "danger" });
    }
    const body: HospitalBody = {
      name: v.name.trim(),
      type: v.type.trim(),
      reg: v.reg.trim(),
      beds: v.beds === "" ? 0 : +v.beds,
      email: v.email.trim(),
      phone: v.phone.trim(),
      website: v.website.trim(),
      address: v.address.trim(),
      city: v.city.trim(),
      state: v.state.trim(),
    };
    // Only send the logo when it changed: it can be a large data URL. "" clears it (§13.2).
    if ((logo || "") !== (h.logo || "")) body.logo = logo || "";
    setBusy(true);
    setBad([]);
    await runApi(() => settingsService.saveHospital(body), {
      invalidate: [queryKeys.settings.hospital(), queryKeys.auth.me(), queryKeys.dashboard.all],
      onFieldErrors: (fields) => {
        setBad(Object.keys(fields));
        toast(Object.values(fields)[0], { tone: "danger" });
      },
    });
    setBusy(false);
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
          </div>
        </SplitSection>
        {ed ? (
          <div className="form-actions">
            <button className="btn btn--primary" type="submit" disabled={busy}>
              {busy ? "Saving…" : "Save details"}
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

function FeesTab() {
  const ed = C.can("settings", 2);
  const fees = useFees();
  const [q, setQ] = useState("");
  const search = useDebounced(q.trim());
  const paging = usePaging(search, 8);
  const tests = useLabTestList(search, paging.apiPage, paging.size);

  if (fees.isPending) return <PageSkeleton tiles={0} />;
  if (fees.isError || !fees.data)
    return <LoadError error={fees.error} retry={() => fees.refetch()} />;
  const types = fees.data.consultTypes.filter((t) => !t.archived);

  async function remove(kind: "ct" | "lt", item: ApiConsultType | ApiLabTestDef) {
    if (kind === "ct" && types.length < 2)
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
    await runApi<ApiConsultType | ApiLabTestDef>(
      () =>
        kind === "ct"
          ? settingsService.archiveConsultType(item.id, true)
          : settingsService.archiveLabTest(item.id, true),
      { success: `${item.name} removed.`, invalidate: FEE_KEYS },
    );
  }
  const actions = (kind: "ct" | "lt", item: ApiConsultType | ApiLabTestDef) =>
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
        <RegistrationFee key={fees.data.registration} amount={fees.data.registration} ed={ed} />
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
            rows={types}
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
          {tests.isError ? (
            <LoadError error={tests.error} retry={() => tests.refetch()} />
          ) : (
            <DataTable
              rows={tests.data?.content ?? []}
              loading={tests.isPending}
              server={paging.server(tests.data?.totalElements ?? 0)}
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
          )}
        </div>
      </Panel>
      <p className="text-3" style={{ fontSize: "var(--fs-sm)" }}>
        Changes apply to bills created from now on. Bills already issued keep their prices.
      </p>
    </div>
  );
}

function RegistrationFee({ amount, ed }: { amount: number; ed: boolean }) {
  const [reg, setReg] = useState(String(amount));
  const [busy, setBusy] = useState(false);
  return (
    <form
      noValidate
      onSubmit={async (e) => {
        e.preventDefault();
        if (busy) return;
        if (reg === "" || !(+reg >= 0))
          return toast("Enter the registration fee.", { tone: "danger" });
        setBusy(true);
        await runApi(() => settingsService.setRegistrationFee(Math.round(+reg)), {
          invalidate: FEE_KEYS,
        });
        setBusy(false);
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
            <button className="btn btn--primary" type="submit" disabled={busy}>
              {busy ? "Saving…" : "Save changes"}
            </button>
          </div>
        ) : null}
      </SplitSection>
    </form>
  );
}

function feeDialog(kind: "ct" | "lt", item?: ApiConsultType | ApiLabTestDef) {
  return openDialog((done) => <FeeDialog kind={kind} item={item} done={() => done(undefined)} />);
}

function FeeDialog({
  kind,
  item,
  done,
}: {
  kind: "ct" | "lt";
  item?: ApiConsultType | ApiLabTestDef;
  done: () => void;
}) {
  const isCt = kind === "ct";
  const it = (item || {}) as Partial<ApiConsultType & ApiLabTestDef>;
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
  const [busy, setBusy] = useState(false);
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

  async function submit(e: FormEvent) {
    e.preventDefault();
    if (busy) return;
    const miss = ["name", amountKey].filter((k) => !v[k as keyof typeof v].trim());
    setBad(miss);
    if (miss.length) return setErr("Fill in the highlighted fields.");
    setErr("");
    const name = v.name.trim();
    setBusy(true);
    const ct = { name, fee: Math.round(+v.fee), description: v.description.trim() };
    const lt = {
      name,
      price: Math.round(+v.price),
      unit: v.unit.trim(),
      range: v.range.trim(),
    };
    const r = await runApi<unknown>(
      () =>
        isCt
          ? item
            ? settingsService.saveConsultType(item.id, ct)
            : settingsService.addConsultType(ct)
          : item
            ? settingsService.saveLabTest(item.id, lt)
            : settingsService.addLabTest(lt),
      {
        success: item ? `${name} updated.` : `${name} added.`,
        invalidate: FEE_KEYS,
        onFieldErrors: (fields) => {
          setBad(Object.keys(fields));
          setErr(Object.values(fields)[0]);
        },
        onError: (ae: ApiError) => {
          if (ae.status === 409) setBad(["name"]);
          setErr(ae.message);
        },
      },
    );
    setBusy(false);
    if (r) done();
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
          <button className="btn btn--primary" type="submit" disabled={busy}>
            {busy ? "Saving…" : item ? "Save changes" : isCt ? "Add type" : "Add test"}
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
  const search = useDebounced(f.q.trim());
  const users = useSettingsUsers(search, f.s as AccountStatus | "");
  const roles = useRoles();
  const rows = (users.data?.content ?? []).filter((u) => !f.r || u.role.id === f.r);

  async function toggle(u: SettingsUser) {
    const dis = u.account.status !== "Disabled";
    if (
      dis &&
      !(await confirm({
        title: `Disable ${u.name}’s sign-in?`,
        text: "They’ll be signed out and can’t sign back in until you enable them again.",
        confirmLabel: "Disable",
        tone: "danger",
      }))
    )
      return;
    await runApi(() => settingsService.setUserAccount(u.id, dis ? "Disabled" : "Active"), {
      success: dis ? "Account disabled." : "Account enabled.",
      invalidate: ACCESS_KEYS,
    });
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
            ...(roles.data ?? []).map((r) => ({ value: r.id, label: r.name })),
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
        {users.isError ? (
          <LoadError error={users.error} retry={() => users.refetch()} />
        ) : (
          <DataTable
            rows={rows}
            loading={users.isPending}
            resetKey={JSON.stringify(f)}
            pageSize={10}
            empty={{ title: "No users match", text: "" }}
            columns={[
              {
                key: "n",
                label: "Name",
                render: (u) => (
                  <div className="member-cell">
                    <Avatar
                      person={{ name: u.name.replace(/^Dr\. /, ""), photo: u.photo }}
                      className="avatar--sm"
                    />
                    <div className="member-cell__text">
                      <b>{u.name}</b>
                      <div className="member-cell__meta">
                        {u.id}
                        {u.id === me?.id ? (
                          <span className="text-3" style={{ fontWeight: 500 }}>
                            {" "}
                            (you)
                          </span>
                        ) : null}
                      </div>
                    </div>
                  </div>
                ),
              },
              { key: "e", label: "Email", render: (u) => u.email },
              { key: "r", label: "Role", className: "nowrap", render: (u) => u.role.name },
              {
                key: "l",
                label: "Last sign-in",
                className: "nowrap",
                render: (u) =>
                  u.account.lastSignIn ? (
                    ago(u.account.lastSignIn)
                  ) : (
                    <span className="text-3">Never</span>
                  ),
              },
              {
                key: "a",
                label: "Status",
                className: "nowrap",
                render: (u) => <Badge status={u.account.status} />,
              },
              {
                key: "x",
                label: "",
                className: "num nowrap",
                render: (u) =>
                  manage ? (
                    <>
                      <button
                        className="btn btn--ghost btn--sm"
                        type="button"
                        onClick={() => userDialog(u, roles.data ?? [])}
                      >
                        Edit
                      </button>
                      {u.id === me?.id ? null : (
                        <button
                          className="btn btn--ghost btn--sm"
                          type="button"
                          style={
                            u.account.status === "Disabled" ? undefined : { color: "var(--danger)" }
                          }
                          onClick={() => toggle(u)}
                        >
                          {u.account.status === "Disabled" ? "Enable" : "Disable"}
                        </button>
                      )}
                    </>
                  ) : null,
              },
            ]}
          />
        )}
      </div>
    </Panel>
  );
}

function userDialog(u: SettingsUser, roles: ApiRole[]) {
  return openDialog((done) => <UserDialog u={u} roles={roles} done={() => done(undefined)} />);
}

function UserDialog({ u, roles, done }: { u: SettingsUser; roles: ApiRole[]; done: () => void }) {
  const own = roles.find((r) => r.id === u.role.id);
  // The hospital keeps at least one Global Admin (the locked role).
  const locked = !!own?.locked && (own.staffCount ?? 0) < 2;
  const [roleId, setRoleId] = useState(u.role.id);
  const [busy, setBusy] = useState(false);
  const [mailing, setMailing] = useState(false);
  const [err, setErr] = useState("");

  async function save(e: FormEvent) {
    e.preventDefault();
    if (busy) return;
    if (roleId === u.role.id) return done();
    const name = roles.find((r) => r.id === roleId)?.name;
    setBusy(true);
    const r = await runApi(() => settingsService.setUserRole(u.id, roleId), {
      success: `${u.name} is now ${name}.`,
      invalidate: ACCESS_KEYS,
      onFieldErrors: (f) => setErr(Object.values(f)[0]),
      onError: (ae) => setErr(ae.message),
    });
    setBusy(false);
    if (r) done();
  }

  async function mail() {
    setMailing(true);
    await runApi(
      () =>
        u.account.status === "Invited"
          ? settingsService.resendInvite(u.id)
          : settingsService.sendPasswordReset(u.id),
      { invalidate: [queryKeys.settings.users()] },
    );
    setMailing(false);
  }

  return (
    <Modal className="modal modal--md" onClose={done}>
      <form noValidate style={{ display: "contents" }} onSubmit={save}>
        <div className="modal__head">
          <div className="member-cell">
            <Avatar person={{ name: u.name.replace(/^Dr\. /, ""), photo: u.photo }} />
            <div className="member-cell__text">
              <h2 className="modal__title">Edit {u.name}</h2>
              <p className="modal__sub">{u.email} · Changes are recorded in the activity log.</p>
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
                <Badge status={u.account.status} />{" "}
                <span className="text-2" style={{ fontSize: "var(--fs-sm)" }}>
                  {u.account.lastSignIn
                    ? `Last signed in ${ago(u.account.lastSignIn)}`
                    : "Hasn’t signed in yet"}
                </span>
              </span>
              {u.account.status !== "Disabled" ? (
                <button
                  className="btn btn--secondary btn--sm"
                  type="button"
                  disabled={mailing}
                  onClick={mail}
                >
                  {mailing
                    ? "Sending…"
                    : u.account.status === "Invited"
                      ? "Resend invite"
                      : "Send password reset"}
                </button>
              ) : null}
            </div>
          </div>
          <span className="field__error">{err}</span>
        </div>
        <div className="modal__foot">
          <button className="btn btn--secondary" type="button" onClick={done}>
            Cancel
          </button>
          <button className="btn btn--primary" type="submit" disabled={locked || busy}>
            {busy ? "Saving…" : "Save changes"}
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

/** Save through the API; a failure is thrown so the role dialog shows it in place. */
async function saveRole(id: string | null, v: { name: string; description: string; perms: Record<string, number> }) {
  try {
    await (id ? settingsService.saveRole(id, v) : settingsService.addRole(v));
    const qc = getQueryClient();
    await Promise.all(ACCESS_KEYS.map((queryKey) => qc.invalidateQueries({ queryKey })));
    // The design's wording, which names the role (the server says "Role created.").
    toast(id ? `${v.name} saved.` : `${v.name} created.`);
  } catch (e) {
    const ae = ApiError.from(e);
    throw new Error(ae.isValidation ? Object.values(ae.fieldErrors!)[0] : ae.message);
  }
}

function Roles() {
  const manage = C.can("settings", 3);
  const roles = useRoles();
  const modules = useModules();
  if (roles.isPending || modules.isPending) return <PageSkeleton tiles={0} />;
  if (roles.isError || !roles.data)
    return <LoadError error={roles.error} retry={() => roles.refetch()} />;
  if (modules.isError || !modules.data)
    return <LoadError error={modules.error} retry={() => modules.refetch()} />;
  const areas: ApiModuleDef[] = modules.data;
  const list = roles.data;

  async function del(r: ApiRole) {
    const n = r.staffCount ?? 0;
    if (n)
      return toast(
        `${plural(n, "person", "people")} still ${n === 1 ? "has" : "have"} this role. Move them to another role first.`,
        { tone: "danger" },
      );
    if (
      !(await confirm({
        title: `Delete ${r.name}?`,
        text: "This can’t be undone.",
        confirmLabel: "Delete role",
        tone: "danger",
      }))
    )
      return;
    await runApi(() => settingsService.deleteRole(r.id), {
      success: `${r.name} deleted.`,
      invalidate: ACCESS_KEYS,
    });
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
                areas,
                fixed: FIXED,
                onSave: (v) => saveRole(null, v),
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
                    {areas.filter((m) => r.perms[m.key]).length ? (
                      areas
                        .filter((m) => r.perms[m.key])
                        .map((m) => (
                          <span key={m.key} className="tag">
                            {m.label}: {m.levels[r.perms[m.key]]}
                          </span>
                        ))
                    ) : (
                      <span className="text-3">No access</span>
                    )}
                  </div>
                ),
            },
            { key: "u", label: "Staff", className: "num nowrap", render: (r) => r.staffCount ?? 0 },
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
                          areas,
                          role: r,
                          fixed: FIXED,
                          onSave: (v) => saveRole(r.id, v),
                        })
                      }
                    >
                      Edit
                    </button>
                    <button
                      className="btn btn--ghost btn--sm"
                      type="button"
                      style={{ color: "var(--danger)" }}
                      onClick={() => del(r)}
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
