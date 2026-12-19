"use client";

/**
 * Screen-level error card, as in the design ("Something went wrong").
 *
 * Author: Adedara Samuel
 */
export default function ScreenError({ error }: { error: Error & { digest?: string } }) {
  return (
    <div className="card">
      <div className="empty-state">
        <h2>Something went wrong</h2>
        <p>{error.message}</p>
      </div>
    </div>
  );
}
