import { create } from "zustand";
import { createJSONStorage, persist } from "zustand/middleware";

/**
 * Client-side auth state. Zustand is for CLIENT state only —
 * anything that comes from the server belongs in TanStack Query.
 */
interface AuthState {
  accessToken: string | null;
  setAccessToken: (token: string | null) => void;
  clear: () => void;
}

export const useAuthStore = create<AuthState>()(
  persist(
    (set) => ({
      accessToken: null,
      setAccessToken: (accessToken) => set({ accessToken }),
      clear: () => set({ accessToken: null }),
    }),
    {
      name: "tmedicals-auth",
      storage: createJSONStorage(() => localStorage),
    },
  ),
);
