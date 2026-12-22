import axios, { type AxiosRequestConfig, type InternalAxiosRequestConfig } from "axios";

import { env } from "@/config/env";
import { useAuthStore } from "@/store/auth.store";
import type { ApiResponse } from "@/types/api";

import { ApiError } from "./api-error";

/**
 * The single axios instance for the backend API.
 * Never import axios directly in services or components: use `api` below.
 *
 * Token refresh (contract §3.2): the access token lasts 15 minutes and the refresh
 * token is single use. On a 401 the client refreshes ONCE, shares that one in-flight
 * refresh with every request waiting on it, and passes the new pair to other tabs over
 * a BroadcastChannel so two tabs never spend the same refresh token. If the refresh
 * fails, the session is cleared and `onSessionEnded` listeners run (the app goes to /login).
 *
 * Author: Adedara Samuel
 */
export const httpClient = axios.create({
  baseURL: env.NEXT_PUBLIC_API_BASE_URL,
  headers: { "Content-Type": "application/json" },
  timeout: 30_000,
});

const AUTH_FREE = [
  "/auth/login",
  "/auth/refresh",
  "/auth/accept-invite",
  "/auth/reset-password",
  "/auth/forgot-password",
];
const isAuthFree = (url = "") => AUTH_FREE.some((p) => url.endsWith(p));

/* ---------- session-ended listeners ---------- */

const ended = new Set<() => void>();
/** Subscribe to "the session is over" (refresh failed). Returns an unsubscribe function. */
export function onSessionEnded(fn: () => void) {
  ended.add(fn);
  return () => void ended.delete(fn);
}
function endSession() {
  useAuthStore.getState().clear();
  ended.forEach((fn) => fn());
}

/* ---------- cross-tab token sharing ---------- */

type Pair = { accessToken: string; refreshToken: string };
const channel =
  typeof window !== "undefined" && "BroadcastChannel" in window
    ? new BroadcastChannel("tmedicals-auth")
    : null;
channel?.addEventListener("message", (e: MessageEvent<Pair | null>) => {
  if (e.data) useAuthStore.getState().setTokens(e.data);
  else endSession();
});

let refreshing: Promise<string> | null = null;

/** Exchange the refresh token for a new pair. One request at a time, shared by all callers. */
export function refreshAccessToken(): Promise<string> {
  if (refreshing) return refreshing;
  const sent = useAuthStore.getState().refreshToken;
  refreshing = (async () => {
    if (!sent) throw new ApiError("Your session has ended. Sign in again.", 401);
    try {
      const res = await axios.post<ApiResponse<Pair>>(
        `${env.NEXT_PUBLIC_API_BASE_URL}/auth/refresh`,
        {
          refreshToken: sent,
        },
      );
      const pair = res.data.data;
      useAuthStore.getState().setTokens(pair);
      channel?.postMessage(pair);
      return pair.accessToken;
    } catch (e) {
      // Another tab may have refreshed with this token first: use its new pair.
      const now = useAuthStore.getState();
      if (now.refreshToken && now.refreshToken !== sent && now.accessToken) return now.accessToken;
      endSession();
      channel?.postMessage(null);
      throw ApiError.from(e);
    }
  })().finally(() => {
    refreshing = null;
  });
  return refreshing;
}

httpClient.interceptors.request.use((config) => {
  const token = useAuthStore.getState().accessToken;
  if (token && !isAuthFree(config.url)) config.headers.Authorization = `Bearer ${token}`;
  return config;
});

httpClient.interceptors.response.use(
  (response) => response,
  async (error) => {
    const cfg = error?.config as (InternalAxiosRequestConfig & { _retried?: boolean }) | undefined;
    if (error?.response?.status === 401 && cfg && !cfg._retried && !isAuthFree(cfg.url)) {
      cfg._retried = true;
      try {
        const token = await refreshAccessToken();
        cfg.headers.Authorization = `Bearer ${token}`;
        return httpClient.request(cfg);
      } catch (e) {
        return Promise.reject(ApiError.from(e));
      }
    }
    return Promise.reject(ApiError.from(error));
  },
);

/* ---------- typed helpers ---------- */

/** The whole envelope plus the HTTP status, for calls that need `message` or a 202. */
export interface ApiResult<T> {
  data: T;
  message?: string;
  status: number;
}

async function send<T>(config: AxiosRequestConfig): Promise<ApiResult<T>> {
  const response = await httpClient.request<ApiResponse<T>>(config);
  return {
    data: response.data?.data,
    message: response.data?.message ?? undefined,
    status: response.status,
  };
}
async function request<T>(config: AxiosRequestConfig): Promise<T> {
  return (await send<T>(config)).data;
}

/**
 * Typed helpers that unwrap the `ApiResponse<T>` envelope and return `data`.
 * Services call these; they never touch the envelope themselves.
 * `api.send` returns the envelope (`data`, `message`, `status`) when the caller needs the server's message.
 */
export const api = {
  get: <T>(url: string, config?: AxiosRequestConfig) =>
    request<T>({ ...config, method: "GET", url }),
  post: <T, B = unknown>(url: string, body?: B, config?: AxiosRequestConfig) =>
    request<T>({ ...config, method: "POST", url, data: body }),
  put: <T, B = unknown>(url: string, body?: B, config?: AxiosRequestConfig) =>
    request<T>({ ...config, method: "PUT", url, data: body }),
  patch: <T, B = unknown>(url: string, body?: B, config?: AxiosRequestConfig) =>
    request<T>({ ...config, method: "PATCH", url, data: body }),
  delete: <T = void>(url: string, config?: AxiosRequestConfig) =>
    request<T>({ ...config, method: "DELETE", url }),
  send: <T>(method: "GET" | "POST" | "PUT" | "PATCH" | "DELETE", url: string, body?: unknown) =>
    send<T>({ method, url, data: body }),
  /** Download a file (CSV export) with the auth header and save it under the server's file name. */
  async download(url: string, params?: Record<string, unknown>, fallbackName = "export.csv") {
    const get = () =>
      axios.get<Blob>(`${env.NEXT_PUBLIC_API_BASE_URL}${url}`, {
        params,
        responseType: "blob",
        validateStatus: () => true,
        headers: { Authorization: `Bearer ${useAuthStore.getState().accessToken ?? ""}` },
      });
    let res = await get();
    if (res.status === 401) {
      await refreshAccessToken();
      res = await get();
    }
    if (res.status >= 400) {
      // Errors come back as JSON inside the blob: show the server's message.
      let message = "The export didn’t work. Try again.";
      try {
        message = (JSON.parse(await res.data.text()) as ApiResponse<unknown>).message ?? message;
      } catch {
        /* not JSON */
      }
      throw new ApiError(message, res.status);
    }
    const cd = String(res.headers["content-disposition"] ?? "");
    const name = /filename="?([^";]+)"?/i.exec(cd)?.[1] ?? fallbackName;
    const href = URL.createObjectURL(res.data);
    const a = Object.assign(document.createElement("a"), { href, download: name });
    document.body.appendChild(a);
    a.click();
    a.remove();
    URL.revokeObjectURL(href);
  },
};
