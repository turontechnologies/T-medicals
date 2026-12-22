"use client";

/**
 * Boots the data layer in the browser and renders children once it is ready.
 *
 * - Demo mode: loads (or seeds) the demo store from sessionStorage.
 * - API mode: starts an empty store, then, if there is a token, loads the signed-in
 *   profile from GET /auth/me and hands it to the core (`setRemoteMe`). With no token,
 *   children render signed out and the app shell sends the visitor to /login.
 *
 * Nothing renders on the server: the gate shows the splash until the client hydrates.
 *
 * Author: Adedara Samuel
 */
import { useQueryClient } from "@tanstack/react-query";
import { type ReactNode, useEffect, useSyncExternalStore } from "react";

import { isApiMode } from "@/config/data-source";
import { toMe, useMeQuery } from "@/hooks/queries/use-auth";
import { ApiError, errorText } from "@/lib/api/api-error";
import { onSessionEnded } from "@/lib/api/client";
import * as C from "@/lib/tm/core";
import { seed } from "@/lib/tm/seed";
import { useTM } from "@/lib/tm/use-tm";
import { useAuthStore } from "@/store/auth.store";

import { AppSplash } from "./loading";

const noop = () => () => {};

/** true on the client after hydration, false on the server. */
export function useHydrated() {
  return useSyncExternalStore(
    noop,
    () => true,
    () => false,
  );
}

export function StoreGate({ children }: { children: ReactNode }) {
  const hydrated = useHydrated();
  useTM();
  if (!hydrated) return <AppSplash />;
  if (isApiMode) return <ApiSession>{children}</ApiSession>;
  if (!C.isReady()) C.init(seed); // idempotent; seeds once per browser tab
  return <>{children}</>;
}

function ApiSession({ children }: { children: ReactNode }) {
  C.initEmpty();
  const qc = useQueryClient();
  const token = useAuthStore((s) => s.accessToken);
  const me = useMeQuery();

  // Mirror the profile into the core so menus and permission gates use the server's role.
  useEffect(() => {
    C.setRemoteMe(token && me.data ? toMe(me.data) : null);
  }, [token, me.data]);

  // A failed refresh ends the session everywhere.
  useEffect(
    () =>
      onSessionEnded(() => {
        C.setRemoteMe(null);
        qc.clear();
      }),
    [qc],
  );

  // The token was refused (expired session, disabled account): sign out locally.
  const refused = me.error instanceof ApiError && (me.error.isUnauthorized || me.error.isForbidden);
  useEffect(() => {
    if (refused) useAuthStore.getState().clear();
  }, [refused]);

  if (token && !C.me()) {
    if (me.isError && !refused) return <Unreachable message={errorText(me.error)} retry={() => me.refetch()} />;
    return <AppSplash />;
  }
  return <>{children}</>;
}

/** The API couldn't be reached while restoring the session. */
function Unreachable({ message, retry }: { message: string; retry: () => void }) {
  return (
    <div className="tm-splash" role="alert">
      <div className="card" style={{ maxWidth: 420, padding: 28, textAlign: "center" }}>
        <h2 style={{ fontSize: "var(--fs-lg)", fontWeight: 700 }}>We couldn’t load your workspace</h2>
        <p className="text-2" style={{ margin: "8px 0 18px" }}>
          {message}
        </p>
        <button className="btn btn--primary" type="button" onClick={retry}>
          Try again
        </button>
      </div>
    </div>
  );
}
