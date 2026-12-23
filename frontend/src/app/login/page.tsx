/**
 * /login — the sign-in screen.
 *
 * API mode renders the form on the server, so it shows as soon as the HTML arrives (a slow
 * phone doesn't wait for the app's JavaScript to see it). Demo mode needs the demo store,
 * so it waits behind the StoreGate.
 *
 * Author: Adedara Samuel
 */
import type { Metadata } from "next";

import { LoginScreen } from "@/components/tm/login-screen";
import { StoreGate } from "@/components/tm/store-gate";
import { isApiMode } from "@/config/data-source";

export const metadata: Metadata = { title: "Sign in" };

export default function LoginPage() {
  if (isApiMode) return <LoginScreen />;
  return (
    <StoreGate>
      <LoginScreen />
    </StoreGate>
  );
}
