"use client";

/**
 * useState that survives navigation: a screen's tab, filter or search is still
 * there when the user comes back, as in the design (its module-level `ui` object).
 * Kept in memory only, per browser tab.
 *
 * Author: Adedara Samuel
 */
import { useState } from "react";

const store = new Map<string, unknown>();

export function useSticky<T>(key: string, initial: T): [T, (v: T) => void] {
  const [value, setValue] = useState<T>(() => (store.has(key) ? (store.get(key) as T) : initial));
  const set = (v: T) => {
    store.set(key, v);
    setValue(v);
  };
  return [value, set];
}

/** Set a sticky value from outside React (e.g. open Settings on the Roles tab). */
export function setSticky<T>(key: string, v: T) {
  store.set(key, v);
}
