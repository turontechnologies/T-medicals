"use client";

/**
 * Close a popover (menu, notifications) when the user clicks outside it or
 * presses Escape. `refs` are the elements that count as "inside".
 *
 * Author: Adedara Samuel
 */
import { type RefObject, useEffect } from "react";

export function useOutside(
  refs: RefObject<HTMLElement | null>[],
  open: boolean,
  close: () => void,
) {
  useEffect(() => {
    if (!open) return;
    const onDown = (e: PointerEvent) => {
      if (!refs.some((r) => r.current?.contains(e.target as Node))) close();
    };
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape") close();
    };
    document.addEventListener("pointerdown", onDown);
    document.addEventListener("keydown", onKey);
    return () => {
      document.removeEventListener("pointerdown", onDown);
      document.removeEventListener("keydown", onKey);
    };
    // refs are stable objects; `close` is re-created each render on purpose
  }, [open, close, refs]);
}
