"use client";

/**
 * Wraps every screen: sets the tab title ("Patients · T-Medical") and shows the
 * design's "You don't have access to this" card when the role lacks the
 * module permission. The backend MUST enforce the same rule; this is only UX.
 *
 * Author: Adedara Samuel
 */
import Link from "next/link";
import { type ReactNode, useEffect } from "react";

import { moduleAvailable } from "@/config/data-source";
import { routes } from "@/config/routes";
import * as C from "@/lib/tm/core";
import type { ModuleKey } from "@/types/domain";

import { EmptyState } from "./icon";

export function Screen({
  title,
  perm,
  children,
}: {
  title: string;
  /** [module, minimum level], e.g. ["finance", 2] */
  perm?: [ModuleKey, number?];
  children: ReactNode;
}) {
  useEffect(() => {
    document.title = `${title} · T-Medical`;
  }, [title]);

  const m = C.me();
  if (!m) return null;
  if (perm && !moduleAvailable(perm[0])) return <ComingSoon title={title} />;
  if (perm && !C.can(perm[0], perm[1] ?? 1)) {
    return (
      <div className="card">
        <EmptyState
          icon="lock"
          title="You don’t have access to this"
          action={
            <Link className="btn btn--primary" href={routes.dashboard}>
              Back to dashboard
            </Link>
          }
        >
          Your role ({m.role}) can’t open {title}. Ask your hospital admin if you need it.
        </EmptyState>
      </div>
    );
  }
  return <>{children}</>;
}

/**
 * Shown for a module or screen the backend hasn't built yet (API mode). The menu hides these,
 * so people only land here from an old link or bookmark.
 */
export function ComingSoon({ title }: { title: string }) {
  const m = C.me();
  return (
    <div className="card">
      <EmptyState
        icon="clock"
        title={`${title} is coming soon`}
        action={
          <Link className="btn btn--primary" href={m?.kind === "super" ? routes.admin.dashboard : routes.dashboard}>
            Back to dashboard
          </Link>
        }
      >
        This part of T-Medical isn’t available on your workspace yet. It will appear in the menu as soon as it is.
      </EmptyState>
    </div>
  );
}

/** Shown when a record id in the URL does not exist (or belongs to another hospital). */
export function NotFound({ what, back }: { what: string; back: string }) {
  return (
    <div className="card">
      <EmptyState
        icon="search"
        title={`${what} not found`}
        action={
          <Link className="btn btn--primary" href={back}>
            Go back
          </Link>
        }
      >
        It may have been removed, or it belongs to another hospital.
      </EmptyState>
    </div>
  );
}
