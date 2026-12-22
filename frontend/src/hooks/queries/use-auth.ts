"use client";

/**
 * Session hooks for API mode (contract §3).
 *
 * - The token pair lives in the auth store; the profile (`/auth/me`) lives in TanStack Query.
 * - The profile is mirrored into the core with `setRemoteMe`, so the menus, the
 *   `<Screen perm>` gates and `C.can()` all read the server's permissions.
 * - Roles come only from signing in (contract §3): there is no role switcher.
 *
 * Author: Adedara Samuel
 */
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { queryKeys } from "@/lib/query/query-keys";
import * as C from "@/lib/tm/core";
import { authService } from "@/services/auth.service";
import { useAuthStore } from "@/store/auth.store";
import type { ApiMe } from "@/types/api-models";
import type { Me } from "@/types/domain";

/** The API profile in the shape the screens already use (`Me` in domain.ts). */
export function toMe(m: ApiMe): Me {
  if (m.kind === "super") return { ...m, perms: m.perms };
  return { ...m, account: { status: m.account.status, lastSignIn: m.account.lastSignIn } };
}

export function useMeQuery() {
  const token = useAuthStore((s) => s.accessToken);
  return useQuery({
    queryKey: queryKeys.auth.me(),
    queryFn: authService.me,
    enabled: !!token,
    staleTime: 5 * 60_000,
    // Roles can change while signed in: re-read them when the tab regains focus (§3).
    refetchOnWindowFocus: true,
  });
}

export function useLogin() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ email, password }: { email: string; password: string }) =>
      authService.login(email, password),
    onSuccess: (r) => {
      qc.clear();
      useAuthStore
        .getState()
        .setTokens({ accessToken: r.accessToken, refreshToken: r.refreshToken });
      qc.setQueryData(queryKeys.auth.me(), r.me);
      C.setRemoteMe(toMe(r.me));
    },
  });
}

/** Ends the server session (best effort) and forgets everything locally. */
export function useLogout() {
  const qc = useQueryClient();
  return async () => {
    try {
      await authService.logout();
    } catch {
      /* the session may already be gone: sign out locally anyway */
    }
    useAuthStore.getState().clear();
    C.setRemoteMe(null);
    qc.clear();
  };
}
