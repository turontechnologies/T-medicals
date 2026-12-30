"use client";

/**
 * Role permissions checklist and the create/edit role dialog.
 *
 * Each area has ordered permissions; ticking one also ticks the ones before
 * it, unticking one also unticks the ones after it. Stored as a level number
 * per area (0 = no access ... 3 = full), which is exactly what the backend
 * stores per role (see docs/domain-model.md, "Roles and permissions").
 *
 * Author: Adedara Samuel
 */
import { type FormEvent, useState } from "react";

import { Modal, ModalHead, openDialog } from "./overlay";

export interface PermArea {
  key: string;
  label: string;
  levels: string[];
  checks?: string[];
}

export function PermChecklist({
  areas,
  perms,
  onChange,
  readOnly = false,
  fixed = [],
}: {
  areas: PermArea[];
  perms: Record<string, number | undefined>;
  onChange?: (next: Record<string, number>) => void;
  readOnly?: boolean;
  fixed?: [string, string][];
}) {
  const set = (area: string, lvl: number, checked: boolean) => {
    const next = Object.fromEntries(areas.map((a) => [a.key, perms[a.key] || 0])) as Record<
      string,
      number
    >;
    next[area] = checked ? Math.max(next[area], lvl) : lvl - 1;
    onChange?.(next);
  };
  return (
    <div className="perm-checklist">
      {fixed.map(([label, text]) => (
        <div className="perm-group" key={label}>
          <h5 className="perm-group__title">{label}</h5>
          <label className="check perm-check is-fixed">
            <input type="checkbox" className="checkbox" checked disabled readOnly />
            {text}
          </label>
        </div>
      ))}
      {areas.map((a) => (
        <div className="perm-group" key={a.key}>
          <h5 className="perm-group__title">{a.label}</h5>
          {(a.checks || a.levels.slice(1)).map((t, i) => (
            <label className="check perm-check" key={t}>
              <input
                type="checkbox"
                className="checkbox"
                checked={(perms[a.key] || 0) > i}
                disabled={readOnly}
                onChange={(e) => set(a.key, i + 1, e.target.checked)}
              />
              {t}
            </label>
          ))}
        </div>
      ))}
    </div>
  );
}

export interface RoleDraft {
  name: string;
  description: string;
  perms: Record<string, number>;
}

/** Create or edit a role in a modal: name, description and the permissions checklist. */
export function roleDialog(o: {
  title: string;
  sub?: string;
  areas: PermArea[];
  role?: { name: string; description?: string; perms: Record<string, number | undefined> } | null;
  fixed?: [string, string][];
  /** Throw (or reject) to show the error in the dialog; a promise keeps it open while saving. */
  onSave: (draft: RoleDraft) => void | Promise<void>;
}) {
  return openDialog<void>((done) => <RoleDialog o={o} done={done} />);
}

function RoleDialog({ o, done }: { o: Parameters<typeof roleDialog>[0]; done: () => void }) {
  const [name, setName] = useState(o.role?.name ?? "");
  const [description, setDescription] = useState(o.role?.description ?? "");
  const [perms, setPerms] = useState<Record<string, number>>(
    Object.fromEntries(o.areas.map((a) => [a.key, o.role?.perms[a.key] || 0])),
  );
  const [err, setErr] = useState("");
  const [nameErr, setNameErr] = useState(false);
  const [busy, setBusy] = useState(false);
  const submit = async (e: FormEvent) => {
    e.preventDefault();
    if (busy) return;
    setNameErr(!name.trim());
    if (!name.trim()) return setErr("Give the role a name.");
    if (!Object.values(perms).some(Boolean)) return setErr("Choose at least one permission.");
    setBusy(true);
    try {
      await o.onSave({ name: name.trim(), description: description.trim(), perms });
    } catch (er) {
      setBusy(false);
      return setErr((er as Error).message);
    }
    done();
  };
  return (
    <Modal className="modal modal--lg" onClose={done} closeOnBackdrop={false}>
      <form noValidate style={{ display: "contents" }} onSubmit={submit}>
        <ModalHead title={o.title} sub={o.sub} onClose={done} />
        <div className="modal__body form-grid">
          <label className="field">
            <span className="field__label">
              Role name <span className="req">*</span>
            </span>
            <input
              className={nameErr ? "input is-invalid" : "input"}
              required
              placeholder="Enter name"
              value={name}
              autoFocus
              onChange={(e) => setName(e.target.value)}
            />
          </label>
          <label className="field">
            <span className="field__label">Description</span>
            <input
              className="input"
              placeholder="What this role is for, e.g. Looks after a set of hospitals"
              value={description}
              onChange={(e) => setDescription(e.target.value)}
            />
          </label>
          <div className="field">
            <span className="field__label">
              Permissions <span className="req">*</span>
            </span>
            <span className="field__hint">
              Ticking a permission also ticks the ones above it in the same group.
            </span>
            <PermChecklist areas={o.areas} perms={perms} onChange={setPerms} fixed={o.fixed} />
          </div>
          <span className="field__error">{err}</span>
        </div>
        <div className="modal__foot">
          <button className="btn btn--secondary" type="button" onClick={done}>
            Cancel
          </button>
          <button className="btn btn--primary" type="submit" disabled={busy}>
            {busy ? "Saving…" : o.role ? "Save role" : "Create role"}
          </button>
        </div>
      </form>
    </Modal>
  );
}
