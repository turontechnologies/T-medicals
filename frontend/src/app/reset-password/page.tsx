/**
 * /reset-password — opened from the emailed link (/reset-password?token=…).
 *
 * Author: Adedara Samuel
 */
import type { Metadata } from "next";
import { Suspense } from "react";

import { SetPasswordScreen } from "@/components/tm/auth-pages";
import { AppSplash } from "@/components/tm/loading";

export const metadata: Metadata = { title: "Reset your password" };

async function Content({ searchParams }: { searchParams: Promise<{ token?: string | string[] }> }) {
  const { token } = await searchParams;
  return <SetPasswordScreen kind="reset" token={typeof token === "string" ? token : ""} />;
}

export default function Page({ searchParams }: PageProps<"/reset-password">) {
  return (
    <Suspense fallback={<AppSplash />}>
      <Content searchParams={searchParams} />
    </Suspense>
  );
}
