"use client";

/**
 * Moon/sun button. Light is the default; the choice is stored in
 * localStorage ("tmed-theme") and applied as <html data-theme="...">.
 *
 * Author: Adedara Samuel
 */
import { useTheme } from "next-themes";

import { Icon } from "./icon";
import { useHydrated } from "./store-gate";

export function ThemeToggle({ className = "icon-btn" }: { className?: string }) {
  const { resolvedTheme, setTheme } = useTheme();
  const hydrated = useHydrated();
  const dark = hydrated && resolvedTheme === "dark";
  return (
    <button
      className={className}
      type="button"
      aria-label={dark ? "Switch to light mode" : "Switch to dark mode"}
      onClick={() => setTheme(dark ? "light" : "dark")}
    >
      <Icon name={dark ? "sun" : "moon"} />
    </button>
  );
}
