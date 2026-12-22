/**
 * /forgot-password — ask for a password reset link.
 *
 * Author: Adedara Samuel
 */
import type { Metadata } from "next";

import { ForgotPasswordScreen } from "@/components/tm/auth-pages";

export const metadata: Metadata = { title: "Forgot password" };

export default function Page() {
  return <ForgotPasswordScreen />;
}
