import { isAxiosError } from "axios";

import type { ApiResponse, ValidationErrors } from "@/types/api";

/** Normalised error thrown by every API call. Components only ever see this. */
export class ApiError extends Error {
  constructor(
    message: string,
    public readonly status: number,
    public readonly fieldErrors?: ValidationErrors,
  ) {
    super(message);
    this.name = "ApiError";
  }

  get isUnauthorized() {
    return this.status === 401;
  }

  get isValidation() {
    return this.status === 400 && !!this.fieldErrors;
  }

  static from(error: unknown): ApiError {
    if (error instanceof ApiError) return error;

    if (isAxiosError<ApiResponse<ValidationErrors | null>>(error)) {
      const status = error.response?.status ?? 0;
      const body = error.response?.data;
      const message =
        body?.message ??
        (status === 0 ? "Network error — check your connection" : error.message);
      return new ApiError(message, status, body?.data ?? undefined);
    }

    return new ApiError(error instanceof Error ? error.message : "Unknown error", 0);
  }
}
