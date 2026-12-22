import { create } from "zustand";
import { createJSONStorage, persist } from "zustand/middleware";

/**
 * Client-side auth state: the token pair only. Zustand is for CLIENT state;
 * the signed-in profile (`/auth/me`) is server state and lives in TanStack Query.
 *
 * - Access token: 15 minutes. Sent as `Authorization: Bearer …`.
 * - Refresh token: 7 days, single use. Every refresh returns a new pair (contract §3.2).
 *
 * Author: Adedara Samuel
 */
interface AuthState {
  accessToken: string | null;
  refreshToken: string | null;
  setTokens: (pair: { accessToken: string; refreshToken: string }) => void;
  clear: () => void;
}

export const useAuthStore = create<AuthState>()(
  persist(
    (set) => ({
      accessToken: null,
      refreshToken: null,
      setTokens: ({ accessToken, refreshToken }) => set({ accessToken, refreshToken }),
      clear: () => set({ accessToken: null, refreshToken: null }),
    }),
    {
      name: "tmedicals-auth",
      storage: createJSONStorage(() => localStorage),
    },
  ),
);
