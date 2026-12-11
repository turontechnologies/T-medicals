import axios, { type AxiosRequestConfig } from "axios";

import { env } from "@/config/env";
import { useAuthStore } from "@/store/auth.store";
import type { ApiResponse } from "@/types/api";

import { ApiError } from "./api-error";

/**
 * The single axios instance for the backend API.
 * Never import axios directly in services or components — use `api` below.
 */
export const httpClient = axios.create({
  baseURL: env.NEXT_PUBLIC_API_BASE_URL,
  headers: { "Content-Type": "application/json" },
  timeout: 30_000,
});

httpClient.interceptors.request.use((config) => {
  const token = useAuthStore.getState().accessToken;
  if (token) config.headers.Authorization = `Bearer ${token}`;
  return config;
});

httpClient.interceptors.response.use(
  (response) => response,
  (error) => {
    const apiError = ApiError.from(error);
    if (apiError.isUnauthorized) useAuthStore.getState().clear();
    return Promise.reject(apiError);
  },
);

/**
 * Typed helpers that unwrap the `ApiResponse<T>` envelope and return `data`.
 * Services call these; they never touch the envelope themselves.
 */
async function request<T>(config: AxiosRequestConfig): Promise<T> {
  const response = await httpClient.request<ApiResponse<T>>(config);
  return response.data.data;
}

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
};
