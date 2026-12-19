/**
 * Every signed-in screen renders inside the AppShell (sidebar + topbar).
 * The demo store lives in the browser, so the gate renders nothing on the server.
 *
 * Author: Adedara Samuel
 */
import { AppShell } from "@/components/tm/app-shell";
import { StoreGate } from "@/components/tm/store-gate";

export default function AppLayout({ children }: LayoutProps<"/">) {
  return (
    <StoreGate>
      <AppShell>{children}</AppShell>
    </StoreGate>
  );
}
