/**
 * /login — the sign-in screen.
 *
 * Author: Adedara Samuel
 */
import type { Metadata } from "next";

import { LoginScreen } from "@/components/tm/login-screen";
import { StoreGate } from "@/components/tm/store-gate";

export const metadata: Metadata = { title: "Sign in" };

export default function LoginPage() {
  return (
    <StoreGate>
      <LoginScreen />
    </StoreGate>
  );
}
