"use client";

import type { ReactNode } from "react";

import { OverlayHost } from "@/components/tm/overlay";
import { Toaster } from "@/components/ui/toast";
import { TooltipProvider } from "@/components/ui/tooltip";

import { QueryProvider } from "./query-provider";
import { ThemeProvider } from "./theme-provider";

/**
 * Every app-wide provider, composed once and mounted in the root layout.
 * - Theme: stored as <html data-theme="light|dark"> under "tmed-theme"
 *   (light by default), matching the T-Medical design.
 * - OverlayHost: T-Medical dialogs and toasts (src/components/tm/overlay.tsx).
 *
 * Author: Adedara Samuel
 */
export function AppProviders({ children }: { children: ReactNode }) {
  return (
    <ThemeProvider
      attribute="data-theme"
      storageKey="tmed-theme"
      defaultTheme="light"
      enableSystem={false}
      disableTransitionOnChange
    >
      <QueryProvider>
        <TooltipProvider>
          <Toaster>
            {children}
            <OverlayHost />
          </Toaster>
        </TooltipProvider>
      </QueryProvider>
    </ThemeProvider>
  );
}
