"use client";

/**
 * A failed list or record load, with a retry button. Network failures and 500s carry
 * the friendly messages from ApiError.
 *
 * Author: Adedara Samuel
 */
import { errorText } from "@/lib/api/api-error";

import { Icon } from "./icon";

export function LoadError({ error, retry }: { error: unknown; retry: () => void }) {
  return (
    <div className="callout callout--danger" role="alert">
      <Icon name="alert" className="icon--sm" /> <span>{errorText(error)}</span>
      <button
        className="btn btn--secondary btn--sm"
        type="button"
        style={{ marginLeft: "auto" }}
        onClick={retry}
      >
        Try again
      </button>
    </div>
  );
}
