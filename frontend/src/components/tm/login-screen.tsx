"use client";

/**
 * Sign in. In this preview any email and password work: an Active staff email
 * signs in as that staff member, a T-Medical admin email as that admin, and
 * anything else opens the Super Admin view. Replace with POST /auth/login when
 * the backend is ready (see docs/api-contract.md).
 *
 * Author: Adedara Samuel
 */
import { type FormEvent, useEffect, useState } from "react";

import * as C from "@/lib/tm/core";
import { cx } from "@/lib/tm/cx";

import { useSignIn } from "./app-shell";
import { Icon } from "./icon";
import { ThemeToggle } from "./theme-toggle";

const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

export function LoginScreen() {
  const signIn = useSignIn();
  const [email, setEmail] = useState("");
  const [pass, setPass] = useState("");
  const [show, setShow] = useState(false);
  const [err, setErr] = useState("");

  useEffect(() => {
    document.title = "Sign in · T-Medical";
  }, []);

  function submit(e: FormEvent) {
    e.preventDefault();
    const em = email.trim().toLowerCase();
    if (!em || !EMAIL.test(em)) return setErr("Enter a valid email address.");
    if (!pass) return setErr("Enter your password.");
    setErr("");
    const S = C.getState();
    const sa = S.superAdmins.find((x) => x.email.toLowerCase() === em);
    const st = S.staff.find((x) => x.email.toLowerCase() === em && x.status === "Active");
    signIn(st ? "staff" : "super", st ? st.id : sa ? sa.id : "SA-001");
  }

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
        <p className="auth__legal">© {new Date().getFullYear()} T-Medical. All rights reserved.</p>
      </section>
      <section className="auth__main">
        <div className="auth__theme">
          <ThemeToggle />
        </div>
        <div className="auth__panel">
          <div className="auth-card auth-card--wide">
            <div className="auth-card__head" style={{ marginBottom: 20 }}>
              <h2 className="auth-card__title">Sign in</h2>
              <p className="auth-card__sub">Welcome to T-Medical</p>
            </div>
            <form noValidate className="form-grid" style={{ gap: 14 }} onSubmit={submit}>
              <label className="field">
                <span className="field__label">Email</span>
                <input
                  className="input"
                  type="email"
                  placeholder="you@hospital.ng"
                  autoComplete="username"
                  value={email}
                  onChange={(e) => setEmail(e.target.value)}
                />
              </label>
              <label className="field">
                <span className="field__label">Password</span>
                <div className="input-icon">
                  <input
                    className="input"
                    type={show ? "text" : "password"}
                    placeholder="Enter your password"
                    style={{ paddingLeft: 14 }}
                    autoComplete="current-password"
                    value={pass}
                    onChange={(e) => setPass(e.target.value)}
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
              </label>
              <span className={cx("field__error")}>{err}</span>
              <button className="btn btn--primary btn--lg btn--block" type="submit">
                Sign in
              </button>
            </form>
          </div>
          <p className="auth__note">
            Preview: any email and password signs you in. Switch roles from your name at the bottom
            of the menu.
          </p>
        </div>
      </section>
    </div>
  );
}
