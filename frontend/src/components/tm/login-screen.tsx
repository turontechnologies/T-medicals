"use client";

/**
 * Sign in.
 *
 * - API mode: POST /auth/login (contract §3.1). The role comes from the account;
 *   there is no role switcher. Server messages are shown as they are.
 * - Demo mode: any password works. A staff email signs in as that staff member,
 *   a T-Medical admin email as that admin, anything else as the Super Admin.
 *
 * Author: Adedara Samuel
 */
import Link from "next/link";
import { useRouter } from "next/navigation";
import { type FormEvent, type ReactNode, Suspense, useEffect, useState } from "react";

import { isApiMode } from "@/config/data-source";
import { routes } from "@/config/routes";
import { useLogin } from "@/hooks/queries/use-auth";
import { ApiError } from "@/lib/api/api-error";
import * as C from "@/lib/tm/core";
import { cx } from "@/lib/tm/cx";
import { homeFor } from "@/lib/tm/nav";
import { useAuthStore } from "@/store/auth.store";

import { Icon } from "./icon";
import { toast } from "./overlay";
import { ThemeToggle } from "./theme-toggle";

const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

/** The current year, read at request time (inside <Suspense>) so the rest of the page can be static. */
function ThisYear() {
  return <>{new Date().getFullYear()}</>;
}

export function LoginScreen() {
  const router = useRouter();
  // Demo sign-in (kept here, not imported from the app shell, so the sign-in page stays small).
  const signIn = (kind: "super" | "staff", id: string) => {
    C.signIn(kind, id);
    router.push(homeFor(kind));
    const m = C.me();
    if (m) toast(`Signed in as ${m.name} (${m.role})`);
  };
  const login = useLogin();
  const [email, setEmail] = useState("");
  const [pass, setPass] = useState("");
  const [show, setShow] = useState(false);
  const [err, setErr] = useState("");
  const [bad, setBad] = useState<string[]>([]);

  useEffect(() => {
    document.title = "Sign in · T-Medical";
  }, []);

  // Already signed in (API mode): "/" restores the session and opens the right home screen.
  // The page itself renders on the server, so this only reads the saved token after hydration.
  useEffect(() => {
    if (isApiMode && useAuthStore.getState().accessToken) router.replace("/");
  }, [router]);

  function submit(e: FormEvent) {
    e.preventDefault();
    const em = email.trim().toLowerCase();
    if (!em || !EMAIL.test(em)) {
      setBad(["email"]);
      return setErr("Enter a valid email address.");
    }
    if (!pass) {
      setBad(["password"]);
      return setErr("Enter your password.");
    }
    setErr("");
    setBad([]);
    if (isApiMode) {
      login.mutate(
        { email: em, password: pass },
        {
          onSuccess: (r) => router.replace(homeFor(r.me.kind)),
          onError: (x) => {
            const ae = ApiError.from(x);
            setBad(ae.fieldErrors ? Object.keys(ae.fieldErrors) : []);
            setErr(ae.fieldErrors ? Object.values(ae.fieldErrors)[0] : ae.message);
          },
        },
      );
      return;
    }
    const S = C.getState();
    const sa = S.superAdmins.find((x) => x.email.toLowerCase() === em);
    const st = S.staff.find((x) => x.email.toLowerCase() === em && x.status === "Active");
    signIn(st ? "staff" : "super", st ? st.id : sa ? sa.id : "SA-001");
  }

  return (
    <AuthLayout>
      <div className="auth-card auth-card--wide">
        <div className="auth-card__head" style={{ marginBottom: 20 }}>
          <h2 className="auth-card__title">Sign in</h2>
          <p className="auth-card__sub">Welcome to T-Medical</p>
        </div>
        <form noValidate className="form-grid" style={{ gap: 14 }} onSubmit={submit}>
          <label className="field">
            <span className="field__label">Email</span>
            <input
              className={cx("input", bad.includes("email") && "is-invalid")}
              type="email"
              placeholder="you@hospital.ng"
              autoComplete="username"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
            />
          </label>
          <label className="field">
            <span
              className="field__label"
              style={{ display: "flex", justifyContent: "space-between" }}
            >
              Password
              {isApiMode ? (
                <Link
                  className="link-cta"
                  href={routes.auth.forgotPassword}
                  style={{ fontSize: "var(--fs-sm)" }}
                >
                  Forgot password?
                </Link>
              ) : null}
            </span>
            <PasswordInput
              value={pass}
              onChange={setPass}
              show={show}
              setShow={setShow}
              invalid={bad.includes("password")}
              autoComplete="current-password"
              placeholder="Enter your password"
            />
          </label>
          <span className="field__error" role="alert">
            {err}
          </span>
          <button
            className="btn btn--primary btn--lg btn--block"
            type="submit"
            disabled={login.isPending}
          >
            {login.isPending ? "Signing in…" : "Sign in"}
          </button>
        </form>
      </div>
      {isApiMode ? null : (
        <p className="auth__note">
          Preview: any email and password signs you in. Switch roles from your name at the bottom of
          the menu.
        </p>
      )}
    </AuthLayout>
  );
}

/** Password input with a show/hide toggle (shared by sign-in, invite and reset). */
export function PasswordInput({
  value,
  onChange,
  show,
  setShow,
  invalid,
  autoComplete,
  placeholder,
}: {
  value: string;
  onChange: (v: string) => void;
  show: boolean;
  setShow: (fn: (v: boolean) => boolean) => void;
  invalid?: boolean;
  autoComplete: string;
  placeholder: string;
}) {
  return (
    <div className="input-icon">
      <input
        className={cx("input", invalid && "is-invalid")}
        type={show ? "text" : "password"}
        placeholder={placeholder}
        style={{ paddingLeft: 14 }}
        autoComplete={autoComplete}
        value={value}
        onChange={(e) => onChange(e.target.value)}
      />
      <button
        className="input-icon__end"
        type="button"
        aria-label={show ? "Hide password" : "Show password"}
        onClick={() => setShow((v) => !v)}
      >
        <Icon name={show ? "eye-off" : "eye"} />
      </button>
    </div>
  );
}

/** The two-column auth frame from the design: brand pitch on the left, the card on the right. */
export function AuthLayout({ children }: { children: ReactNode }) {
  return (
    <div className="auth">
      <section className="auth__brand">
        <span className="auth__logo" aria-label="T-Medical">
          <span
            className="sidebar__logo tm-logo"
            style={{
              width: 46,
              height: 46,
              borderRadius: 14,
              display: "grid",
              placeItems: "center",
            }}
          >
            <Icon name="activity" />
          </span>
          <span>
            <b>T</b>-Medical
          </span>
        </span>
        <div className="auth__pitch">
          <div className="auth__eyebrow">T-MEDICAL PLATFORM</div>
          <h1 className="auth__headline">
            One system for patients, clinicians and payments, across every hospital
          </h1>
          <p className="auth__lede">
            Registration, consultations, pharmacy, laboratory and billing, with each step unlocked
            only when it’s paid for.
          </p>
          <ul className="auth__features">
            <li>
              <span className="chip-icon">
                <Icon name="hospital" />
              </span>
              <div>
                <b>Every hospital in its own space</b>
                <span>Staff only ever see their own hospital’s records.</span>
              </div>
            </li>
            <li>
              <span className="chip-icon">
                <Icon name="shield" />
              </span>
              <div>
                <b>Role-based access</b>
                <span>Each role sees only the modules it needs.</span>
              </div>
            </li>
            <li>
              <span className="chip-icon">
                <Icon name="file-text" />
              </span>
              <div>
                <b>A full audit trail</b>
                <span>Every clinical and financial change has a name and time.</span>
              </div>
            </li>
          </ul>
        </div>
        <p className="auth__legal">
          ©{" "}
          <Suspense fallback={null}>
            <ThisYear />
          </Suspense>{" "}
          T-Medical. All rights reserved.
        </p>
      </section>
      <section className="auth__main">
        <div className="auth__theme">
          <ThemeToggle />
        </div>
        <div className="auth__panel">{children}</div>
      </section>
    </div>
  );
}
