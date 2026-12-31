"use client";

/**
 * The signed-in frame: sidebar (role-based menu, account switcher) and topbar
 * (notifications, theme, profile). Every screen under app/(app) renders inside it.
 *
 * Also enforces the two areas of the app:
 *   - no session          -> /login
 *   - T-Medical admins    -> /admin/**   (plus /notifications)
 *   - hospital staff      -> everything else
 *
 * Author: Adedara Samuel
 */
import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { Fragment, type ReactNode, useEffect, useRef, useState } from "react";

import { isApiMode, isDemoMode, screenAvailable } from "@/config/data-source";
import { routes } from "@/config/routes";
import { ApiNotes } from "@/components/screens/notifications-api";
import { useLogout } from "@/hooks/queries/use-auth";
import {
  useConsultationCounts,
  useLabCounts,
  usePharmacyCounts,
} from "@/hooks/queries/use-clinical";
import * as C from "@/lib/tm/core";
import { cx } from "@/lib/tm/cx";
import { ago } from "@/lib/tm/format";
import { setNavigator } from "@/lib/tm/go";
import { DEMO, activeNav, homeFor, isAdminPath, isSharedPath, navItems } from "@/lib/tm/nav";
import { useTM } from "@/lib/tm/use-tm";

import { Avatar, Icon } from "./icon";
import { AppSplash } from "./loading";
import { toast } from "./overlay";
import { ThemeToggle } from "./theme-toggle";
import { useOutside } from "./use-outside";

/** Signs in as someone and lands on their home screen. Used by login and the role switcher. */
export function useSignIn() {
  const router = useRouter();
  return (kind: "super" | "staff", id: string) => {
    C.signIn(kind, id);
    router.push(homeFor(kind));
    const m = C.me();
    if (m) toast(`Signed in as ${m.name} (${m.role})`);
  };
}

export function AppShell({ children }: { children: ReactNode }) {
  useTM();
  const path = usePathname();
  const router = useRouter();
  const m = C.me();

  const wrongArea = !!m && !isSharedPath(path) && (m.kind === "super") !== isAdminPath(path);

  useEffect(() => setNavigator(router.push), [router]);

  useEffect(() => {
    if (!m) router.replace(routes.auth.login);
    else if (wrongArea) router.replace(homeFor(m.kind));
  }, [m, wrongArea, router]);

  // The mobile sidebar is open only for the path it was opened on,
  // so navigating anywhere closes it without an effect.
  const [sidebarAt, setSidebarAt] = useState<string | null>(null);
  const sidebarOpen = sidebarAt === path;

  useEffect(() => {
    if (!sidebarOpen) return;
    const onKey = (e: KeyboardEvent) => e.key === "Escape" && setSidebarAt(null);
    document.addEventListener("keydown", onKey);
    return () => document.removeEventListener("keydown", onKey);
  }, [sidebarOpen]);

  if (!m || wrongArea) return <AppSplash />;

  return (
    <div className={cx("app", sidebarOpen && "sidebar-open")}>
      <Sidebar path={path} />
      <div className="sidebar-scrim" onClick={() => setSidebarAt(null)} />
      <div className="main">
        <header className="topbar">
          <button
            className="icon-btn topbar__menu"
            type="button"
            aria-controls="tm-sidebar"
            aria-expanded={sidebarOpen}
            aria-label="Open menu"
            onClick={() => setSidebarAt(sidebarOpen ? null : path)}
          >
            <Icon name="menu" />
          </button>
          <div className="topbar__spacer" />
          <div className="topbar__actions">
            {isApiMode ? <ApiNotes /> : <Notes />}
            <ThemeToggle />
            <ProfileMenu />
          </div>
        </header>
        <main className="page" id="tm-main">
          {children}
        </main>
      </div>
    </div>
  );
}

/* ------------------------------------------------------------------ */
/* Sidebar                                                             */
/* ------------------------------------------------------------------ */

function Sidebar({ path }: { path: string }) {
  const m = C.me()!;
  // API mode: the Consultation and Pharmacy badges come from the counts endpoints.
  const staff = isApiMode && m.kind === "staff";
  const queue = useConsultationCounts(undefined, staff && C.can("consultation")).data?.queue;
  const ready = usePharmacyCounts(staff && C.can("pharmacy")).data?.ready;
  const lab = useLabCounts(staff && C.can("laboratory")).data;
  const items = navItems({
    queue,
    pharmacy: ready,
    lab: lab ? lab.readyToStart + lab.processing : undefined,
  });
  const active = activeNav(path);
  const org =
    m.kind === "super"
      ? { name: "T-Medical", type: "Platform admin" }
      : m.hospital
        ? { name: m.hospital.name, type: m.role }
        : { name: C.hospital().name, type: C.hospital().city };
  const isActive = (it: (typeof items)[number]) =>
    it.id === active || (it.children ?? []).some((c) => c.id === active);

  return (
    <aside className="sidebar" id="tm-sidebar" aria-label="Main navigation">
      <div className="sidebar__brand">
        <span className="sidebar__logo tm-logo">
          {m.kind === "super" ? (
            <Icon name="activity" />
          ) : (
            org.name
              .split(" ")
              .map((w) => w[0])
              .slice(0, 2)
              .join("")
          )}
        </span>
        <div className="sidebar__org">
          <div className="sidebar__org-name">{org.name}</div>
          <div className="sidebar__org-type">{org.type}</div>
        </div>
      </div>
      <div className="sidebar__label">Menu</div>
      <nav className="nav">
        {items.map((it) => {
          const on = isActive(it);
          return (
            <Fragment key={it.id}>
              <Link
                className={cx(
                  "nav__item",
                  on && !it.children && "is-active",
                  on && it.children && "is-open",
                )}
                href={it.href}
                aria-current={on ? "page" : undefined}
              >
                {it.icon ? <Icon name={it.icon} /> : null}
                <span>{it.label}</span>
                {it.badge ? <span className="nav__badge">{it.badge}</span> : null}
                {it.children ? (
                  <span className="nav__chev">
                    <Icon name="chevron-down" className="icon--sm" />
                  </span>
                ) : null}
              </Link>
              {it.children && on ? (
                <div className="nav__sub">
                  {it.children.map((c) => (
                    <Link
                      key={c.id + c.label}
                      className={cx("nav__subitem", c.id === active && "is-active")}
                      href={c.href}
                    >
                      {c.label}
                      {c.badge ? <span className="nav__badge">{c.badge}</span> : null}
                    </Link>
                  ))}
                </div>
              ) : null}
            </Fragment>
          );
        })}
      </nav>
      <AccountMenu />
    </aside>
  );
}

/** Signs out (API: ends the server session too) and returns to /login. */
function useSignOut() {
  const router = useRouter();
  const logout = useLogout();
  return async () => {
    if (isApiMode) await logout();
    else C.signOut();
    router.replace(routes.auth.login);
  };
}

/**
 * Log out, under the user's name at the bottom of the sidebar. The demo build also offers
 * "Switch role (preview)"; with the API, the role comes only from the account you sign in with.
 */
function AccountMenu() {
  const m = C.me()!;
  const signOut = useSignOut();
  const signIn = useSignIn();
  const [open, setOpen] = useState(false);
  const wrap = useRef<HTMLDivElement>(null);
  useOutside([wrap], open, () => setOpen(false));
  const state = C.getState();

  return (
    <div className="sidebar__footer" ref={wrap}>
      <button
        className="user-card"
        type="button"
        aria-haspopup="menu"
        aria-expanded={open}
        onClick={() => setOpen((v) => !v)}
      >
        <Avatar person={m} />
        <div className="user-card__meta">
          <div className="user-card__name">{m.name}</div>
          <div className="user-card__role">{m.role}</div>
        </div>
        <span className="user-card__chev">
          <Icon name="chevron-down" className="icon--sm" />
        </span>
      </button>
      <div className="acct-menu" role="menu" hidden={!open}>
        {isDemoMode ? <div className="acct-menu__label">Switch role (preview)</div> : null}
        {(isDemoMode ? DEMO : []).map(([kind, id, role, , icon]) => {
          const cur = m.id === id;
          const person =
            kind === "super" ? state.superAdmins.find((x) => x.id === id) : C.staffMember(id);
          return (
            <button
              key={id}
              className={cx("acct-menu__item", cur && "is-current")}
              type="button"
              role="menuitem"
              onClick={() => {
                setOpen(false);
                signIn(kind, id);
              }}
            >
              <span className="chip-icon">
                <Icon name={icon} />
              </span>
              <span>
                <b>{role}</b>
                <small>{person ? person.name : ""}</small>
              </span>
              {cur ? (
                <span className="acct-menu__check">
                  <Icon name="check" className="icon--sm" />
                </span>
              ) : null}
            </button>
          );
        })}
        {isDemoMode ? <hr /> : null}
        <button
          className="acct-menu__item acct-menu__item--danger"
          type="button"
          role="menuitem"
          onClick={() => {
            setOpen(false);
            void signOut();
          }}
        >
          <Icon name="logout" className="icon--sm" />
          Log out
        </button>
      </div>
    </div>
  );
}

/* ------------------------------------------------------------------ */
/* Topbar: notifications and profile                                   */
/* ------------------------------------------------------------------ */

function Notes() {
  const [open, setOpen] = useState(false);
  const btn = useRef<HTMLButtonElement>(null);
  const box = useRef<HTMLDivElement>(null);
  useOutside([btn, box], open, () => setOpen(false));

  const all = C.myNotifications();
  const unread = all.filter((n) => !n.read).length;
  const list = all.slice(0, 30);

  return (
    <>
      <button
        ref={btn}
        className="icon-btn"
        type="button"
        aria-haspopup="true"
        aria-expanded={open}
        aria-label={unread ? `Notifications, ${unread} unread` : "Notifications"}
        onClick={() => setOpen((v) => !v)}
      >
        <Icon name="bell" />
        <span className="icon-btn__dot" hidden={!unread} />
      </button>
      <div className="notes" ref={box} hidden={!open}>
        {open ? (
          <>
            <div className="notes__head">
              <b>Notifications</b>
              {list.some((n) => !n.read) ? (
                <button
                  className="link-cta"
                  type="button"
                  style={{ fontSize: "var(--fs-sm)" }}
                  onClick={() => C.markRead()}
                >
                  Mark all read
                </button>
              ) : null}
            </div>
            {list.length ? (
              <div className="notes__list">
                {list.map((n) => (
                  <Link
                    key={n.id}
                    className={cx("note", !n.read && "is-unread")}
                    href={n.link || routes.notifications}
                    onClick={() => {
                      C.markRead(n.id);
                      setOpen(false);
                    }}
                  >
                    <span className="note__dot" />
                    <span>
                      <span className="note__text">{n.text}</span>
                      <span className="note__meta">
                        {ago(n.at)}
                        {n.email ? " · also emailed" : ""}
                      </span>
                    </span>
                  </Link>
                ))}
              </div>
            ) : (
              <p className="text-2" style={{ padding: 16 }}>
                You’re all caught up.
              </p>
            )}
            <Link
              className="notes__foot"
              href={routes.notifications}
              onClick={() => setOpen(false)}
            >
              View all notifications <Icon name="arrow-right" className="icon--sm" />
            </Link>
          </>
        ) : null}
      </div>
    </>
  );
}

function ProfileMenu() {
  const m = C.me()!;
  const router = useRouter();
  const signOut = useSignOut();
  // On the API, GET /staff/{id} needs staff ≥ 1, even for your own record (§11.2).
  const canOpenProfile =
    m.kind === "staff" && screenAvailable("staffProfile") && (!isApiMode || C.can("staff"));
  const [open, setOpen] = useState(false);
  const btn = useRef<HTMLButtonElement>(null);
  const menu = useRef<HTMLDivElement>(null);
  useOutside([btn, menu], open, () => setOpen(false));

  return (
    <>
      <button
        ref={btn}
        className="profile"
        type="button"
        aria-haspopup="menu"
        aria-expanded={open}
        onClick={() => setOpen((v) => !v)}
      >
        <Avatar person={m} />
        <span className="profile__text">
          <div className="profile__name">{m.name}</div>
          <div className="profile__role">{m.role}</div>
        </span>
        <Icon name="chevron-down" className="icon--sm text-3" />
      </button>
      <div className="profile-menu" ref={menu} role="menu" hidden={!open}>
        {canOpenProfile ? (
          <button
            className="menu__item"
            role="menuitem"
            type="button"
            onClick={() => {
              setOpen(false);
              router.push(routes.staffMember(m.id));
            }}
          >
            <Icon name="user" className="icon--sm" />
            My profile
          </button>
        ) : null}
        <button
          className="menu__item"
          role="menuitem"
          type="button"
          onClick={() => {
            setOpen(false);
            void signOut();
          }}
        >
          <Icon name="logout" className="icon--sm" />
          Sign out
        </button>
      </div>
    </>
  );
}
