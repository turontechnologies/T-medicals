"use client";

/**
 * Public account screens (contract §3.5–3.7):
 * - /accept-invite?token=…   set a password for an invited account
 * - /reset-password?token=…  choose a new password from a reset link
 * - /forgot-password         ask for a reset link
 *
 * Author: Adedara Samuel
 */
import Link from "next/link";
import { type FormEvent, useEffect, useState } from "react";

import { routes } from "@/config/routes";
import { ApiError } from "@/lib/api/api-error";
import { authService } from "@/services/auth.service";

import { AuthLayout, PasswordInput } from "./login-screen";

const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

function Card({ title, sub, children }: { title: string; sub: string; children: React.ReactNode }) {
  return (
    <div className="auth-card auth-card--wide">
      <div className="auth-card__head" style={{ marginBottom: 20 }}>
        <h2 className="auth-card__title">{title}</h2>
        <p className="auth-card__sub">{sub}</p>
      </div>
      {children}
    </div>
  );
}

function BackToSignIn() {
  return (
    <Link className="btn btn--primary btn--lg btn--block" href={routes.auth.login}>
      Go to sign in
    </Link>
  );
}

/** Choose a password, for an invitation or a reset link. */
export function SetPasswordScreen({ kind, token }: { kind: "invite" | "reset"; token: string }) {
  const invite = kind === "invite";
  const [pass, setPass] = useState("");
  const [again, setAgain] = useState("");
  const [show, setShow] = useState(false);
  const [err, setErr] = useState("");
  const [busy, setBusy] = useState(false);
  const [done, setDone] = useState(false);

  useEffect(() => {
    document.title = `${invite ? "Set up your account" : "Reset your password"} · T-Medical`;
  }, [invite]);

  async function submit(e: FormEvent) {
    e.preventDefault();
    if (pass.length < 8) return setErr("Use at least 8 characters.");
    if (pass !== again) return setErr("The two passwords don’t match.");
    setErr("");
    setBusy(true);
    try {
      await (invite
        ? authService.acceptInvite(token, pass)
        : authService.resetPassword(token, pass));
      setDone(true);
    } catch (x) {
      const ae = ApiError.from(x);
      setErr(ae.fieldErrors ? Object.values(ae.fieldErrors)[0] : ae.message);
    } finally {
      setBusy(false);
    }
  }

  if (!token)
    return (
      <AuthLayout>
        <Card
          title="This link is incomplete"
          sub="Open the link from your email again, or ask for a new one."
        >
          <Link className="btn btn--primary btn--lg btn--block" href={routes.auth.forgotPassword}>
            Send me a new link
          </Link>
        </Card>
      </AuthLayout>
    );

  if (done)
    return (
      <AuthLayout>
        <Card
          title={invite ? "Your account is ready" : "Password changed"}
          sub="Sign in with your email and the password you just chose."
        >
          <BackToSignIn />
        </Card>
      </AuthLayout>
    );

  return (
    <AuthLayout>
      <Card
        title={invite ? "Set up your account" : "Choose a new password"}
        sub={invite ? "Choose a password to start using T-Medical." : "Use at least 8 characters."}
      >
        <form noValidate className="form-grid" style={{ gap: 14 }} onSubmit={submit}>
          <label className="field">
            <span className="field__label">New password</span>
            <PasswordInput
              value={pass}
              onChange={setPass}
              show={show}
              setShow={setShow}
              autoComplete="new-password"
              placeholder="At least 8 characters"
            />
          </label>
          <label className="field">
            <span className="field__label">Type it again</span>
            <PasswordInput
              value={again}
              onChange={setAgain}
              show={show}
              setShow={setShow}
              autoComplete="new-password"
              placeholder="Repeat the password"
            />
          </label>
          <span className="field__error" role="alert">
            {err}
          </span>
          <button className="btn btn--primary btn--lg btn--block" type="submit" disabled={busy}>
            {busy ? "Saving…" : invite ? "Create my account" : "Change password"}
          </button>
        </form>
      </Card>
    </AuthLayout>
  );
}

export function ForgotPasswordScreen() {
  const [email, setEmail] = useState("");
  const [err, setErr] = useState("");
  const [busy, setBusy] = useState(false);
  const [sent, setSent] = useState(false);

  useEffect(() => {
    document.title = "Forgot password · T-Medical";
  }, []);

  async function submit(e: FormEvent) {
    e.preventDefault();
    const em = email.trim().toLowerCase();
    if (!EMAIL.test(em)) return setErr("Enter a valid email address.");
    setErr("");
    setBusy(true);
    try {
      await authService.forgotPassword(em);
      setSent(true);
    } catch (x) {
      setErr(ApiError.from(x).message);
    } finally {
      setBusy(false);
    }
  }

  return (
    <AuthLayout>
      {sent ? (
        <Card title="Check your email" sub="If that email has an account, we’ve sent a link.">
          <BackToSignIn />
        </Card>
      ) : (
        <Card title="Forgot your password?" sub="We’ll email you a link to choose a new one.">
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
            <span className="field__error" role="alert">
              {err}
            </span>
            <button className="btn btn--primary btn--lg btn--block" type="submit" disabled={busy}>
              {busy ? "Sending…" : "Send the link"}
            </button>
            <Link className="link-cta" href={routes.auth.login} style={{ justifySelf: "center" }}>
              Back to sign in
            </Link>
          </form>
        </Card>
      )}
    </AuthLayout>
  );
}
