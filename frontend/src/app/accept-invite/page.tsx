/**
 * /accept-invite — opened from the emailed link (/accept-invite?token=…).
 *
 * Author: Adedara Samuel
 */
import type { Metadata } from "next";
import { Suspense } from "react";

import { SetPasswordScreen } from "@/components/tm/auth-pages";
import { AppSplash } from "@/components/tm/loading";

export const metadata: Metadata = { title: "Set up your account" };

async function Content({ searchParams }: { searchParams: Promise<{ token?: string | string[] }> }) {
  const { token } = await searchParams;
  return <SetPasswordScreen kind="invite" token={typeof token === "string" ? token : ""} />;
}

export default function Page({ searchParams }: PageProps<"/accept-invite">) {
  return (
    <Suspense fallback={<AppSplash />}>
      <Content searchParams={searchParams} />
    </Suspense>
  );
}
