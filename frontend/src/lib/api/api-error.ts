import { isAxiosError } from "axios";

import type { ApiResponse, ValidationErrors } from "@/types/api";

/**
 * Normalised error thrown by every API call. Components only ever see this.
 * `message` is the server's user-facing sentence (contract §1.3): show it verbatim.
 * `fieldErrors` maps a field path (e.g. "admins[0].email") to its message on 400s.
 *
 * Author: Adedara Samuel
 */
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

  get isForbidden() {
    return this.status === 403;
  }

  get isNotFound() {
    return this.status === 404;
  }

  get isValidation() {
    return this.status === 400 && !!this.fieldErrors && Object.keys(this.fieldErrors).length > 0;
  }

  /** The message for one field, if the server flagged it. */
  field(name: string): string | undefined {
    return this.fieldErrors?.[name];
  }

  static from(error: unknown): ApiError {
    if (error instanceof ApiError) return error;

    if (isAxiosError<ApiResponse<ValidationErrors | null>>(error)) {
      const status = error.response?.status ?? 0;
      const body = error.response?.data;
      const message =
        body?.message ??
        (status === 0
          ? "We couldn’t reach T-Medical. Check your connection and try again."
          : "Something went wrong on our side. Try again in a moment.");
      const data = body?.data;
      const fieldErrors =
        data && typeof data === "object" && !Array.isArray(data)
          ? (data as ValidationErrors)
          : undefined;
      return new ApiError(message, status, fieldErrors);
    }

    return new ApiError(error instanceof Error ? error.message : "Something went wrong.", 0);
  }
}

/** Field errors as a list of keys, for highlighting inputs (`bad.includes("name")`). */
export const badFields = (e: unknown): string[] =>
  e instanceof ApiError && e.fieldErrors ? Object.keys(e.fieldErrors) : [];

/** The best single sentence to show for an error. With field errors, show the first field's message. */
export function errorText(e: unknown): string {
  if (e instanceof ApiError) {
    const first = e.fieldErrors ? Object.values(e.fieldErrors)[0] : undefined;
    return e.isValidation && first ? first : e.message;
  }
  return e instanceof Error ? e.message : "Something went wrong.";
}
