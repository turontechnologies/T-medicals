"use client";

/**
 * Redirects "/" to the signed-in user's home, or to /login.
 *
 * Author: Adedara Samuel
 */
import { useRouter } from "next/navigation";
import { useEffect } from "react";

import { routes } from "@/config/routes";
import * as C from "@/lib/tm/core";
import { homeFor } from "@/lib/tm/nav";

import { AppSplash } from "./loading";

export function HomeRedirect() {
  const router = useRouter();
  useEffect(() => {
    const m = C.me();
    router.replace(m ? homeFor(m.kind) : routes.auth.login);
  }, [router]);
  return <AppSplash />;
}
