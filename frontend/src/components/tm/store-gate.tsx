"use client";

/**
 * Boots the demo store in the browser and renders children once it is ready.
 * The demo data lives in sessionStorage, so nothing renders on the server:
 * the gate shows nothing until the client has hydrated.
 *
 * Author: Adedara Samuel
 */
import { type ReactNode, useSyncExternalStore } from "react";

import * as C from "@/lib/tm/core";
import { seed } from "@/lib/tm/seed";
import { useTM } from "@/lib/tm/use-tm";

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
  if (!C.isReady()) C.init(seed); // idempotent; seeds once per browser tab
  return <>{children}</>;
}
