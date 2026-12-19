"use client";

/**
 * React binding for the T-Medical core store.
 *
 * Every screen calls useTM() once at the top. The core mutates its state in
 * place and bumps a version number on save(); useSyncExternalStore re-renders
 * subscribed screens after any action, exactly like the design's refresh().
 *
 * When the backend lands, screens move to TanStack Query hooks per resource
 * (see docs/backend-handoff.md, "Swapping the demo store for the API").
 *
 * Author: Adedara Samuel
 */
import { useSyncExternalStore } from "react";

import { toast } from "@/components/tm/overlay";

import { getVersion, subscribe } from "./core";

export function useTM(): number {
  return useSyncExternalStore(subscribe, getVersion, () => 0);
}

/** Run an action; show its error as a toast instead of breaking the screen. */
export function act<T>(fn: () => T, success?: string | ((r: T) => string)): T | null {
  try {
    const r = fn();
    if (success) toast(typeof success === "function" ? success(r) : success);
    return r;
  } catch (e) {
    toast((e as Error).message, { tone: "danger" });
    return null;
  }
}
