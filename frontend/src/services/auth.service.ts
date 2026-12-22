/**
 * Auth API (contract §3). Plain async functions: no React here.
 *
 * Author: Adedara Samuel
 */
import { api } from "@/lib/api/client";
import { endpoints } from "@/lib/api/endpoints";
import type { ApiMe, LoginResult } from "@/types/api-models";

export const authService = {
  login: (email: string, password: string) =>
    api.post<LoginResult>(endpoints.auth.login, { email, password }),
  me: () => api.get<ApiMe>(endpoints.auth.me),
  logout: () => api.post<void>(endpoints.auth.logout),
  acceptInvite: (token: string, password: string) =>
    api.post<void>(endpoints.auth.acceptInvite, { token, password }),
  resetPassword: (token: string, password: string) =>
    api.post<void>(endpoints.auth.resetPassword, { token, password }),
  forgotPassword: (email: string) => api.post<void>(endpoints.auth.forgotPassword, { email }),
};
