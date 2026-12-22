"use client";

/**
 * Run an API mutation from a screen or dialog: show the server's message as a toast,
 * show errors as a red toast (or hand field errors back to the form), and invalidate
 * the cache keys the contract lists for that change (§17).
 *
 *   const r = await runApi(() => platformService.setStatus(id, "Active"), {
 *     invalidate: [queryKeys.platform.all],
 *   });
 *
 * Returns the response `data`, or null when the call failed.
 *
 * Author: Adedara Samuel
 */
import type { QueryKey } from "@tanstack/react-query";

import { toast } from "@/components/tm/overlay";
import { getQueryClient } from "@/lib/query/query-client";

import { ApiError } from "./api-error";
import type { ApiResult } from "./client";

interface RunOptions<T> {
  /** Toast on success. Defaults to the server's `message`, when it sends one. */
  success?: string | ((data: T) => string) | false;
  /** Query keys to invalidate after success. */
  invalidate?: QueryKey[];
  /** 400s with field errors go here instead of a toast (e.g. to highlight inputs). */
  onFieldErrors?: (fields: Record<string, string>, error: ApiError) => void;
  /** Any other failure goes here instead of a toast. */
  onError?: (error: ApiError) => void;
}

export async function runApi<T>(
  call: () => Promise<ApiResult<T> | T>,
  opts: RunOptions<T> = {},
): Promise<T | null> {
  try {
    const raw = await call();
    const isResult = !!raw && typeof raw === "object" && "status" in raw && "data" in raw;
    const data = (isResult ? (raw as ApiResult<T>).data : raw) as T;
    const message = isResult ? (raw as ApiResult<T>).message : undefined;
    const qc = getQueryClient();
    await Promise.all(
      (opts.invalidate ?? []).map((queryKey) => qc.invalidateQueries({ queryKey })),
    );
    const text =
      opts.success === false
        ? ""
        : typeof opts.success === "function"
          ? opts.success(data)
          : (opts.success ?? message);
    if (text) toast(text);
    return data;
  } catch (e) {
    const ae = ApiError.from(e);
    if (ae.isValidation && opts.onFieldErrors) opts.onFieldErrors(ae.fieldErrors!, ae);
    else if (opts.onError) opts.onError(ae);
    else
      toast(ae.isValidation ? Object.values(ae.fieldErrors!)[0] : ae.message, { tone: "danger" });
    return null;
  }
}

/** Convert server field paths ("admins[0].email", "nok.phone") to the form's keys ("0.email", "nok.phone"). */
export const fieldKeys = (fields: Record<string, string>, prefix?: string) =>
  Object.keys(fields).map((k) => {
    const m = prefix ? new RegExp(`^${prefix}\\[(\\d+)\\]\\.(.+)$`).exec(k) : null;
    return m ? `${m[1]}.${m[2]}` : k;
  });
