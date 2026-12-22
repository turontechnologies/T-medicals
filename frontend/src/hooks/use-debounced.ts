"use client";

import { useEffect, useState } from "react";

/**
 * The value, `delay` ms after it last changed. Used for search boxes so a list
 * query runs once the user pauses typing, not on every keystroke.
 *
 * Author: Adedara Samuel
 */
export function useDebounced<T>(value: T, delay = 300): T {
  const [v, setV] = useState(value);
  useEffect(() => {
    const t = setTimeout(() => setV(value), delay);
    return () => clearTimeout(t);
  }, [value, delay]);
  return v;
}
