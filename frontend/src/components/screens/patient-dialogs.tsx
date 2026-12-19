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
import { openPay } from "@/components/tm/payment";
import { SearchSelect } from "@/components/tm/search-select";
import { routes } from "@/config/routes";
import * as C from "@/lib/tm/core";
import { cx } from "@/lib/tm/cx";
import { money } from "@/lib/tm/format";
import { go } from "@/lib/tm/go";
import { act } from "@/lib/tm/use-tm";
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

function RegisterDialog({ ep, done }: { ep: Patient | null; done: () => void }) {
  const f = C.fees();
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
      const dup = C.byHosp(C.getState().patients).find(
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
                : `Registration completes once the ${money(f.registration)} fee is paid.`}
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
              <button className="btn btn--primary" type="submit">
                {ep ? "Save changes" : `Register and take ${money(f.registration)}`}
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

export function bookDialog(patientId: string | null = null) {
  return openDialog((done) => <BookDialog patientId={patientId} done={() => done(undefined)} />);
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
