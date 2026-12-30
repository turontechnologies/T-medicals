"use client";

/**
 * Register / edit a patient (two-step wizard) and book a consultation.
 * Ported from the design's registerDialog() and bookDialog().
 *
 * Backend: POST /patients, PATCH /patients/{id}, POST /consultations
 * (see docs/api-contract.md). Registration and booking each create a bill
 * that must be paid before the patient is active / joins the queue.
 *
 * Author: Adedara Samuel
 */
import Link from "next/link";
import { type ChangeEvent, type FormEvent, type ReactNode, useState } from "react";

import { DatePicker, Select } from "@/components/tm/fields";
import { Avatar, Icon, PatientCell } from "@/components/tm/icon";
import { Modal, ModalHead, openDialog } from "@/components/tm/overlay";
import { payBill } from "@/components/tm/api-payment";
import { openPay } from "@/components/tm/payment";
import { SearchSelect } from "@/components/tm/search-select";
import { isApiMode } from "@/config/data-source";
import { routes } from "@/config/routes";
import { useDoctors, usePatients } from "@/hooks/queries/use-patients";
import { useFees } from "@/hooks/queries/use-settings";
import { useDebounced } from "@/hooks/use-debounced";
import { runApi } from "@/lib/api/run";
import { queryKeys } from "@/lib/query/query-keys";
import * as C from "@/lib/tm/core";
import { cx } from "@/lib/tm/cx";
import { money } from "@/lib/tm/format";
import { go } from "@/lib/tm/go";
import { act } from "@/lib/tm/use-tm";
import { consultationsService } from "@/services/consultations.service";
import { patientsService } from "@/services/patients.service";
import type { PatientInputBody, PatientRow } from "@/types/api-models";
import type { Patient } from "@/types/domain";

const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

export function SplitSection({
  title,
  text,
  children,
}: {
  title: string;
  text: string;
  children: ReactNode;
}) {
  return (
    <div className="split-section">
      <div>
        <div className="split-section__title">{title}</div>
        <p className="split-section__text">{text}</p>
      </div>
      <div className="split-section__fields">{children}</div>
    </div>
  );
}

/** Square-crop an image file to a 240px JPEG data URL (the design's photo picker). */
export function cropPhoto(file: File): Promise<string> {
  return new Promise((resolve, reject) => {
    const rd = new FileReader();
    const img = new Image();
    rd.onload = () => {
      img.onload = () => {
        const cv = document.createElement("canvas");
        const sz = 240;
        const k = Math.min(img.width, img.height);
        cv.width = cv.height = sz;
        cv.getContext("2d")!.drawImage(
          img,
          (img.width - k) / 2,
          (img.height - k) / 2,
          k,
          k,
          0,
          0,
          sz,
          sz,
        );
        resolve(cv.toDataURL("image/jpeg", 0.85));
      };
      img.onerror = reject;
      img.src = rd.result as string;
    };
    rd.onerror = reject;
    rd.readAsDataURL(file);
  });
}

type Form = Record<
  | "name"
  | "phone"
  | "sex"
  | "dob"
  | "email"
  | "address"
  | "blood"
  | "genotype"
  | "allergies"
  | "conditions"
  | "medications"
  | "hmoProvider"
  | "hmoNumber"
  | "nokName"
  | "nokRel"
  | "nokPhone"
  | "nokEmail"
  | "nokAddress",
  string
>;
type Key = keyof Form;

const REQUIRED: Record<1 | 2, Key[]> = {
  1: ["name", "phone", "sex", "dob", "address"],
  2: ["nokName", "nokRel", "nokPhone"],
};
const EMAILS: Record<1 | 2, Key[]> = { 1: ["email"], 2: ["nokEmail"] };

/** Register a new patient, or edit `ep` (changes go to the activity log). */
export function registerDialog(ep: Patient | null = null) {
  return openDialog((done) => <RegisterDialog ep={ep} done={() => done(undefined)} />);
}

/** Server field paths (contract 5.2) to this form's keys. */
const SERVER_KEYS: Record<string, Key> = {
  "nok.name": "nokName",
  "nok.relationship": "nokRel",
  "nok.phone": "nokPhone",
  "nok.email": "nokEmail",
  "nok.address": "nokAddress",
  "hmo.provider": "hmoProvider",
  "hmo.number": "hmoNumber",
};
const STEP1: Key[] = [
  "name",
  "phone",
  "sex",
  "dob",
  "email",
  "address",
  "blood",
  "genotype",
  "allergies",
  "conditions",
  "medications",
  "hmoProvider",
  "hmoNumber",
];

function RegisterDialog({ ep, done }: { ep: Patient | null; done: () => void }) {
  // API mode: the fee comes from GET /settings/fees (§13.3); the server bills it on save.
  const apiFees = useFees(isApiMode);
  const f = isApiMode
    ? apiFees.data
      ? { registration: apiFees.data.registration }
      : null
    : C.fees();
  const [busy, setBusy] = useState(false);
  const j = (a?: string[]) => (a || []).join(", ");
  const nk = ep?.nok || null;
  const [v, setV] = useState<Form>({
    name: ep?.name || "",
    phone: ep?.phone || "",
    sex: ep?.sex || "",
    dob: ep?.dob || "",
    email: ep?.email || "",
    address: ep?.address || "",
    blood: ep?.blood || "",
    genotype: ep?.genotype || "",
    allergies: j(ep?.allergies),
    conditions: j(ep?.conditions),
    medications: j(ep?.medications),
    hmoProvider: ep?.hmo?.provider || "",
    hmoNumber: ep?.hmo?.number || "",
    nokName: nk?.name || "",
    nokRel: nk?.relationship || "",
    nokPhone: nk?.phone || "",
    nokEmail: nk?.email || "",
    nokAddress: nk?.address || "",
  });
  const [step, setStep] = useState<1 | 2>(1);
  const [pic, setPic] = useState<string | null>(ep?.photo || null);
  const [err, setErr] = useState<ReactNode>("");
  const [bad, setBad] = useState<Set<Key>>(new Set());

  const set = (k: Key) => (e: ChangeEvent<HTMLInputElement | HTMLSelectElement>) =>
    setV({ ...v, [k]: e.target.value });

  const inp = (k: Key, label: string, ph: string, req = true, type = "text", inputMode?: "tel") => (
    <label className="field">
      <span className="field__label">
        {label} {req ? <span className="req">*</span> : <span className="text-3">(optional)</span>}
      </span>
      <input
        className={cx("input", bad.has(k) && "is-invalid")}
        name={k}
        type={type}
        inputMode={inputMode}
        required={req}
        placeholder={ph}
        value={v[k]}
        onChange={set(k)}
      />
    </label>
  );
  const sel = (k: Key, label: string, opts: string[], first: string, req = false) => (
    <label className="field">
      <span className="field__label">
        {label}
        {req ? (
          <>
            {" "}
            <span className="req">*</span>
          </>
        ) : null}
      </span>
      <Select
        invalid={bad.has(k)}
        value={v[k]}
        onChange={(x) => setV({ ...v, [k]: x })}
        options={[{ value: "", label: first }, ...opts]}
      />
    </label>
  );

  async function onPhoto(e: ChangeEvent<HTMLInputElement>) {
    const fl = e.target.files?.[0];
    if (!fl) return;
    if (fl.size > 5 * 1024 * 1024) return setErr("Use a photo under 5 MB.");
    setPic(await cropPhoto(fl));
  }

  function submit(e: FormEvent) {
    e.preventDefault();
    const val = (k: Key) => v[k].trim();
    const missing = REQUIRED[step].filter((k) => !val(k));
    const badEmail = EMAILS[step].filter((k) => val(k) && !EMAIL.test(val(k)));
    setBad(new Set([...missing, ...badEmail]));
    if (missing.length) return setErr("Fill in the highlighted fields.");
    if (badEmail.length) return setErr("Check the highlighted email address.");
    setErr("");
    if (step === 1) {
      const dup = isApiMode
        ? undefined
        : C.byHosp(C.getState().patients).find(
            (p) =>
              (!ep || p.id !== ep.id) &&
              p.phone.replace(/\s/g, "") === val("phone").replace(/\s/g, "") &&
              p.name.toLowerCase() === val("name").toLowerCase(),
          );
      if (dup)
        return setErr(
          <>
            This patient may already be registered:{" "}
            <Link href={routes.patient(dup.id)} onClick={done}>
              {dup.name} ({dup.id})
            </Link>
            .
          </>,
        );
      setStep(2);
      return;
    }
    const list = (x: string) =>
      x
        .split(",")
        .map((y) => y.trim())
        .filter(Boolean);
    const data = {
      photo: pic || undefined,
      name: val("name"),
      phone: val("phone"),
      sex: val("sex"),
      dob: val("dob"),
      email: val("email"),
      address: val("address"),
      nok: {
        name: val("nokName"),
        relationship: val("nokRel"),
        phone: val("nokPhone"),
        email: val("nokEmail"),
        address: val("nokAddress"),
      },
      blood: val("blood"),
      genotype: val("genotype"),
      allergies: list(v.allergies),
      conditions: list(v.conditions),
      medications: list(v.medications),
      hmo: val("hmoProvider") ? { provider: val("hmoProvider"), number: val("hmoNumber") } : null,
    };
    if (isApiMode) return void saveApi(data);
    if (ep) {
      if (act(() => C.updatePatient(ep.id, data), "Patient details saved.") !== null) done();
      return;
    }
    const p = act(() => C.registerPatient(data));
    if (!p) return;
    done();
    go(routes.patient(p.id));
    setTimeout(() => p.registrationBillId && openPay(p.registrationBillId), 50);
  }

  /** POST /patients (§5.2) or PATCH /patients/{id} (§5.4), then take the registration fee. */
  async function saveApi(data: {
    photo?: string;
    name: string;
    phone: string;
    sex: string;
    dob: string;
    email: string;
    address: string;
    nok: { name: string; relationship: string; phone: string; email: string; address: string };
    blood: string;
    genotype: string;
    allergies: string[];
    conditions: string[];
    medications: string[];
    hmo: { provider: string; number: string } | null;
  }) {
    const opt = (x: string) => x || undefined;
    const body: PatientInputBody = {
      name: data.name,
      sex: data.sex,
      dob: data.dob,
      phone: data.phone,
      email: ep ? data.email : opt(data.email),
      address: ep ? data.address : opt(data.address),
      photo: ep ? (data.photo ?? null) : data.photo,
      blood: data.blood || (ep ? null : undefined),
      genotype: data.genotype || (ep ? null : undefined),
      allergies: data.allergies,
      conditions: data.conditions,
      medications: data.medications,
      hmo: data.hmo,
      nok: {
        name: data.nok.name,
        relationship: data.nok.relationship,
        phone: data.nok.phone,
        email: opt(data.nok.email),
        address: opt(data.nok.address),
      },
    };
    setBusy(true);
    const onFieldErrors = (fields: Record<string, string>) => {
      const keys = Object.keys(fields).map((k) => SERVER_KEYS[k] ?? (k as Key));
      setBad(new Set(keys));
      setErr(Object.values(fields)[0]);
      if (keys.some((k) => STEP1.includes(k))) setStep(1);
    };
    const onError = (e: { message: string }) => setErr(e.message);
    if (ep) {
      const r = await runApi(() => patientsService.update(ep.id, body), {
        invalidate: [queryKeys.patients.all],
        success: "Patient details saved.",
        onFieldErrors,
        onError,
      });
      setBusy(false);
      if (r) done();
      return;
    }
    const r = await runApi(() => patientsService.register(body), {
      invalidate: [queryKeys.patients.all],
      success: (x) =>
        x.bill.totals.balance
          ? `${x.patient.name} registered as ${x.patient.id}. Take the registration fee to finish.`
          : `${x.patient.name} registered as ${x.patient.id}.`,
      onFieldErrors,
      onError: (e) => {
        onError(e);
        if (e.status === 409) setStep(1);
      },
    });
    setBusy(false);
    if (!r) return;
    done();
    go(routes.patient(r.patient.id));
    if (r.bill.totals.balance) setTimeout(() => payBill(r.bill.id), 50);
  }

  const steps: [string, 1 | 2][] = [
    ["Patient details", 1],
    ["Next of kin", 2],
  ];

  return (
    <Modal className="modal modal--split" onClose={done} closeOnBackdrop={false}>
      <form noValidate style={{ display: "contents" }} onSubmit={submit}>
        <ModalHead
          title={ep ? `Edit ${ep.name}` : "Register a patient"}
          sub={
            <>
              Step {step} of 2 ·{" "}
              {ep
                ? `${ep.id} · Changes are recorded in the patient’s activity log.`
                : f
                  ? `Registration completes once the ${money(f.registration)} fee is paid.`
                  : "Registration completes once the fee is paid."}
            </>
          }
          onClose={done}
        />
        <div className="modal__body form-grid">
          <div className="wiz-steps">
            {steps.map(([l, n], i) => (
              <span key={n} style={{ display: "contents" }}>
                {i ? <span className="wiz-line" /> : null}
                <span className={cx("wiz-step", step === n && "is-current", step > n && "is-done")}>
                  <span className="wiz-step__n">{step > n ? <Icon name="check" /> : n}</span>
                  {l}
                </span>
              </span>
            ))}
          </div>
          {step === 1 ? (
            <>
              <SplitSection
                title="Personal details"
                text="Who the patient is and how to reach them. The photo helps staff confirm who they’re treating."
              >
                <div className="photo-pick">
                  <span>
                    {pic ? (
                      <span className="avatar avatar--xl">
                        {/* eslint-disable-next-line @next/next/no-img-element -- local data URL */}
                        <img src={pic} alt="" />
                      </span>
                    ) : (
                      <span className="avatar avatar--xl">
                        <Icon name="user" />
                      </span>
                    )}
                  </span>
                  <div>
                    <label className="btn btn--secondary btn--sm">
                      <Icon name="upload" className="icon--sm" />
                      <span>{pic ? "Change photo" : "Add photo"}</span>
                      <input
                        type="file"
                        accept="image/*"
                        capture="user"
                        className="sr-only"
                        onChange={onPhoto}
                      />
                    </label>
                    <p className="field__hint" style={{ marginTop: 6 }}>
                      Optional. JPG or PNG.
                    </p>
                  </div>
                </div>
                <div className="form-grid form-grid--2">
                  {inp("name", "Full name", "Surname and first name")}
                  {inp("phone", "Phone", "0803 000 0000", true, "text", "tel")}
                  {sel("sex", "Sex", ["Female", "Male"], "Select", true)}
                  <label className="field">
                    <span className="field__label">
                      Date of birth <span className="req">*</span>
                    </span>
                    <DatePicker
                      invalid={bad.has("dob")}
                      max={C.day()}
                      value={v.dob}
                      placeholder="Pick date of birth"
                      onChange={(x) => setV({ ...v, dob: x })}
                    />
                  </label>
                  {inp("email", "Email", "e.g. ada@gmail.com", false, "email")}
                  {inp("address", "Address", "House number, street, area")}
                </div>
              </SplitSection>
              <SplitSection
                title="Medical history"
                text="What clinicians should know before treating. Separate several allergies, conditions or medications with commas."
              >
                <div className="form-grid form-grid--2">
                  {sel(
                    "blood",
                    "Blood group",
                    ["A+", "A-", "B+", "B-", "AB+", "AB-", "O+", "O-"],
                    "Unknown",
                  )}
                  {sel("genotype", "Genotype", ["AA", "AS", "AC", "SS", "SC"], "Unknown")}
                </div>
                {inp("allergies", "Allergies", "e.g. Penicillin, Sulfa drugs", false)}
                <div className="form-grid form-grid--2">
                  {inp("conditions", "Existing conditions", "e.g. Hypertension, Asthma", false)}
                  {inp("medications", "Current medications", "e.g. Amlodipine 5mg daily", false)}
                </div>
              </SplitSection>
              <SplitSection
                title="Insurance"
                text="If the patient is covered by an HMO. Leave blank for self-pay."
              >
                <div className="form-grid form-grid--2">
                  {inp("hmoProvider", "HMO / insurer", "e.g. Hygeia HMO", false)}
                  {inp("hmoNumber", "HMO number", "e.g. HYG-118202", false)}
                </div>
              </SplitSection>
            </>
          ) : (
            <>
              <SplitSection
                title="Patient"
                text="You’re adding the emergency contact for this patient."
              >
                <div className="review-box">
                  <Avatar person={{ name: v.name, photo: pic || undefined }} />
                  <div>
                    <b>{v.name}</b>
                    <div className="text-2" style={{ fontSize: "var(--fs-sm)" }}>
                      {v.sex}, {C.age(v.dob)} years · {v.phone}
                    </div>
                  </div>
                </div>
              </SplitSection>
              <SplitSection
                title="Next of kin"
                text="Who the hospital should contact in an emergency, and how they’re related to the patient."
              >
                <div className="form-grid form-grid--2">
                  {inp("nokName", "Full name", "e.g. Ngozi Okafor")}
                  {sel(
                    "nokRel",
                    "Relationship",
                    ["Spouse", "Parent", "Child", "Sibling", "Relative", "Friend", "Guardian"],
                    "Select",
                    true,
                  )}
                  {inp("nokPhone", "Phone", "0803 000 0000", true, "text", "tel")}
                  {inp("nokEmail", "Email", "e.g. ngozi@gmail.com", false, "email")}
                </div>
                {inp("nokAddress", "Address", "If different from the patient’s", false)}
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
              <button className="btn btn--primary" type="submit" disabled={busy}>
                {busy
                  ? "Saving…"
                  : ep
                    ? "Save changes"
                    : f
                      ? `Register and take ${money(f.registration)}`
                      : "Register and take payment"}
              </button>
            </>
          )}
        </div>
      </form>
    </Modal>
  );
}

/* ------------------------------------------------------------------ */
/* Book consultation                                                   */
/* ------------------------------------------------------------------ */

/** Book a consultation. In API mode pass the patient (when known) so the picker can show it. */
export function bookDialog(patientId: string | null = null, patient?: PickPatient) {
  return openDialog((done) =>
    isApiMode ? (
      <ApiBookDialog patient={patient ?? null} done={() => done(undefined)} />
    ) : (
      <BookDialog patientId={patientId} done={() => done(undefined)} />
    ),
  );
}

function BookDialog({ patientId, done }: { patientId: string | null; done: () => void }) {
  const f = C.fees();
  const today = C.roster()[C.day()] || {};
  const S = C.getState();
  const types = f.consultTypes.filter((t) => !t.archived);
  const doctors = C.byHosp(S.staff).filter(
    (s) =>
      s.status === "Active" &&
      (C.roleOf(s).perms.consultation || 0) >= 3 &&
      /Doctor|Global/.test(C.roleOf(s).name) &&
      s.departments.includes("Consultation"),
  );
  const [pid, setPid] = useState<string | null>(patientId);
  const [type, setType] = useState(types[0]?.id ?? "");
  const [doctor, setDoctor] = useState("");
  const [err, setErr] = useState("");
  const [invalid, setInvalid] = useState(false);
  const busy = (p: Patient) =>
    S.consultations.find((c) => c.patientId === p.id && c.status !== "Completed");

  function submit(e: FormEvent) {
    e.preventDefault();
    if (!pid) {
      setErr("Choose a patient.");
      setInvalid(true);
      return;
    }
    if (C.patient(pid).status !== "Active")
      return setErr("This patient’s registration fee isn’t paid yet. Take that payment first.");
    const c = act(() => C.bookConsultation(pid, type, doctor || null));
    if (!c) return;
    done();
    setTimeout(() => c.billId && openPay(c.billId), 50);
  }

  return (
    <Modal className="modal modal--md" onClose={done} closeOnBackdrop={false}>
      <form noValidate style={{ display: "contents" }} onSubmit={submit}>
        <ModalHead
          title="Book consultation"
          sub="The patient joins the queue once the bill is paid."
          onClose={done}
        />
        <div className="modal__body form-grid">
          <div className="field">
            <span className="field__label">
              Patient <span className="req">*</span>
            </span>
            <SearchSelect
              items={C.byHosp(S.patients)
                .slice()
                .sort((a, b) => a.name.localeCompare(b.name))}
              value={pid}
              itemKey={(p) => p.id}
              text={(p) => `${p.name} ${p.id} ${p.phone}`}
              placeholder="Select a patient"
              searchPlaceholder="Search name, patient ID or phone"
              render={(p) => <PatientCell person={p} sub={p.phone} />}
              invalid={invalid}
              disabled={(p) =>
                p.status === "Pending payment"
                  ? "Fee unpaid"
                  : p.status === "Suspended"
                    ? "Suspended"
                    : busy(p)
                      ? `Already ${busy(p)!.status.toLowerCase()}`
                      : ""
              }
              footer={
                C.can("patients", 2) ? (
                  <button
                    type="button"
                    className="link-cta"
                    style={{ fontSize: "var(--fs-sm)" }}
                    onClick={() => {
                      done();
                      registerDialog();
                    }}
                  >
                    <Icon name="user-plus" className="icon--sm" />
                    Register a new patient
                  </button>
                ) : null
              }
              onChange={(p) => {
                setPid(p.id);
                setErr("");
                setInvalid(false);
              }}
            />
          </div>
          <div className="field">
            <span className="field__label">
              Consultation type <span className="req">*</span>
            </span>
            <div className="choice-cards choice-cards--row">
              {types.map((t) => (
                <label key={t.id} className={cx("choice-card", type === t.id && "is-checked")}>
                  <input
                    className="radio"
                    type="radio"
                    name="type"
                    value={t.id}
                    checked={type === t.id}
                    onChange={() => setType(t.id)}
                  />
                  <span>
                    <b>{t.name}</b>
                    <span>{money(t.fee)}</span>
                  </span>
                </label>
              ))}
            </div>
          </div>
          <label className="field">
            <span className="field__label">Doctor</span>
            <Select
              value={doctor}
              onChange={setDoctor}
              options={[
                { value: "", label: "Any available doctor" },
                ...doctors.map((s) => {
                  const sh = C.shiftInfo(today[s.id]);
                  return {
                    value: s.id,
                    label: (
                      <>
                        {s.name}
                        <span className="text-3">
                          {sh ? ` · on duty ${sh.label}` : " · not on duty today"}
                        </span>
                      </>
                    ),
                  };
                }),
              ]}
            />
            <span className="field__hint">
              With “Any”, the first free doctor picks the patient from the shared queue.
            </span>
          </label>
          <span className="field__error">{err}</span>
        </div>
        <div className="modal__foot">
          <button className="btn btn--secondary" type="button" onClick={done}>
            Cancel
          </button>
          <button className="btn btn--primary" type="submit">
            Book and take payment
          </button>
        </div>
      </form>
    </Modal>
  );
}

/* ------------------------------------------------------------------ */
/* Book consultation (API, §6.3)                                       */
/* ------------------------------------------------------------------ */

export type PickPatient = Pick<PatientRow, "id" | "name" | "phone" | "photo">;

function ApiBookDialog({ patient, done }: { patient: PickPatient | null; done: () => void }) {
  const [picked, setPicked] = useState<PickPatient | null>(patient);
  const [q, setQ] = useState("");
  const search = useDebounced(q.trim(), 250);
  // The patient picker searches on the server: Active patients only, 8 at a time (§6.3).
  const list = usePatients({ q: search, status: "Active", size: 8 }, !patient);
  const doctors = useDoctors();
  // The hospital's active consultation types, in price-list order (§13.3).
  const fees = useFees();
  const types = (fees.data?.consultTypes ?? []).filter((t) => !t.archived);
  const [picked0, setType] = useState("");
  const type = picked0 || types[0]?.id || "";
  const [doctor, setDoctor] = useState("");
  const [err, setErr] = useState("");
  const [invalid, setInvalid] = useState(false);
  const [busy, setBusy] = useState(false);

  async function submit(e: FormEvent) {
    e.preventDefault();
    if (!picked) {
      setErr("Choose a patient.");
      setInvalid(true);
      return;
    }
    if (!type) return setErr("Choose a consultation type.");
    setBusy(true);
    const r = await runApi(() => consultationsService.book(picked.id, type, doctor || null), {
      invalidate: [queryKeys.consultations.all, queryKeys.patients.all, queryKeys.bills.all],
      success: (x) => `Consultation booked for ${x.consultation.patient?.name ?? picked.name}.`,
      onFieldErrors: (f) => setErr(Object.values(f)[0]),
      onError: (er) => setErr(er.message),
    });
    setBusy(false);
    if (!r) return;
    done();
    if (r.bill.totals.balance) setTimeout(() => payBill(r.bill.id), 50);
  }

  return (
    <Modal className="modal modal--md" onClose={done} closeOnBackdrop={false}>
      <form noValidate style={{ display: "contents" }} onSubmit={submit}>
        <ModalHead
          title="Book consultation"
          sub="The patient joins the queue once the bill is paid."
          onClose={done}
        />
        <div className="modal__body form-grid">
          <div className="field">
            <span className="field__label">
              Patient <span className="req">*</span>
            </span>
            <SearchSelect
              items={patient ? [patient] : (list.data?.content ?? [])}
              selectedItem={picked ?? undefined}
              value={picked?.id ?? null}
              itemKey={(p) => p.id}
              text={(p) => `${p.name} ${p.id} ${p.phone}`}
              placeholder="Select a patient"
              searchPlaceholder="Search name, patient ID or phone"
              onSearch={patient ? undefined : setQ}
              loading={list.isFetching}
              render={(p) => <PatientCell person={p} sub={p.phone} />}
              invalid={invalid}
              footer={
                C.can("patients", 2) ? (
                  <button
                    type="button"
                    className="link-cta"
                    style={{ fontSize: "var(--fs-sm)" }}
                    onClick={() => {
                      done();
                      registerDialog();
                    }}
                  >
                    <Icon name="user-plus" className="icon--sm" />
                    Register a new patient
                  </button>
                ) : null
              }
              onChange={(p) => {
                setPicked(p);
                setErr("");
                setInvalid(false);
              }}
            />
            <span className="field__hint">
              Only active patients are listed. A new patient’s registration fee must be paid first.
            </span>
          </div>
          <div className="field">
            <span className="field__label">
              Consultation type <span className="req">*</span>
            </span>
            {fees.isPending ? (
              <p className="text-3" style={{ fontSize: "var(--fs-sm)" }}>
                Loading consultation types…
              </p>
            ) : fees.isError ? (
              <span className="field__error">Couldn’t load the consultation types. Try again.</span>
            ) : null}
            <div className="choice-cards choice-cards--row">
              {types.map((t) => (
                <label key={t.id} className={cx("choice-card", type === t.id && "is-checked")}>
                  <input
                    className="radio"
                    type="radio"
                    name="type"
                    value={t.id}
                    checked={type === t.id}
                    onChange={() => setType(t.id)}
                  />
                  <span>
                    <b>{t.name}</b>
                    <span>{money(t.fee)}</span>
                  </span>
                </label>
              ))}
            </div>
          </div>
          <label className="field">
            <span className="field__label">Doctor</span>
            <Select
              value={doctor}
              onChange={setDoctor}
              options={[
                { value: "", label: "Any available doctor" },
                ...(doctors.data ?? []).map((s) => ({
                  value: s.id,
                  label: (
                    <>
                      {s.name}
                      {s.title ? <span className="text-3"> · {s.title}</span> : null}
                    </>
                  ),
                })),
              ]}
            />
            <span className="field__hint">
              {doctors.data && !doctors.data.length
                ? "No doctors are set up yet, so the booking goes to the shared queue."
                : "With “Any”, the first free doctor picks the patient from the shared queue."}
            </span>
          </label>
          <span className="field__error">{err}</span>
        </div>
        <div className="modal__foot">
          <button className="btn btn--secondary" type="button" onClick={done}>
            Cancel
          </button>
          <button className="btn btn--primary" type="submit" disabled={busy}>
            {busy ? "Booking…" : "Book and take payment"}
          </button>
        </div>
      </form>
    </Modal>
  );
}
